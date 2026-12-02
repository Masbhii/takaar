package dev.takar.inventory.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.takar.inventory.config.AppProperties;
import dev.takar.inventory.config.ClockConfig;
import dev.takar.inventory.domain.MovementType;
import dev.takar.inventory.repository.UserRole;
import dev.takar.inventory.security.JwtService;
import dev.takar.inventory.security.ProblemJsonSecurityHandlers;
import dev.takar.inventory.security.SecurityConfig;
import dev.takar.inventory.security.SecurityContextCurrentActor;
import dev.takar.inventory.service.CsvExportService;
import dev.takar.inventory.support.TestJwtHelper;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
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
import org.springframework.test.web.servlet.MvcResult;

@WebMvcTest(controllers = ExportController.class)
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
class ExportWebMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CsvExportService csvExportService;

    @Test
    void viewerCanStreamItemsAndMovementsCsvAndAnonymousIsRejected() throws Exception {
        doAnswer(inv -> {
                    OutputStream os = inv.getArgument(3);
                    os.write("id,sku,name\r\n1,SKU-1,Bolt\r\n".getBytes(StandardCharsets.UTF_8));
                    return null;
                })
                .when(csvExportService)
                .exportItemsCsv(isNull(), eq(true), eq(true), any(OutputStream.class));

        doAnswer(inv -> {
                    OutputStream os = inv.getArgument(4);
                    os.write("id,sku,delta\r\n10,SKU-1,-3\r\n".getBytes(StandardCharsets.UTF_8));
                    return null;
                })
                .when(csvExportService)
                .exportMovementsCsv(isNull(), eq(MovementType.OUT), isNull(), isNull(), any(OutputStream.class));

        // Anonymous -> 401
        mockMvc.perform(get("/api/v1/items/export.csv"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        // VIEWER -> 200 items CSV
        MvcResult itemsAsync = mockMvc.perform(get("/api/v1/items/export.csv")
                        .param("lowStock", "true")
                        .param("active", "true")
                        .header(HttpHeaders.AUTHORIZATION, TestJwtHelper.bearer("viewer", UserRole.VIEWER)))
                .andExpect(request().asyncStarted())
                .andReturn();

        MvcResult itemsRes = mockMvc.perform(asyncDispatch(itemsAsync))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "text/csv;charset=UTF-8"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(header().string(
                                HttpHeaders.CONTENT_DISPOSITION,
                                org.hamcrest.Matchers.matchesPattern(".*takar-items-\\d{8}-\\d{6}Z\\.csv.*")))
                .andReturn();
        assertThat(itemsRes.getResponse().getContentAsString()).contains("1,SKU-1,Bolt");

        // VIEWER -> 200 movements CSV
        MvcResult mvAsync = mockMvc.perform(get("/api/v1/movements/export.csv")
                        .param("type", "OUT")
                        .header(HttpHeaders.AUTHORIZATION, TestJwtHelper.bearer("viewer", UserRole.VIEWER)))
                .andExpect(request().asyncStarted())
                .andReturn();

        MvcResult mvRes = mockMvc.perform(asyncDispatch(mvAsync))
                .andExpect(status().isOk())
                .andExpect(header().string(
                                HttpHeaders.CONTENT_DISPOSITION,
                                org.hamcrest.Matchers.matchesPattern(".*takar-movements-\\d{8}-\\d{6}Z\\.csv.*")))
                .andReturn();
        assertThat(mvRes.getResponse().getContentAsString()).contains("10,SKU-1,-3");
    }
}
