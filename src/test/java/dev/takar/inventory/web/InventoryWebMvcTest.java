package dev.takar.inventory.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.takar.inventory.config.AppProperties;
import dev.takar.inventory.config.ClockConfig;
import dev.takar.inventory.domain.IdempotencyConflictException;
import dev.takar.inventory.domain.InsufficientStockException;
import dev.takar.inventory.domain.InvalidCursorException;
import dev.takar.inventory.domain.ItemInactiveException;
import dev.takar.inventory.domain.ItemNotFoundException;
import dev.takar.inventory.domain.MovementType;
import dev.takar.inventory.domain.SkuAlreadyExistsException;
import dev.takar.inventory.repository.UserRole;
import dev.takar.inventory.security.CurrentActor;
import dev.takar.inventory.security.JwtService;
import dev.takar.inventory.security.ProblemJsonSecurityHandlers;
import dev.takar.inventory.security.SecurityConfig;
import dev.takar.inventory.service.AlertService;
import dev.takar.inventory.service.AlertService.AlertView;
import dev.takar.inventory.service.ItemService;
import dev.takar.inventory.service.ItemService.ItemView;
import dev.takar.inventory.service.MovementService;
import dev.takar.inventory.service.MovementService.MovementView;
import dev.takar.inventory.service.PageView;
import dev.takar.inventory.support.TestJwtHelper;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@WebMvcTest(controllers = {ItemController.class, MovementController.class, AlertController.class})
@Import({
    SecurityConfig.class,
    JwtService.class,
    ProblemJsonSecurityHandlers.class,
    ClockConfig.class,
    ApiExceptionHandler.class,
    RequestIdFilter.class
})
@EnableConfigurationProperties(AppProperties.class)
@TestPropertySource(
        properties = {
            "takar.jwt.secret=" + TestJwtHelper.TEST_SECRET,
            "takar.jwt.ttl-seconds=3600",
            "takar.cors.allowed-origins=http://localhost:3000",
            "takar.open-api.public-docs=true"
        })
class InventoryWebMvcTest {

    private static final Instant NOW = Instant.parse("2026-11-28T05:00:00Z");
    private static final String ADMIN_AUTH = TestJwtHelper.bearer("alice", UserRole.ADMIN);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ItemService itemService;

    @MockitoBean
    private MovementService movementService;

    @MockitoBean
    private AlertService alertService;

    @MockitoBean
    private CurrentActor currentActor;

    @BeforeEach
    void setUp() {
        when(currentActor.username()).thenReturn("alice");
    }

    @Test
    void createItemHappyPathReturns201AndRequestId() throws Exception {
        ItemView view = new ItemView(1L, "SKU-001", "Widget", "pcs", 0, 5, true, true, NOW, NOW);
        when(itemService.create(any(), eq("alice"))).thenReturn(view);

        mockMvc.perform(post("/api/v1/items")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"sku-001","name":"Widget","unit":"pcs","reorderLevel":5}
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.sku").value("SKU-001"))
                .andExpect(jsonPath("$.quantity").value(0));
    }

