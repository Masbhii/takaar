package dev.takar.inventory.security;

import dev.takar.inventory.config.AppProperties;
import dev.takar.inventory.repository.UserEntity;
import dev.takar.inventory.repository.UserRepository;
import dev.takar.inventory.repository.UserRole;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class BootstrapAdminInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BootstrapAdminInitializer.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AppProperties properties;
    private final Clock clock;

    public BootstrapAdminInitializer(
            UserRepository userRepository, PasswordEncoder passwordEncoder, AppProperties properties, Clock clock) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (userRepository.count() > 0) {
            return;
        }
        var cfg = properties.bootstrapAdmin();
        if (cfg == null
                || cfg.username() == null
                || cfg.username().isBlank()
                || cfg.password() == null
                || cfg.password().isBlank()) {
            log.info("No users exist and BOOTSTRAP_ADMIN_USERNAME/PASSWORD not set; skipping admin bootstrap");
            return;
        }
        String username = cfg.username().strip().toLowerCase(Locale.ROOT);
        String hash = passwordEncoder.encode(cfg.password());
        userRepository.save(new UserEntity(username, hash, UserRole.ADMIN, Instant.now(clock)));
        log.info("Seeded bootstrap ADMIN user '{}'", username);
    }
}
