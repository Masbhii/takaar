package dev.takar.inventory.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.takar.inventory.config.AppProperties;
import dev.takar.inventory.config.ClockConfig;
import dev.takar.inventory.domain.ItemNotFoundException;
import dev.takar.inventory.domain.LabelLayout;
import dev.takar.inventory.domain.LabelLimitExceededException;
import dev.takar.inventory.pdf.LabelData;
import dev.takar.inventory.pdf.LabelType;
import dev.takar.inventory.repository.UserRole;
import dev.takar.inventory.security.JwtService;
import dev.takar.inventory.security.ProblemJsonSecurityHandlers;
import dev.takar.inventory.security.SecurityConfig;
import dev.takar.inventory.security.SecurityContextCurrentActor;
import dev.takar.inventory.service.LabelService;
import dev.takar.inventory.service.LabelService.PreparedLabelBatch;
import dev.takar.inventory.support.TestJwtHelper;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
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

@WebMvcTest(controllers = LabelController.class)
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
class LabelWebMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private LabelService labelService;

    @Test
    void staffCanStreamLabelPdfAndViewerIsForbidden() throws Exception {
        PreparedLabelBatch batch = new PreparedLabelBatch(
                List.of(new LabelData("SKU-001", "Widget", true)), LabelType.CODE128, 0, LabelLayout.a4ThreeByEight());
        when(labelService.prepareBatch(List.of(1L), 1, LabelType.CODE128, 0)).thenReturn(batch);
        doAnswer(inv -> {
                    OutputStream os = inv.getArgument(1);
                    os.write("%PDF-1.4\n".getBytes(StandardCharsets.US_ASCII));
                    return null;
                })
                .when(labelService)
                .renderToStream(eq(batch), any(OutputStream.class));

        // VIEWER -> 403 FORBIDDEN
        mockMvc.perform(get("/api/v1/labels/pdf")
                        .param("itemIds", "1")
                        .header(HttpHeaders.AUTHORIZATION, TestJwtHelper.bearer("viewer", UserRole.VIEWER)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        // STAFF -> 200 application/pdf
        MvcResult asyncResult = mockMvc.perform(get("/api/v1/labels/pdf")
                        .param("itemIds", "1")
                        .header(HttpHeaders.AUTHORIZATION, TestJwtHelper.bearer("staff", UserRole.STAFF)))
                .andExpect(request().asyncStarted())
                .andReturn();

        MvcResult result = mockMvc.perform(asyncDispatch(asyncResult))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(header().string(
                                HttpHeaders.CONTENT_DISPOSITION,
                                org.hamcrest.Matchers.containsString("takar-labels-code128.pdf")))
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).startsWith("%PDF-");
    }

    @Test
    void labelLimitExceededAndMissingItemReturnProblemJson() throws Exception {
        when(labelService.prepareBatch(eq(List.of(1L, 2L, 3L, 4L, 5L, 6L)), eq(100), any(), anyInt()))
                .thenThrow(new LabelLimitExceededException(600, 500));
        when(labelService.prepareBatch(eq(List.of(999L)), eq(1), any(), anyInt()))
                .thenThrow(new ItemNotFoundException(999L));

        mockMvc.perform(get("/api/v1/labels/pdf")
                        .param("itemIds", "1,2,3,4,5,6")
                        .param("copies", "100")
                        .header(HttpHeaders.AUTHORIZATION, TestJwtHelper.bearer("staff", UserRole.STAFF)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("LABEL_LIMIT_EXCEEDED"))
                .andExpect(jsonPath("$.requested").value(600))
                .andExpect(jsonPath("$.maxAllowed").value(500));

        mockMvc.perform(get("/api/v1/labels/pdf")
                        .param("itemIds", "999")
                        .header(HttpHeaders.AUTHORIZATION, TestJwtHelper.bearer("staff", UserRole.STAFF)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("ITEM_NOT_FOUND"));
    }
}
