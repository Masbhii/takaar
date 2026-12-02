package dev.takar.inventory.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.takar.inventory.config.AppProperties;
import dev.takar.inventory.repository.UserRole;
import dev.takar.inventory.support.TestJwtHelper;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;

class JwtServiceTest {

    @Test
    void failsFastWhenSecretMissingOrTooShort() {
        var missing = new AppProperties(new AppProperties.Jwt("", 3600), null, null, null, null, null, null);
        var tooShort = new AppProperties(
                new AppProperties.Jwt("short-secret-only-22ch", 3600), null, null, null, null, null, null);

        assertThatThrownBy(() -> new JwtService(missing, Clock.systemUTC()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");
        assertThatThrownBy(() -> new JwtService(tooShort, Clock.systemUTC()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 bytes");
    }

    @Test
    void issuesValidTokenAndRejectsExpiredForgedAndAlgNoneTokens() {
        var props = new AppProperties(
                new AppProperties.Jwt(TestJwtHelper.TEST_SECRET, 3600),
                null,
                null,
                null,
                new AppProperties.Cors(List.of()),
                new AppProperties.OpenApi(true),
                null);
        JwtService service = new JwtService(props, Clock.systemUTC());

        JwtService.IssuedToken issued = service.issueToken("admin", UserRole.ADMIN);
        assertThat(issued.tokenType()).isEqualTo("Bearer");
        assertThat(issued.expiresInSeconds()).isEqualTo(3600);

        Jwt decoded = service.decoder().decode(issued.accessToken());
        assertThat(decoded.getSubject()).isEqualTo("admin");
        assertThat(decoded.getClaimAsString("role")).isEqualTo("ADMIN");

        String expired = TestJwtHelper.expiredBearer("admin", UserRole.ADMIN).substring(7);
        String forged = TestJwtHelper.forgedBearer("admin", UserRole.ADMIN).substring(7);
        String algNone = TestJwtHelper.algNoneBearer("admin", UserRole.ADMIN).substring(7);

        assertThatThrownBy(() -> service.decoder().decode(expired)).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> service.decoder().decode(forged)).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> service.decoder().decode(algNone)).isInstanceOf(JwtException.class);
    }
}
