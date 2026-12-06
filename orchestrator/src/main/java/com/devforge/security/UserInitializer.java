package com.devforge.security;

import com.devforge.config.DevForgeProperties;
import com.devforge.domain.AppUser;
import com.devforge.repository.AppUserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/**
 * Seeds initial ADMIN and AUTHOR users when missing, and supports deliberate (opt-in) password rotation.
 */
@Component
public class UserInitializer {
    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final DevForgeProperties properties;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    public UserInitializer(
            AppUserRepository userRepository,
            PasswordEncoder passwordEncoder,
            DevForgeProperties properties,
            AuditService auditService
    ) {
        this(userRepository, passwordEncoder, properties, auditService, new ObjectMapper());
    }

    @Autowired
    public UserInitializer(
            AppUserRepository userRepository,
            PasswordEncoder passwordEncoder,
            DevForgeProperties properties,
            AuditService auditService,
            ObjectMapper objectMapper
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void seedUsers() {
        boolean syncExisting = properties.getSecurity().isSyncSeedPasswords();
        upsertSeededUser(properties.getSecurity().getAdminUsername(), properties.getSecurity().getAdminPassword(), "ADMIN", syncExisting, "startup");
        upsertSeededUser(properties.getSecurity().getAuthorUsername(), properties.getSecurity().getAuthorPassword(), "AUTHOR", syncExisting, "startup");
    }

    /**
     * Explicitly rotates seeded user BCrypt hashes to match configured environment credentials.
     */
    @Transactional
    public int syncConfiguredUsers(String actor) {
        int updated = 0;
        if (upsertSeededUser(properties.getSecurity().getAdminUsername(), properties.getSecurity().getAdminPassword(), "ADMIN", true, actor)) {
            updated++;
        }
        if (upsertSeededUser(properties.getSecurity().getAuthorUsername(), properties.getSecurity().getAuthorPassword(), "AUTHOR", true, actor)) {
            updated++;
        }
        return updated;
    }

    private boolean upsertSeededUser(String username, String rawPassword, String role, boolean syncExisting, String actor) {
        if (username == null || username.isBlank() || rawPassword == null || rawPassword.isBlank()) {
            return false;
        }
        String trimmedUser = username.trim();
        AppUser existing = userRepository.findByUsername(trimmedUser).orElse(null);
        if (existing == null) {
            AppUser user = new AppUser();
            user.setUsername(trimmedUser);
            user.setPasswordHash(passwordEncoder.encode(rawPassword));
            user.setRole(role);
            userRepository.save(user);
            return true;
        }
        if (!syncExisting) {
            return false;
        }
        boolean changed = false;
        if (!passwordEncoder.matches(rawPassword, existing.getPasswordHash())) {
            existing.setPasswordHash(passwordEncoder.encode(rawPassword));
            changed = true;
        }
        if (!role.equals(existing.getRole())) {
            existing.setRole(role);
            changed = true;
        }
        if (!existing.isEnabled()) {
            existing.setEnabled(true);
            changed = true;
        }
        if (changed) {
            userRepository.save(existing);
            String details = "{}";
            try {
                details = objectMapper.writeValueAsString(Map.of("role", role));
            } catch (Exception ignored) {
            }
            auditService.record(actor != null ? actor : "system", "USER_PASSWORD_ROTATED",
                    "APP_USER", trimmedUser, details);
        }
        return changed;
    }
}
