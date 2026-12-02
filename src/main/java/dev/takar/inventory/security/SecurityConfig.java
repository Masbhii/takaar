package dev.takar.inventory.security;

import dev.takar.inventory.config.AppProperties;
import jakarta.servlet.DispatcherType;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    JwtDecoder jwtDecoder(JwtService jwtService) {
        return jwtService.decoder();
    }

    @Bean
    JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            String role = jwt.getClaimAsString("role");
            if (role == null || role.isBlank()) {
                return List.of();
            }
            return List.of(new SimpleGrantedAuthority("ROLE_" + role));
        });
        return converter;
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(AppProperties properties) {
        CorsConfiguration config = new CorsConfiguration();
        List<String> origins =
                properties.cors() == null ? List.of() : properties.cors().allowedOrigins();
        config.setAllowedOrigins(origins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "Idempotency-Key", "X-Request-Id"));
        config.setExposedHeaders(List.of("Idempotency-Replayed", "X-Request-Id", "Content-Disposition"));
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JwtDecoder jwtDecoder,
            JwtAuthenticationConverter jwtAuthConverter,
            ProblemJsonSecurityHandlers securityHandlers,
            AppProperties properties)
            throws Exception {
        boolean publicDocs =
                properties.openApi() != null && properties.openApi().publicDocs();

        return http.csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(headers -> headers.frameOptions(fo -> fo.deny())
                        .referrerPolicy(rp -> rp.policy(ReferrerPolicy.NO_REFERRER))
                        .cacheControl(Customizer.withDefaults()))
                .exceptionHandling(
                        ex -> ex.authenticationEntryPoint(securityHandlers).accessDeniedHandler(securityHandlers))
                .oauth2ResourceServer(oauth2 -> oauth2.authenticationEntryPoint(securityHandlers)
                        .jwt(jwt -> jwt.decoder(jwtDecoder).jwtAuthenticationConverter(jwtAuthConverter)))
                .authorizeHttpRequests(auth -> {
                    // Allow internal ASYNC/ERROR dispatches (required for StreamingResponseBody on Tomcat)
                    auth.dispatcherTypeMatchers(DispatcherType.ASYNC, DispatcherType.ERROR)
                            .permitAll();

                    // Public routes
                    auth.requestMatchers(HttpMethod.POST, "/api/v1/auth/login").permitAll();
                    auth.requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/info")
                            .permitAll();
                    if (publicDocs) {
                        auth.requestMatchers(HttpMethod.GET, "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html")
                                .permitAll();
                    }

                    // ADMIN-only mutations
                    auth.requestMatchers(HttpMethod.POST, "/api/v1/items", "/api/v1/sku-prefixes", "/api/v1/units")
                            .hasRole("ADMIN");
                    auth.requestMatchers(
                                    HttpMethod.PATCH, "/api/v1/items/*", "/api/v1/sku-prefixes/*", "/api/v1/units/*")
                            .hasRole("ADMIN");
                    auth.requestMatchers(
                                    HttpMethod.POST,
                                    "/api/v1/items/*/deactivate",
                                    "/api/v1/items/*/reactivate",
                                    "/api/v1/sku-prefixes/*/deactivate",
                                    "/api/v1/sku-prefixes/*/reactivate",
                                    "/api/v1/units/*/deactivate",
                                    "/api/v1/units/*/reactivate")
                            .hasRole("ADMIN");
                    auth.requestMatchers(HttpMethod.POST, "/api/v1/alerts/*/acknowledge")
                            .hasRole("ADMIN");
                    auth.requestMatchers(
                                    HttpMethod.POST,
                                    "/api/v1/opname/sessions/*/complete",
                                    "/api/v1/opname/sessions/*/cancel")
                            .hasRole("ADMIN");

                    // STAFF + ADMIN operations
                    auth.requestMatchers(HttpMethod.POST, "/api/v1/items/*/movements")
                            .hasAnyRole("STAFF", "ADMIN");
                    auth.requestMatchers(HttpMethod.POST, "/api/v1/opname/sessions")
                            .hasAnyRole("STAFF", "ADMIN");
                    auth.requestMatchers(HttpMethod.PUT, "/api/v1/opname/sessions/*/counts/*")
                            .hasAnyRole("STAFF", "ADMIN");
                    auth.requestMatchers(HttpMethod.GET, "/api/v1/opname/sessions/*/preview")
                            .hasAnyRole("STAFF", "ADMIN");
                    auth.requestMatchers(HttpMethod.GET, "/api/v1/labels/pdf").hasAnyRole("STAFF", "ADMIN");

                    // Read-only routes (all authenticated roles: VIEWER, STAFF, ADMIN)
                    auth.requestMatchers(
                                    HttpMethod.GET,
                                    "/api/v1/items",
                                    "/api/v1/items/export.csv",
                                    "/api/v1/items/*",
                                    "/api/v1/items/*/audit",
                                    "/api/v1/items/*/movements",
                                    "/api/v1/movements",
                                    "/api/v1/movements/export.csv",
                                    "/api/v1/alerts/low-stock",
                                    "/api/v1/alerts",
                                    "/api/v1/opname/sessions",
                                    "/api/v1/opname/sessions/*",
                                    "/api/v1/sku-prefixes",
                                    "/api/v1/units")
                            .hasAnyRole("VIEWER", "STAFF", "ADMIN");

                    // Deny everything else by default
                    auth.anyRequest().denyAll();
                })
                .build();
    }
}
