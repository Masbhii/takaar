package dev.takar.inventory.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.takar.inventory.config.AppProperties;
import dev.takar.inventory.config.ClockConfig;
import dev.takar.inventory.domain.AuthenticationFailedException;
import dev.takar.inventory.domain.MovementType;
import dev.takar.inventory.repository.UserRole;
import dev.takar.inventory.service.AlertService;
import dev.takar.inventory.service.AlertService.AlertView;
import dev.takar.inventory.service.AuthService;
import dev.takar.inventory.service.ItemService;
import dev.takar.inventory.service.ItemService.ItemView;
import dev.takar.inventory.service.MovementService;
import dev.takar.inventory.service.MovementService.MovementView;
import dev.takar.inventory.service.OpnameService;
import dev.takar.inventory.service.OpnameService.OpnameCompletionView;
import dev.takar.inventory.service.OpnameService.OpnameCountView;
import dev.takar.inventory.service.OpnameService.OpnamePreviewView;
import dev.takar.inventory.service.OpnameService.OpnameSessionDetailView;
import dev.takar.inventory.service.OpnameService.OpnameSessionView;
import dev.takar.inventory.service.PageView;
import dev.takar.inventory.support.TestJwtHelper;
import dev.takar.inventory.web.AlertController;
import dev.takar.inventory.web.ApiExceptionHandler;
import dev.takar.inventory.web.AuthController;
import dev.takar.inventory.web.ItemController;
import dev.takar.inventory.web.MovementController;
import dev.takar.inventory.web.OpnameController;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@WebMvcTest(
        controllers = {
            AuthController.class,
            ItemController.class,
            MovementController.class,
            AlertController.class,
            OpnameController.class
        })
@Import({
    SecurityConfig.class,
    JwtService.class,
    ProblemJsonSecurityHandlers.class,
    SecurityContextCurrentActor.class,
    ClockConfig.class,
    ApiExceptionHandler.class
})
@EnableConfigurationProperties(AppProperties.class)
@TestPropertySource(
        properties = {
            "takar.jwt.secret=" + TestJwtHelper.TEST_SECRET,
            "takar.jwt.ttl-seconds=3600",
            "takar.cors.allowed-origins=http://localhost:3000",
            "takar.open-api.public-docs=true"
        })
class SecurityAuthorizationMatrixTest {