    @Test
    void createItemRejectsUnknownJsonField() throws Exception {
        mockMvc.perform(post("/api/v1/items")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"SKU-001","name":"Widget","actor":"spoofed"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void createItemValidationFailureReturns422WithFieldErrors() throws Exception {
        mockMvc.perform(post("/api/v1/items")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"","name":"","reorderLevel":-1}
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors").isArray());
    }

    @Test
    void duplicateSkuReturns409SkuAlreadyExists() throws Exception {
        when(itemService.create(any(), anyString())).thenThrow(new SkuAlreadyExistsException("SKU-001"));

        mockMvc.perform(post("/api/v1/items")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"SKU-001","name":"Widget"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("SKU_ALREADY_EXISTS"));
    }

    @Test
    void missingIdempotencyKeyReturns400() throws Exception {
        mockMvc.perform(post("/api/v1/items/1/movements")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"IN","quantity":5}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REQUIRED"));
    }

    @Test
    void shortIdempotencyKeyReturns422() throws Exception {
        mockMvc.perform(post("/api/v1/items/1/movements")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .header("Idempotency-Key", "short")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"IN","quantity":5}
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void movementCreateAndReplayReturn201Then200WithReplayedHeader() throws Exception {
        MovementView fresh = new MovementView(10L, 1L, MovementType.IN, 5, 5, NOW, false);
        MovementView replayed = new MovementView(10L, 1L, MovementType.IN, 5, 5, NOW, true);
        when(movementService.applyMovement(
                        eq(1L), eq(MovementType.IN), eq(5), any(), any(), eq("alice"), eq("key-12345678")))
                .thenReturn(fresh, replayed);

        String payload = """
                {"type":"IN","quantity":5,"reason":"restock"}
                """;

        mockMvc.perform(post("/api/v1/items/1/movements")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .header("Idempotency-Key", "key-12345678")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist("Idempotency-Replayed"))
                .andExpect(jsonPath("$.movementId").value(10))
                .andExpect(jsonPath("$.balanceAfter").value(5));

        mockMvc.perform(post("/api/v1/items/1/movements")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .header("Idempotency-Key", "key-12345678")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotency-Replayed", "true"))
                .andExpect(jsonPath("$.movementId").value(10));
    }

    @Test
    void insufficientStockReturns409WithAvailableAndRequested() throws Exception {
        when(movementService.applyMovement(anyLong(), any(), anyInt(), any(), any(), anyString(), anyString()))
                .thenThrow(new InsufficientStockException(2, 5));

        mockMvc.perform(post("/api/v1/items/1/movements")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .header("Idempotency-Key", "key-12345678")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"OUT","quantity":5}
                                """))
                .andExpect(status().isConflict())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"))
                .andExpect(jsonPath("$.available").value(2))
                .andExpect(jsonPath("$.requested").value(5));
    }

    @Test
    void idempotencyConflictAndItemInactiveReturn409() throws Exception {
        when(movementService.applyMovement(eq(1L), any(), anyInt(), any(), any(), anyString(), eq("key-conflict1")))
                .thenThrow(new IdempotencyConflictException("reused"));
        when(movementService.applyMovement(eq(2L), any(), anyInt(), any(), any(), anyString(), eq("key-inactive1")))
                .thenThrow(new ItemInactiveException(2L));

        mockMvc.perform(post("/api/v1/items/1/movements")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .header("Idempotency-Key", "key-conflict1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"IN","quantity":1}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));

        mockMvc.perform(post("/api/v1/items/2/movements")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .header("Idempotency-Key", "key-inactive1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"IN","quantity":1}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ITEM_INACTIVE"));
    }

    @Test
    void invalidCursorAndMissingItemReturnExpectedCodes() throws Exception {
        when(itemService.list(isNull(), isNull(), isNull(), eq("bad-cursor"), isNull()))
                .thenThrow(new InvalidCursorException("bad", null));
        when(itemService.getById(999L)).thenThrow(new ItemNotFoundException(999L));

        mockMvc.perform(get("/api/v1/items")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .param("cursor", "bad-cursor"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("INVALID_CURSOR"));

        mockMvc.perform(get("/api/v1/items/999").header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("ITEM_NOT_FOUND"));
    }

    @Test
    void alertsAcknowledgeAndListWork() throws Exception {
        AlertView acked = new AlertView(3L, 1L, "SKU-001", "Widget", 9L, 2, 5, NOW, NOW, "alice");
        when(alertService.listAlerts("open", null, null)).thenReturn(new PageView<>(List.of(acked), null));
        when(alertService.acknowledge(3L, "alice")).thenReturn(acked);

        mockMvc.perform(get("/api/v1/alerts").header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(3));

        mockMvc.perform(post("/api/v1/alerts/3/acknowledge").header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.acknowledgedBy").value("alice"));
    }

    @Test
    void springHttpErrorsReturnProblemJsonAnd500LeaksNothing() throws Exception {
        // Malformed JSON
        mockMvc.perform(post("/api/v1/items")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not-json"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        // Unsupported media type
        mockMvc.perform(post("/api/v1/items")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("sku=1"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));

        // Disallowed HTTP method denied by default in SecurityConfig
        mockMvc.perform(delete("/api/v1/items/1").header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH))
                .andExpect(status().isForbidden())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        // Forced DB exception -> 500 INTERNAL_ERROR with zero SQL / class names / stack traces
        when(itemService.update(eq(1L), any(), anyString()))
                .thenThrow(new DataAccessResourceFailureException(
                        "ERROR: relation \"items\" failed at org.postgresql.jdbc.PgConnection"));

        MvcResult result = mockMvc.perform(patch("/api/v1/items/1")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"New Name"}
                                """))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertThat(body).doesNotContain("postgresql", "PgConnection", "Exception", "relation");
    }
}
