package com.devforge.security;

import com.devforge.domain.AppUser;
import com.devforge.repository.AppUserRepository;
import com.devforge.repository.RevokedTokenRepository;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Set;

@Component
public class JwtAuthFilter extends OncePerRequestFilter {
    public static final String SESSION_COOKIE_NAME = "DEVFORGE_SESSION";
    public static final String ATTR_JWT_JTI = "devforge.jwt.jti";
    public static final String ATTR_JWT_EXP = "devforge.jwt.exp";
    private static final Set<String> VALID_ROLES = Set.of("ADMIN", "AUTHOR");

    private final JwtService jwtService;
    private final AppUserRepository userRepository;
    private final RevokedTokenRepository revokedTokenRepository;

    public JwtAuthFilter(
            JwtService jwtService,
            AppUserRepository userRepository,
            RevokedTokenRepository revokedTokenRepository
    ) {
        this.jwtService = jwtService;
        this.userRepository = userRepository;
        this.revokedTokenRepository = revokedTokenRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String token = resolveToken(request);
        if (token != null && !token.isBlank()) {
            try {
                Claims claims = jwtService.parseClaims(token);
                String jti = claims.getId();
                String username = claims.getSubject();
                String claimRole = claims.get("role", String.class);
                if (jti != null && !jti.isBlank() && revokedTokenRepository.existsByJti(jti)) {
                    SecurityContextHolder.clearContext();
                } else if (username != null && !username.isBlank() && claimRole != null && VALID_ROLES.contains(claimRole)) {
                    AppUser user = userRepository.findByUsername(username.trim()).orElse(null);
                    if (user != null && user.isEnabled() && VALID_ROLES.contains(user.getRole())
                            && user.getRole().equals(claimRole)) {
                        var auth = new UsernamePasswordAuthenticationToken(
                                user.getUsername(),
                                null,
                                List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole()))
                        );
                        SecurityContextHolder.getContext().setAuthentication(auth);
                        request.setAttribute(ATTR_JWT_JTI, jti);
                        if (claims.getExpiration() != null) {
                            request.setAttribute(ATTR_JWT_EXP, claims.getExpiration().toInstant());
                        }
                    } else {
                        SecurityContextHolder.clearContext();
                    }
                }
            } catch (JwtException | IllegalArgumentException ignored) {
                SecurityContextHolder.clearContext();
            }
        }
        filterChain.doFilter(request, response);
    }

    public static String resolveToken(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith("Bearer ")) {
            return header.substring(7).trim();
        }
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie c : cookies) {
                if (SESSION_COOKIE_NAME.equals(c.getName()) && c.getValue() != null && !c.getValue().isBlank()) {
                    return c.getValue().trim();
                }
            }
        }
        return null;
    }
}
