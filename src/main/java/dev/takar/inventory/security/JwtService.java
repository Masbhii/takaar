package dev.takar.inventory.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import dev.takar.inventory.config.AppProperties;
import dev.takar.inventory.repository.UserRole;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;

@Service
public class JwtService {

    static final int MIN_SECRET_BYTES = 32;
    private static final String ISSUER = "takar-inventory";

    private final JwtEncoder jwtEncoder;
    private final JwtDecoder jwtDecoder;
    private final long ttlSeconds;
    private final Clock clock;

    public record IssuedToken(String accessToken, String tokenType, long expiresInSeconds) {}

    public JwtService(AppProperties properties, Clock clock) {
        String rawSecret = properties.jwt() == null ? null : properties.jwt().secret();
        if (rawSecret == null || rawSecret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "JWT_SECRET must be configured and at least " + MIN_SECRET_BYTES + " bytes long");
        }
        SecretKey secretKey = new SecretKeySpec(rawSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        this.jwtEncoder = new NimbusJwtEncoder(new ImmutableSecret<>(secretKey));
        this.jwtDecoder = NimbusJwtDecoder.withSecretKey(secretKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        this.ttlSeconds = properties.jwt().ttlSeconds();
        this.clock = clock;
    }

    public IssuedToken issueToken(String username, UserRole role) {
        Instant now = Instant.now(clock);
        Instant exp = now.plusSeconds(ttlSeconds);
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(username)
                .issuedAt(now)
                .expiresAt(exp)
                .claim("role", role.name())
                .build();
        String token =
                jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new IssuedToken(token, "Bearer", ttlSeconds);
    }

    public JwtDecoder decoder() {
        return jwtDecoder;
    }
}
