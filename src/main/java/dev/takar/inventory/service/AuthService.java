package dev.takar.inventory.service;

import dev.takar.inventory.domain.AuthenticationFailedException;
import dev.takar.inventory.repository.UserEntity;
import dev.takar.inventory.repository.UserRepository;
import dev.takar.inventory.security.JwtService;
import dev.takar.inventory.security.JwtService.IssuedToken;
import java.util.Locale;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    /** Pre-computed BCrypt hash used when a username is unknown so login timing stays constant-ish (D11). */
    private static final String DUMMY_BCRYPT_HASH = "$2a$10$7EqJtq98hPqEX7fNZaFWoOHi6lQ8v8k8m/8tE9W0V2sY0pP2yY9W.";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional(readOnly = true)
    public IssuedToken login(String username, String password) {
        String normalized = username == null ? "" : username.strip().toLowerCase(Locale.ROOT);
        Optional<UserEntity> found = userRepository.findByUsername(normalized);
        if (found.isEmpty()) {
            passwordEncoder.matches(password, DUMMY_BCRYPT_HASH);
            throw new AuthenticationFailedException();
        }
        UserEntity user = found.get();
        boolean matches = passwordEncoder.matches(password, user.getPasswordHash());
        if (!matches || !user.isEnabled()) {
            throw new AuthenticationFailedException();
        }
        return jwtService.issueToken(user.getUsername(), user.getRole());
    }
}
