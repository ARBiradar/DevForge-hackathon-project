package com.devforge.api;

import com.devforge.config.DevForgeProperties;
import com.devforge.domain.AppUser;
import com.devforge.domain.RevokedToken;
import com.devforge.repository.AppUserRepository;
import com.devforge.repository.RevokedTokenRepository;
import com.devforge.security.AuditService;
import com.devforge.security.JwtAuthFilter;
import com.devforge.security.JwtService;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private static final Logger log = LoggerFactory.getLogger(AuthController.class);
    private static final int MAX_FAILED_ATTEMPTS = 10;
    private static final long WINDOW_SECONDS = 900L; // 15 minutes
    private static final int MAX_TRACKED_KEYS = 10_000;

    public record LoginRequest(@NotBlank String username, @NotBlank String password) {}
    private record AttemptState(int failures, long windowStartEpochSec) {}

    private final AppUserRepository userRepository;
    private final RevokedTokenRepository revokedTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;
    private final DevForgeProperties properties;
    private final ConcurrentHashMap<String, AttemptState> attemptTracker = new ConcurrentHashMap<>();

    public AuthController(
            AppUserRepository userRepository,
            RevokedTokenRepository revokedTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            AuditService auditService,
            ObjectMapper objectMapper,
            DevForgeProperties properties
    ) {
        this.userRepository = userRepository;
        this.revokedTokenRepository = revokedTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    @GetMapping("/csrf")
    public Map<String, String> csrf(CsrfToken token) {
        return Map.of("csrfToken", token != null ? token.getToken() : "");
    }

    @GetMapping("/session")
    public Map<String, String> session(Authentication auth) {
        String role = auth.getAuthorities().stream()
                .map(a -> a.getAuthority().replaceFirst("^ROLE_", ""))
                .findFirst()
                .orElse("");
        return Map.of(
                "username", auth.getName(),
                "role", role
        );
    }

    @PostMapping("/login")
    public ResponseEntity<Map<String, String>> login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpReq) {
        String trimmedUser = request.username().trim();
        String safeUser = sanitizeLogToken(trimmedUser);
        String clientIp = sanitizeLogToken(httpReq != null ? httpReq.getRemoteAddr() : "unknown");
        String rateKey = trimmedUser.toLowerCase() + "|" + clientIp;

        if (isRateLimited(rateKey)) {
            log.warn("Rate-limited login attempt user={} ip={}", safeUser, clientIp);
            recordAudit(safeUser, "AUTH_LOGIN_RATE_LIMITED", clientIp);
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of("error", "Too many failed login attempts. Try again later."));
        }

        AppUser user = userRepository.findByUsername(trimmedUser).orElse(null);
        if (user == null || !user.isEnabled() || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            recordFailure(rateKey);
            log.warn("Failed login attempt user={} ip={}", safeUser, clientIp);
            recordAudit(safeUser, "AUTH_LOGIN_FAILED", clientIp);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Invalid username or password"));
        }

        attemptTracker.remove(rateKey);
        String token = jwtService.generateToken(user.getUsername(), user.getRole());
        log.info("Successful login user={} role={} ip={}", sanitizeLogToken(user.getUsername()), user.getRole(), clientIp);
        recordAudit(user.getUsername(), "AUTH_LOGIN_SUCCESS", clientIp);

        ResponseCookie sessionCookie = ResponseCookie.from(JwtAuthFilter.SESSION_COOKIE_NAME, token)
                .httpOnly(true)
                .secure(isSecureTransport(httpReq))
                .path("/")
                .sameSite("Lax")
                .maxAge(properties.getSecurity().getJwtExpirationSeconds())
                .build();

        boolean isSpaClient = httpReq != null && "spa".equalsIgnoreCase(httpReq.getHeader("X-DevForge-Client"));
        Map<String, String> body = isSpaClient
                ? Map.of("username", user.getUsername(), "role", user.getRole())
                : Map.of("token", token, "username", user.getUsername(), "role", user.getRole());

        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, sessionCookie.toString())
                .body(body);
    }

    @PostMapping("/logout")
    public ResponseEntity<Map<String, String>> logout(HttpServletRequest httpReq, Authentication auth) {
        String token = JwtAuthFilter.resolveToken(httpReq);
        if (token != null && !token.isBlank()) {
            try {
                Claims claims = jwtService.parseClaims(token);
                String jti = claims.getId();
                if (jti != null && !jti.isBlank() && !revokedTokenRepository.existsByJti(jti)) {
                    RevokedToken revoked = new RevokedToken();
                    revoked.setJti(jti);
                    revoked.setUsername(auth != null ? auth.getName() : claims.getSubject());
                    revoked.setExpiresAt(claims.getExpiration() != null
                            ? claims.getExpiration().toInstant()
                            : Instant.now().plusSeconds(properties.getSecurity().getJwtExpirationSeconds()));
                    revokedTokenRepository.save(revoked);
                }
            } catch (Exception ignored) {
            }
        }
        String clientIp = sanitizeLogToken(httpReq != null ? httpReq.getRemoteAddr() : "unknown");
        String actor = auth != null ? sanitizeLogToken(auth.getName()) : "unknown";
        recordAudit(actor, "AUTH_LOGOUT", clientIp);

        ResponseCookie cleared = ResponseCookie.from(JwtAuthFilter.SESSION_COOKIE_NAME, "")
                .httpOnly(true)
                .secure(isSecureTransport(httpReq))
                .path("/")
                .sameSite("Lax")
                .maxAge(0)
                .build();

        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cleared.toString())
                .body(Map.of("status", "logged_out"));
    }

    private boolean isSecureTransport(HttpServletRequest req) {
        if (properties.getSecurity().isCookieSecure()) {
            return true;
        }
        if (req == null) {
            return false;
        }
        String fwdProto = req.getHeader("X-Forwarded-Proto");
        return req.isSecure() || (fwdProto != null && "https".equalsIgnoreCase(fwdProto.trim()));
    }

    private boolean isRateLimited(String key) {
        AttemptState state = attemptTracker.get(key);
        if (state == null) {
            return false;
        }
        long now = Instant.now().getEpochSecond();
        if (now - state.windowStartEpochSec() > WINDOW_SECONDS) {
            attemptTracker.remove(key, state);
            return false;
        }
        return state.failures() >= MAX_FAILED_ATTEMPTS;
    }

    private void recordFailure(String key) {
        if (attemptTracker.size() > MAX_TRACKED_KEYS) {
            attemptTracker.clear();
        }
        long now = Instant.now().getEpochSecond();
        attemptTracker.compute(key, (k, prev) -> {
            if (prev == null || (now - prev.windowStartEpochSec()) > WINDOW_SECONDS) {
                return new AttemptState(1, now);
            }
            return new AttemptState(prev.failures() + 1, prev.windowStartEpochSec());
        });
    }

    private void recordAudit(String actor, String action, String clientIp) {
        try {
            String details = objectMapper.writeValueAsString(Map.of("ip", clientIp));
            auditService.record(actor, action, "AUTH_SESSION", actor, details);
        } catch (Exception ignored) {
        }
    }

    private static String sanitizeLogToken(String value) {
        if (value == null || value.isBlank()) {
            return "unknown";
        }
        return value.replaceAll("[\\r\\n\\t\\p{Cntrl}]", "_");
    }
}
