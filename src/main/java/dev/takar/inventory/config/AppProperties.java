package dev.takar.inventory.config;

import dev.takar.inventory.domain.LabelLayout;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "takar")
public record AppProperties(
        Jwt jwt,
        BootstrapUser bootstrapAdmin,
        BootstrapUser bootstrapStaff,
        BootstrapUser bootstrapViewer,
        Cors cors,
        OpenApi openApi,
        LabelSheet label) {

    public record Jwt(String secret, long ttlSeconds) {
        public Jwt {
            if (ttlSeconds <= 0) {
                ttlSeconds = 3600L;
            }
        }
    }

    public record BootstrapUser(String username, String password) {}

    public record Cors(List<String> allowedOrigins) {
        public Cors {
            allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);
        }
    }

    public record OpenApi(boolean publicDocs) {}

    public record LabelSheet(
            double pageWidthMm,
            double pageHeightMm,
            double marginLeftMm,
            double marginTopMm,
            double labelWidthMm,
            double labelHeightMm,
            double gapXMm,
            double gapYMm,
            int cols,
            int rows) {

        public LabelLayout toLayout() {
            if (cols <= 0 || rows <= 0 || pageWidthMm <= 0 || pageHeightMm <= 0) {
                return LabelLayout.a4ThreeByEight();
            }
            return new LabelLayout(
                    pageWidthMm,
                    pageHeightMm,
                    marginLeftMm,
                    marginTopMm,
                    labelWidthMm,
                    labelHeightMm,
                    gapXMm,
                    gapYMm,
                    cols,
                    rows);
        }
    }

    public LabelLayout labelLayout() {
        return label == null ? LabelLayout.a4ThreeByEight() : label.toLayout();
    }
}
