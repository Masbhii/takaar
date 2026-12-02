package dev.takar.inventory.security;

import dev.takar.inventory.config.AppProperties;
import dev.takar.inventory.config.AppProperties.BootstrapUser;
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
        boolean tableEmpty = userRepository.count() == 0;
        if (tableEmpty) {
            seedIfConfigured(properties.bootstrapAdmin(), UserRole.ADMIN);
        }
        seedIfMissing(properties.bootstrapStaff(), UserRole.STAFF);
        seedIfMissing(properties.bootstrapViewer(), UserRole.VIEWER);
    }

    private void seedIfConfigured(BootstrapUser cfg, UserRole role) {
        if (!isConfigured(cfg)) {
            log.info("No users exist and BOOTSTRAP_ADMIN_USERNAME/PASSWORD not set; skipping admin bootstrap");
            return;
        }
        String username = cfg.username().strip().toLowerCase(Locale.ROOT);
        userRepository.save(new UserEntity(username, passwordEncoder.encode(cfg.password()), role, Instant.now(clock)));
        log.info("Seeded bootstrap {} user '{}'", role, username);
    }

    private void seedIfMissing(BootstrapUser cfg, UserRole role) {
        if (!isConfigured(cfg)) {
            return;
        }
        String username = cfg.username().strip().toLowerCase(Locale.ROOT);
        if (userRepository.findByUsername(username).isPresent()) {
            return;
        }
        userRepository.save(new UserEntity(username, passwordEncoder.encode(cfg.password()), role, Instant.now(clock)));
        log.info("Seeded bootstrap {} user '{}'", role, username);
    }

    private static boolean isConfigured(BootstrapUser cfg) {
        return cfg != null
                && cfg.username() != null
                && !cfg.username().isBlank()
                && cfg.password() != null
                && !cfg.password().isBlank();
    }
}
