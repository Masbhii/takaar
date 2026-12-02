package dev.takar.inventory.support;

import dev.takar.inventory.config.AppProperties;
import dev.takar.inventory.repository.UserRole;
import dev.takar.inventory.security.JwtService;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;

public final class TestJwtHelper {

    public static final String TEST_SECRET = "test-jwt-secret-key-for-takar-inventory-at-least-32-bytes";
    private static final String WRONG_SECRET = "wrong-jwt-secret-key-for-forged-signature-at-least-32-bytes";

    private static final JwtService VALID_JWT_SERVICE = new JwtService(
            new AppProperties(
                    new AppProperties.Jwt(TEST_SECRET, 3600L),
                    null,
                    null,
                    null,
                    new AppProperties.Cors(List.of("http://localhost:3000")),
                    new AppProperties.OpenApi(true),
                    null),
            Clock.systemUTC());

    private static final JwtService FORGED_JWT_SERVICE = new JwtService(
            new AppProperties(
                    new AppProperties.Jwt(WRONG_SECRET, 3600L),
                    null,
                    null,
                    null,
                    new AppProperties.Cors(List.of()),
                    new AppProperties.OpenApi(true),
                    null),
            Clock.systemUTC());

    private TestJwtHelper() {}

    public static String bearer(String username, UserRole role) {
        return "Bearer " + VALID_JWT_SERVICE.issueToken(username, role).accessToken();
    }

    public static String expiredBearer(String username, UserRole role) {
        Clock pastClock = Clock.fixed(Instant.now().minusSeconds(7200), ZoneOffset.UTC);
        JwtService pastService = new JwtService(
                new AppProperties(
                        new AppProperties.Jwt(TEST_SECRET, 60L),
                        null,
                        null,
                        null,
                        new AppProperties.Cors(List.of()),
                        new AppProperties.OpenApi(true),
                        null),
                pastClock);
        return "Bearer " + pastService.issueToken(username, role).accessToken();
    }

    public static String forgedBearer(String username, UserRole role) {
        return "Bearer " + FORGED_JWT_SERVICE.issueToken(username, role).accessToken();
    }

    public static String algNoneBearer(String username, UserRole role) {
        String header = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString("{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        long exp = Instant.now().plusSeconds(3600).getEpochSecond();
        String payloadJson = "{\"sub\":\"" + username + "\",\"role\":\"" + role.name() + "\",\"exp\":" + exp + "}";
        String payload =
                Base64.getUrlEncoder().withoutPadding().encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
        return "Bearer " + header + "." + payload + ".";
    }
}