    private static final Instant NOW = Instant.parse("2026-11-28T06:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private ItemService itemService;

    @MockitoBean
    private MovementService movementService;

    @MockitoBean
    private AlertService alertService;

    @MockitoBean
    private OpnameService opnameService;

    @BeforeEach
    void stubServices() {
        var item = new ItemView(1L, "SKU-1", "Bolt", "pcs", 10, 2, false, true, NOW, NOW);
        var alert = new AlertView(1L, 1L, "SKU-1", "Bolt", 1L, 2, 2, NOW, NOW, "admin");
        var session = new OpnameSessionView(1L, "Nov", "OPEN", "staff", NOW, null, null);

        when(itemService.create(any(), anyString())).thenReturn(item);
        when(itemService.list(any(), any(), any(), any(), any())).thenReturn(new PageView<>(List.of(item), null));
        when(itemService.getById(anyLong())).thenReturn(item);
        when(itemService.update(anyLong(), any(), anyString())).thenReturn(item);
        when(itemService.deactivate(anyLong(), anyString())).thenReturn(item);
        when(itemService.reactivate(anyLong(), anyString())).thenReturn(item);
        when(itemService.listAudit(anyLong(), any(), any())).thenReturn(new PageView<>(List.of(), null));

        when(movementService.applyMovement(anyLong(), any(), anyInt(), any(), any(), anyString(), anyString()))
                .thenReturn(new MovementView(1L, 1L, MovementType.IN, 5, 15, NOW, false));
        when(movementService.listMovements(any(), any(), any(), any(), any(), any()))
                .thenReturn(new PageView<>(List.of(), null));

        when(alertService.listLiveLowStock(any(), any())).thenReturn(new PageView<>(List.of(), null));
        when(alertService.listAlerts(anyString(), any(), any())).thenReturn(new PageView<>(List.of(), null));
        when(alertService.acknowledge(anyLong(), anyString())).thenReturn(alert);

        when(opnameService.openSessionView(anyString(), anyString())).thenReturn(session);
        when(opnameService.listSessions(any(), any())).thenReturn(new PageView<>(List.of(session), null));
        when(opnameService.getSessionDetail(anyLong())).thenReturn(new OpnameSessionDetailView(session, List.of()));
        when(opnameService.recordCountView(anyLong(), anyLong(), anyInt(), anyString()))
                .thenReturn(new OpnameCountView(1L, 10, 9, -1));
        when(opnameService.preview(anyLong())).thenReturn(new OpnamePreviewView(1L, true, List.of(), List.of()));
        when(opnameService.completeSessionView(anyLong(), anyString()))
                .thenReturn(new OpnameCompletionView(session, List.of()));
        when(opnameService.cancelSession(anyLong(), anyString())).thenReturn(session);
    }

    static Stream<Arguments> authorizationMatrix() {
        return Stream.of(
                // ADMIN-only endpoints
                Arguments.of(
                        HttpMethod.POST, "/api/v1/items", "{\"sku\":\"SKU-1\",\"name\":\"Bolt\"}", false, false, true),
                Arguments.of(HttpMethod.PATCH, "/api/v1/items/1", "{\"name\":\"Bolt 2\"}", false, false, true),
                Arguments.of(HttpMethod.POST, "/api/v1/items/1/deactivate", null, false, false, true),
                Arguments.of(HttpMethod.POST, "/api/v1/items/1/reactivate", null, false, false, true),
                Arguments.of(HttpMethod.POST, "/api/v1/alerts/1/acknowledge", null, false, false, true),
                Arguments.of(HttpMethod.POST, "/api/v1/opname/sessions/1/complete", null, false, false, true),
                Arguments.of(HttpMethod.POST, "/api/v1/opname/sessions/1/cancel", null, false, false, true),
                // STAFF + ADMIN endpoints
                Arguments.of(
                        HttpMethod.POST,
                        "/api/v1/items/1/movements",
                        "{\"type\":\"IN\",\"quantity\":1}",
                        false,
                        true,
                        true),
                Arguments.of(HttpMethod.POST, "/api/v1/opname/sessions", "{\"name\":\"Nov\"}", false, true, true),
                Arguments.of(
                        HttpMethod.PUT, "/api/v1/opname/sessions/1/counts/1", "{\"countedQty\":5}", false, true, true),
                Arguments.of(HttpMethod.GET, "/api/v1/opname/sessions/1/preview", null, false, true, true),
                // Read-only endpoints (VIEWER + STAFF + ADMIN)
                Arguments.of(HttpMethod.GET, "/api/v1/items", null, true, true, true),
                Arguments.of(HttpMethod.GET, "/api/v1/items/1", null, true, true, true),
                Arguments.of(HttpMethod.GET, "/api/v1/items/1/audit", null, true, true, true),
                Arguments.of(HttpMethod.GET, "/api/v1/items/1/movements", null, true, true, true),
                Arguments.of(HttpMethod.GET, "/api/v1/movements", null, true, true, true),
                Arguments.of(HttpMethod.GET, "/api/v1/alerts/low-stock", null, true, true, true),
                Arguments.of(HttpMethod.GET, "/api/v1/alerts", null, true, true, true),
                Arguments.of(HttpMethod.GET, "/api/v1/opname/sessions", null, true, true, true),
                Arguments.of(HttpMethod.GET, "/api/v1/opname/sessions/1", null, true, true, true));
    }

    @ParameterizedTest(name = "{0} {1} -> viewer={3}, staff={4}, admin={5}")
    @MethodSource("authorizationMatrix")
    void enforcesRoleMatrixAcrossEveryEndpoint(
            HttpMethod method, String path, String body, boolean viewerOk, boolean staffOk, boolean adminOk)
            throws Exception {
        // 1. Unauthenticated -> 401 problem+json
        perform(method, path, body, null)
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        // 2. VIEWER
        assertRoleOutcome(method, path, body, TestJwtHelper.bearer("viewer", UserRole.VIEWER), viewerOk);

        // 3. STAFF
        assertRoleOutcome(method, path, body, TestJwtHelper.bearer("staff", UserRole.STAFF), staffOk);

        // 4. ADMIN
        assertRoleOutcome(method, path, body, TestJwtHelper.bearer("admin", UserRole.ADMIN), adminOk);
    }

    private void assertRoleOutcome(
            HttpMethod method, String path, String body, String bearerHeader, boolean expectedAllowed)
            throws Exception {
        if (expectedAllowed) {
            MvcResult res = perform(method, path, body, bearerHeader).andReturn();
            int code = res.getResponse().getStatus();
            assertThat(code).as("%s %s should be allowed", method, path).isNotIn(401, 403);
        } else {
            perform(method, path, body, bearerHeader)
                    .andExpect(status().isForbidden())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
    }

    private org.springframework.test.web.servlet.ResultActions perform(
            HttpMethod method, String path, String body, String bearerHeader) throws Exception {
        var req = request(method, path).header("Idempotency-Key", "matrix-key-12345");
        if (bearerHeader != null) {
            req = req.header(HttpHeaders.AUTHORIZATION, bearerHeader);
        }
        if (body != null) {
            req = req.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(req);
    }

    @Test
    void expiredForgedAlgNoneAndMalformedTokensReturn401ProblemJson() throws Exception {
        for (String badToken : List.of(
                TestJwtHelper.expiredBearer("admin", UserRole.ADMIN),
                TestJwtHelper.forgedBearer("admin", UserRole.ADMIN),
                TestJwtHelper.algNoneBearer("admin", UserRole.ADMIN),
                "Bearer not.a.jwt")) {
            mockMvc.perform(get("/api/v1/items").header(HttpHeaders.AUTHORIZATION, badToken))
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        }
    }

    @Test
    void loginEndpointIsPublicAndReturnsGeneric401OnBadCredentials() throws Exception {
        when(authService.login("admin", "good")).thenReturn(new JwtService.IssuedToken("jwt-token", "Bearer", 3600L));
        when(authService.login("unknown", "bad")).thenThrow(new AuthenticationFailedException());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"good\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("jwt-token"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresInSeconds").value(3600));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"unknown\",\"password\":\"bad\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void securityHeadersAndCorsAllowlistAreEnforced() throws Exception {
        mockMvc.perform(get("/api/v1/items")
                        .header(HttpHeaders.AUTHORIZATION, TestJwtHelper.bearer("viewer", UserRole.VIEWER)))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")));

        // Allowed CORS preflight
        mockMvc.perform(options("/api/v1/items")
                        .header(HttpHeaders.ORIGIN, "http://localhost:3000")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:3000"));

        // Disallowed CORS preflight
        mockMvc.perform(options("/api/v1/items")
                        .header(HttpHeaders.ORIGIN, "https://evil.example")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isForbidden());
    }
}
