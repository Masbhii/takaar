package dev.takar.inventory.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "takar")
public record AppProperties(Jwt jwt, BootstrapAdmin bootstrapAdmin, Cors cors, OpenApi openApi) {

    public record Jwt(String secret, long ttlSeconds) {
        public Jwt {
            if (ttlSeconds <= 0) {
                ttlSeconds = 3600L;
            }
        }
    }

    public record BootstrapAdmin(String username, String password) {}

    public record Cors(List<String> allowedOrigins) {
        public Cors {
            allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);
        }
    }

    public record OpenApi(boolean publicDocs) {}
}
