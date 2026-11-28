package dev.takar.inventory.web;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.takar.inventory.config.AppProperties;
import dev.takar.inventory.config.ClockConfig;
import dev.takar.inventory.domain.MovementType;
import dev.takar.inventory.domain.OpnameConflictException;
import dev.takar.inventory.domain.OpnameException;
import dev.takar.inventory.domain.OpnameNotFoundException;
import dev.takar.inventory.domain.OpnamePlanner;
import dev.takar.inventory.repository.UserRole;
import dev.takar.inventory.security.CurrentActor;
import dev.takar.inventory.security.JwtService;
import dev.takar.inventory.security.ProblemJsonSecurityHandlers;
import dev.takar.inventory.security.SecurityConfig;
import dev.takar.inventory.service.MovementService.MovementView;
import dev.takar.inventory.service.OpnameService;
import dev.takar.inventory.service.OpnameService.OpnameCompletionView;
import dev.takar.inventory.service.OpnameService.OpnameCountView;
import dev.takar.inventory.service.OpnameService.OpnameLineView;
import dev.takar.inventory.service.OpnameService.OpnamePreviewView;
import dev.takar.inventory.service.OpnameService.OpnameSessionDetailView;
import dev.takar.inventory.service.OpnameService.OpnameSessionView;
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
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = OpnameController.class)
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
class OpnameWebMvcTest {

    private static final Instant NOW = Instant.parse("2026-11-28T05:00:00Z");
    private static final String ADMIN_AUTH = TestJwtHelper.bearer("auditor", UserRole.ADMIN);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OpnameService opnameService;

    @MockitoBean
    private CurrentActor currentActor;

    @BeforeEach
    void setUp() {
        when(currentActor.username()).thenReturn("auditor");
    }

    @Test
    void openListGetCountPreviewCompleteAndCancelHappyPaths() throws Exception {
        OpnameSessionView open = new OpnameSessionView(1L, "Nov Count", "OPEN", "auditor", NOW, null, null);
        OpnameSessionView completed =
                new OpnameSessionView(1L, "Nov Count", "COMPLETED", "auditor", NOW, "auditor", NOW);
        OpnameSessionView cancelled =
                new OpnameSessionView(2L, "Cancelled Count", "CANCELLED", "auditor", NOW, "auditor", NOW);

        when(opnameService.openSessionView("Nov Count", "auditor")).thenReturn(open);
        when(opnameService.listSessions(null, null)).thenReturn(new PageView<>(List.of(open), null));
        when(opnameService.getSessionDetail(1L))
                .thenReturn(new OpnameSessionDetailView(
                        open, List.of(new OpnameLineView(10L, "SKU-A", "Widget", 10, 8, -2, "auditor", NOW))));
        when(opnameService.recordCountView(1L, 10L, 8, "auditor")).thenReturn(new OpnameCountView(10L, 10, 8, -2));
        when(opnameService.preview(1L))
                .thenReturn(new OpnamePreviewView(1L, true, List.of(new OpnamePlanner.Adjustment(10L, -2)), List.of()));
        when(opnameService.completeSessionView(1L, "auditor"))
                .thenReturn(new OpnameCompletionView(
                        completed,
                        List.of(new MovementView(99L, 10L, MovementType.OPNAME_ADJUSTMENT, -2, 8, NOW, false))));
        when(opnameService.cancelSession(2L, "auditor")).thenReturn(cancelled);

        mockMvc.perform(post("/api/v1/opname/sessions")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Nov Count"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.status").value("OPEN"));

        mockMvc.perform(get("/api/v1/opname/sessions").header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(1));

        mockMvc.perform(get("/api/v1/opname/sessions/1").header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[0].variance").value(-2));

        mockMvc.perform(put("/api/v1/opname/sessions/1/counts/10")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"countedQty":8}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.variance").value(-2));

        mockMvc.perform(get("/api/v1/opname/sessions/1/preview").header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canComplete").value(true))
                .andExpect(jsonPath("$.adjustments[0].delta").value(-2));

        mockMvc.perform(post("/api/v1/opname/sessions/1/complete").header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.session.status").value("COMPLETED"))
                .andExpect(jsonPath("$.adjustments[0].type").value("OPNAME_ADJUSTMENT"));

        mockMvc.perform(post("/api/v1/opname/sessions/2/cancel").header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void opnameErrorCodesMapToProblemJson() throws Exception {
        when(opnameService.openSessionView(anyString(), anyString()))
                .thenThrow(new OpnameException("OPNAME_ALREADY_OPEN", "Another opname session is already open"));
        when(opnameService.getSessionDetail(404L)).thenThrow(new OpnameNotFoundException(404L));
        when(opnameService.recordCountView(eq(9L), anyLong(), anyInt(), anyString()))
                .thenThrow(new OpnameException("OPNAME_NOT_OPEN", "Opname session is not open"));
        when(opnameService.completeSessionView(eq(1L), anyString()))
                .thenThrow(new OpnameConflictException(List.of(new OpnamePlanner.Conflict(10L, -4, 1))));

        mockMvc.perform(post("/api/v1/opname/sessions")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Second"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("OPNAME_ALREADY_OPEN"));

        mockMvc.perform(get("/api/v1/opname/sessions/404").header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("OPNAME_NOT_FOUND"));

        mockMvc.perform(put("/api/v1/opname/sessions/9/counts/10")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"countedQty":3}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OPNAME_NOT_OPEN"));

        mockMvc.perform(post("/api/v1/opname/sessions/1/complete").header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH))
                .andExpect(status().isConflict())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("OPNAME_CONFLICT"))
                .andExpect(jsonPath("$.conflicts[0].itemId").value(10))
                .andExpect(jsonPath("$.conflicts[0].available").value(1));

        // Negative countedQty rejected by Bean Validation
        mockMvc.perform(put("/api/v1/opname/sessions/1/counts/10")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN_AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"countedQty":-1}
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }
}
