package dev.takar.inventory.web;

import static dev.takar.inventory.support.LedgerAssertions.assertLedgerConsistent;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.takar.inventory.repository.UserRole;
import dev.takar.inventory.support.PostgresTestBase;
import dev.takar.inventory.support.TestJwtHelper;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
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
class CoreApiIT extends PostgresTestBase {

    private static final String ADMIN_AUTH = TestJwtHelper.bearer("admin", UserRole.ADMIN);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcClient jdbcClient;

    private String uniqueSku(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    @Test
    void fullItemMovementAuditAndAlertLifecycleWorksEndToEnd() throws Exception {
        String sku = uniqueSku("API");

        // 1. Create item
        String createBody = mockMvc.perform(post("/api/v1/items")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"%s","name":"Bolt M8","unit":"pcs","reorderLevel":5}
                                """.formatted(sku)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sku").value(sku))
                .andExpect(jsonPath("$.quantity").value(0))
                .andReturn()
                .getResponse()
                .getContentAsString();
        long itemId = objectMapper.readTree(createBody).get("id").asLong();

        // Duplicate SKU -> 409 SKU_ALREADY_EXISTS
        mockMvc.perform(post("/api/v1/items")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"%s","name":"Duplicate"}
                                """.formatted(sku)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SKU_ALREADY_EXISTS"));

        // 2. Patch item -> writes item_audit diff
        mockMvc.perform(patch("/api/v1/items/" + itemId)
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Bolt M8 Stainless","reorderLevel":3}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Bolt M8 Stainless"))
                .andExpect(jsonPath("$.reorderLevel").value(3));

        // 3. Stock IN (10) with idempotency key -> 201, replay -> 200 + Idempotency-Replayed: true
        String inKey = "in-" + UUID.randomUUID().toString().substring(0, 12);
        String inPayload = """
                {"type":"IN","quantity":10,"reason":"opening balance","reference":"PO-1"}
                """;
        mockMvc.perform(post("/api/v1/items/" + itemId + "/movements")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .header("Idempotency-Key", inKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(inPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.balanceAfter").value(10));

        mockMvc.perform(post("/api/v1/items/" + itemId + "/movements")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .header("Idempotency-Key", inKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(inPayload))
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotency-Replayed", "true"))
                .andExpect(jsonPath("$.balanceAfter").value(10));

        // 4. Stock OUT beyond stock -> 409 INSUFFICIENT_STOCK, writes nothing
        mockMvc.perform(post("/api/v1/items/" + itemId + "/movements")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .header(
                                "Idempotency-Key",
                                "out-fail-" + UUID.randomUUID().toString().substring(0, 8))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"OUT","quantity":15,"reason":"oversell"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"))
                .andExpect(jsonPath("$.available").value(10))
                .andExpect(jsonPath("$.requested").value(15));

        // 5. Stock OUT crossing down to reorderLevel (10 -> 3) opens low-stock alert
        mockMvc.perform(post("/api/v1/items/" + itemId + "/movements")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .header(
                                "Idempotency-Key",
                                "out-low-" + UUID.randomUUID().toString().substring(0, 8))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"OUT","quantity":7,"reason":"sale"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.balanceAfter").value(3));

        // Verify live low-stock and alert history + idempotent acknowledge
        String alertsBody = mockMvc.perform(get("/api/v1/alerts")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .param("status", "open"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode alerts = objectMapper.readTree(alertsBody).get("items");
        long alertId = -1;
        for (JsonNode a : alerts) {
            if (a.get("itemId").asLong() == itemId) {
                alertId = a.get("id").asLong();
                break;
            }
        }
        assertThat(alertId).isPositive();

        mockMvc.perform(post("/api/v1/alerts/" + alertId + "/acknowledge")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.acknowledgedAt").isNotEmpty());
        // Second acknowledge is idempotent
        mockMvc.perform(post("/api/v1/alerts/" + alertId + "/acknowledge")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.acknowledgedAt").isNotEmpty());

        // 6. Deactivate -> rejects movements, audit has CREATE + UPDATE + DEACTIVATE
        mockMvc.perform(post("/api/v1/items/" + itemId + "/deactivate").header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        mockMvc.perform(post("/api/v1/items/" + itemId + "/movements")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .header(
                                "Idempotency-Key",
                                "inact-" + UUID.randomUUID().toString().substring(0, 10))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"IN","quantity":1}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ITEM_INACTIVE"));

        mockMvc.perform(get("/api/v1/items/" + itemId + "/audit").header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].action").value("DEACTIVATE"))
                .andExpect(jsonPath("$.items[1].action").value("UPDATE"))
                .andExpect(jsonPath("$.items[2].action").value("CREATE"));

        assertLedgerConsistent(jdbcClient);
    }

    @Test
    void keysetPaginationWalksAllMovementsWithNoGapsOrDuplicates() throws Exception {
        String sku = uniqueSku("PAG");
        String body = mockMvc.perform(post("/api/v1/items")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"%s","name":"Paginated Item"}
                                """.formatted(sku)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        long itemId = objectMapper.readTree(body).get("id").asLong();

        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/api/v1/items/" + itemId + "/movements")
                            .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                            .header(
                                    "Idempotency-Key",
                                    "pag-" + i + "-"
                                            + UUID.randomUUID().toString().substring(0, 8))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"type":"IN","quantity":1,"reason":"batch"}
                                    """))
                    .andExpect(status().isCreated());
        }

        List<Long> seen = new ArrayList<>();
        String cursor = null;
        do {
            var req = get("/api/v1/items/" + itemId + "/movements")
                    .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                    .param("limit", "2");
            if (cursor != null) {
                req = req.param("cursor", cursor);
            }
            String resp = mockMvc.perform(req)
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            JsonNode root = objectMapper.readTree(resp);
            for (JsonNode item : root.get("items")) {
                seen.add(item.get("id").asLong());
            }
            JsonNode next = root.get("nextCursor");
            cursor = (next == null || next.isNull()) ? null : next.asText();
        } while (cursor != null);

        assertThat(seen).hasSize(5);
        assertThat(new HashSet<>(seen)).hasSize(5);
        assertLedgerConsistent(jdbcClient);
    }
}
