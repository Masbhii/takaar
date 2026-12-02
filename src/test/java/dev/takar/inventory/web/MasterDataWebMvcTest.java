package dev.takar.inventory.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.takar.inventory.config.AppProperties;
import dev.takar.inventory.config.ClockConfig;
import dev.takar.inventory.domain.SkuPrefixAlreadyExistsException;
import dev.takar.inventory.domain.SkuPrefixInactiveException;
import dev.takar.inventory.domain.UnitAlreadyExistsException;
import dev.takar.inventory.repository.UserRole;
import dev.takar.inventory.security.JwtService;
import dev.takar.inventory.security.ProblemJsonSecurityHandlers;
import dev.takar.inventory.security.SecurityConfig;
import dev.takar.inventory.security.SecurityContextCurrentActor;
import dev.takar.inventory.service.ItemService;
import dev.takar.inventory.service.ItemService.CreateItemCommand;
import dev.takar.inventory.service.ItemService.ItemView;
import dev.takar.inventory.service.SkuPrefixService;
import dev.takar.inventory.service.SkuPrefixService.SkuPrefixView;
import dev.takar.inventory.service.UnitService;
import dev.takar.inventory.service.UnitService.UnitView;
import dev.takar.inventory.support.TestJwtHelper;
import java.time.Instant;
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

@WebMvcTest(controllers = {SkuPrefixController.class, UnitController.class, ItemController.class})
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
class MasterDataWebMvcTest {

    private static final Instant NOW = Instant.parse("2026-12-02T05:00:00Z");
    private static final String ADMIN = TestJwtHelper.bearer("admin", UserRole.ADMIN);
    private static final String STAFF = TestJwtHelper.bearer("staff", UserRole.STAFF);
    private static final String VIEWER = TestJwtHelper.bearer("viewer", UserRole.VIEWER);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SkuPrefixService skuPrefixService;

    @MockitoBean
    private UnitService unitService;

    @MockitoBean
    private ItemService itemService;

    @Test
    void skuPrefixCrudAndRoleChecksWork() throws Exception {
        SkuPrefixView mkr = new SkuPrefixView(1L, "MKR", "Snacks", 1, "MKR-001", true, NOW, NOW);
        SkuPrefixView updated = new SkuPrefixView(1L, "MKR", "Dry Snacks", 1, "MKR-001", true, NOW, NOW);
        SkuPrefixView deactivated = new SkuPrefixView(1L, "MKR", "Dry Snacks", 1, "MKR-001", false, NOW, NOW);

        when(skuPrefixService.list(true)).thenReturn(List.of(mkr));
        when(skuPrefixService.create("mkr", "Snacks")).thenReturn(mkr);
        when(skuPrefixService.update(1L, "Dry Snacks")).thenReturn(updated);
        when(skuPrefixService.deactivate(1L)).thenReturn(deactivated);

        // VIEWER can list
        mockMvc.perform(get("/api/v1/sku-prefixes").param("active", "true").header(HttpHeaders.AUTHORIZATION, VIEWER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("MKR"))
                .andExpect(jsonPath("$[0].nextPreview").value("MKR-001"));

        // STAFF cannot create -> 403
        mockMvc.perform(post("/api/v1/sku-prefixes")
                        .header(HttpHeaders.AUTHORIZATION, STAFF)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"mkr","name":"Snacks"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        // ADMIN can create, update, deactivate
        mockMvc.perform(post("/api/v1/sku-prefixes")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"mkr","name":"Snacks"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nextPreview").value("MKR-001"));

        // Reject digits in prefix code -> 422
        mockMvc.perform(post("/api/v1/sku-prefixes")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"MKR1","name":"Bad"}
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        mockMvc.perform(patch("/api/v1/sku-prefixes/1")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Dry Snacks"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Dry Snacks"));

        mockMvc.perform(post("/api/v1/sku-prefixes/1/deactivate").header(HttpHeaders.AUTHORIZATION, ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    void unitCrudAndDuplicateErrorsWork() throws Exception {
        UnitView kg = new UnitView(6L, "kg", "Kilogram", true, NOW, NOW);
        when(unitService.list(null)).thenReturn(List.of(kg));
        when(unitService.create("kg", "Kilogram")).thenReturn(kg);
        when(unitService.create("pcs", "Pieces")).thenThrow(new UnitAlreadyExistsException("pcs"));

        mockMvc.perform(get("/api/v1/units").header(HttpHeaders.AUTHORIZATION, VIEWER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("kg"));

        mockMvc.perform(post("/api/v1/units")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"kg","name":"Kilogram"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("kg"));

        mockMvc.perform(post("/api/v1/units")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"pcs","name":"Pieces"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("UNIT_ALREADY_EXISTS"));
    }

    @Test
    void createItemSupportsPrefixIdAndMapsPrefixErrors() throws Exception {
        ItemView generated = new ItemView(10L, "MKR-001", "Potato Chips", "pack", 0, 5, true, true, NOW, NOW);
        when(itemService.create(eq(new CreateItemCommand(null, 1L, "Potato Chips", "pack", 5)), eq("admin")))
                .thenReturn(generated);
        when(itemService.create(eq(new CreateItemCommand(null, 99L, "Inactive Prefix", "pcs", 0)), eq("admin")))
                .thenThrow(new SkuPrefixInactiveException(99L));
        when(skuPrefixService.create(any(), any())).thenThrow(new SkuPrefixAlreadyExistsException("MKR"));

        mockMvc.perform(post("/api/v1/items")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"prefixId":1,"name":"Potato Chips","unit":"pack","reorderLevel":5}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sku").value("MKR-001"));

        mockMvc.perform(post("/api/v1/items")
                        .header(HttpHeaders.AUTHORIZATION, ADMIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"prefixId":99,"name":"Inactive Prefix","unit":"pcs","reorderLevel":0}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SKU_PREFIX_INACTIVE"));
    }
}
