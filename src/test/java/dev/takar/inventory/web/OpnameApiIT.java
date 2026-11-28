package dev.takar.inventory.web;

import static dev.takar.inventory.support.LedgerAssertions.assertLedgerConsistent;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.takar.inventory.domain.InsufficientStockException;
import dev.takar.inventory.domain.MovementType;
import dev.takar.inventory.domain.OpnameConflictException;
import dev.takar.inventory.repository.UserRole;
import dev.takar.inventory.service.MovementService;
import dev.takar.inventory.service.OpnameService;
import dev.takar.inventory.support.PostgresTestBase;
import dev.takar.inventory.support.TestJwtHelper;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class OpnameApiIT extends PostgresTestBase {

    private static final String ADMIN_AUTH = TestJwtHelper.bearer("admin", UserRole.ADMIN);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private MovementService movementService;

    @Autowired
    private OpnameService opnameService;

    @BeforeEach
    void closeAnyOpenOpnameSessions() {
        jdbcClient
                .sql("UPDATE opname_sessions SET status = 'CANCELLED' WHERE status = 'OPEN'")
                .update();
    }

    private long createItemWithStock(String prefix, int qty) throws Exception {
        String sku = prefix + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String resp = mockMvc.perform(post("/api/v1/items")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"%s","name":"Item %s","unit":"pcs","reorderLevel":0}
                                """.formatted(sku, sku)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        long itemId = objectMapper.readTree(resp).get("id").asLong();
        if (qty > 0) {
            movementService.apply(itemId, MovementType.IN, qty, "opening balance", "", "seed", null);
        }
        return itemId;
    }

    @Test
    void previewMatchesCompletionAndDoubleCompleteIsRejected() throws Exception {
        long a = createItemWithStock("OPA", 10);
        long b = createItemWithStock("OPB", 5);
        long uncounted = createItemWithStock("UNC", 12);

        // Open session
        String sessionResp = mockMvc.perform(post("/api/v1/opname/sessions")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Monthly Count"}
                                """))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        long sessionId = objectMapper.readTree(sessionResp).get("id").asLong();

        // Second open session rejected
        mockMvc.perform(post("/api/v1/opname/sessions")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Duplicate"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OPNAME_ALREADY_OPEN"));

        // Record counts
        mockMvc.perform(put("/api/v1/opname/sessions/" + sessionId + "/counts/" + a)
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"countedQty":8}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.variance").value(-2));

        mockMvc.perform(put("/api/v1/opname/sessions/" + sessionId + "/counts/" + b)
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"countedQty":7}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.variance").value(2));

        // Preview (no writes)
        String previewResp = mockMvc.perform(get("/api/v1/opname/sessions/" + sessionId + "/preview")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canComplete").value(true))
                .andExpect(jsonPath("$.conflicts.length()").value(0))
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode previewAdj = objectMapper.readTree(previewResp).get("adjustments");
        assertThat(previewAdj.size()).isEqualTo(2);

        // Complete -> adjustments match preview
        String completeResp = mockMvc.perform(post("/api/v1/opname/sessions/" + sessionId + "/complete")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.session.status").value("COMPLETED"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode appliedAdj = objectMapper.readTree(completeResp).get("adjustments");
        assertThat(appliedAdj.size()).isEqualTo(previewAdj.size());
        for (int i = 0; i < previewAdj.size(); i++) {
            assertThat(appliedAdj.get(i).get("itemId").asLong())
                    .isEqualTo(previewAdj.get(i).get("itemId").asLong());
            assertThat(appliedAdj.get(i).get("delta").asInt())
                    .isEqualTo(previewAdj.get(i).get("delta").asInt());
        }

        // Uncounted item untouched
        mockMvc.perform(get("/api/v1/items/" + uncounted).header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quantity").value(12));

        // Double completion rejected
        mockMvc.perform(post("/api/v1/opname/sessions/" + sessionId + "/complete")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OPNAME_NOT_OPEN"));

        assertLedgerConsistent(jdbcClient);
    }

    @Test
    void conflictLeavesZeroPartialChangesAndCancelLeavesStockUntouched() throws Exception {
        long a = createItemWithStock("CFA", 5);
        long c = createItemWithStock("CFC", 5);

        String sessionResp = mockMvc.perform(post("/api/v1/opname/sessions")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Conflict Count"}
                                """))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        long sessionId = objectMapper.readTree(sessionResp).get("id").asLong();

        mockMvc.perform(put("/api/v1/opname/sessions/" + sessionId + "/counts/" + c)
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"countedQty":8}
                                """))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/v1/opname/sessions/" + sessionId + "/counts/" + a)
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"countedQty":1}
                                """))
                .andExpect(status().isOk());

        // Sale of 4 leaves only 1 on hand -> -4 variance impossible
        movementService.apply(a, MovementType.OUT, 4, "sale", "", "cashier", null);

        mockMvc.perform(get("/api/v1/opname/sessions/" + sessionId + "/preview")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canComplete").value(false))
                .andExpect(jsonPath("$.conflicts[0].itemId").value(a));

        mockMvc.perform(post("/api/v1/opname/sessions/" + sessionId + "/complete")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OPNAME_CONFLICT"))
                .andExpect(jsonPath("$.conflicts[0].itemId").value(a));

        // Zero partial changes: c is still 5 and session is still OPEN
        mockMvc.perform(get("/api/v1/items/" + c).header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH))
                .andExpect(jsonPath("$.quantity").value(5));
        mockMvc.perform(get("/api/v1/opname/sessions/" + sessionId).header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH))
                .andExpect(jsonPath("$.status").value("OPEN"));

        // Cancel leaves stock untouched
        mockMvc.perform(post("/api/v1/opname/sessions/" + sessionId + "/cancel")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        mockMvc.perform(get("/api/v1/items/" + c).header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH))
                .andExpect(jsonPath("$.quantity").value(5));
        assertLedgerConsistent(jdbcClient);
    }

    @Test
    void concurrentCompleteAndSaleNeverCorruptLedger() throws Exception {
        long itemId = createItemWithStock("CON", 5);
        long sessionId = opnameService.openSession("Concurrent Opname", "auditor");
        opnameService.recordCount(sessionId, itemId, 2, "auditor"); // variance -3

        CyclicBarrier barrier = new CyclicBarrier(2);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<Throwable> saleFuture = pool.submit(() -> {
                try {
                    barrier.await();
                    movementService.apply(itemId, MovementType.OUT, 4, "sale", "", "cashier", null);
                    return null;
                } catch (Throwable t) {
                    return t;
                }
            });
            Future<Throwable> completeFuture = pool.submit(() -> {
                try {
                    barrier.await();
                    opnameService.completeSession(sessionId, "auditor");
                    return null;
                } catch (Throwable t) {
                    return t;
                }
            });

            Throwable saleErr = saleFuture.get();
            Throwable completeErr = completeFuture.get();

            // Exactly one succeeds (cannot apply both -4 and -3 to stock 5), and the loser gets its clean domain error
            assertThat(saleErr == null && completeErr == null).isFalse();
            if (saleErr != null) {
                assertThat(saleErr).isInstanceOf(InsufficientStockException.class);
            }
            if (completeErr != null) {
                assertThat(completeErr).isInstanceOf(OpnameConflictException.class);
            }
        }
        assertLedgerConsistent(jdbcClient);
    }
}
