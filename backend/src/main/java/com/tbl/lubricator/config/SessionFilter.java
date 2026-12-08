package com.tbl.lubricator.config;

import com.tbl.lubricator.domain.AppUser;
import com.tbl.lubricator.service.SessionService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Turns the HttpOnly session cookie into the signed-in user. Created in SecurityConfig (not a @Component). */
public class SessionFilter extends OncePerRequestFilter {
    private static final Set<String> ALLOWED_WHILE_PASSWORD_PENDING =
            Set.of("/api/auth/me", "/api/auth/change-password", "/api/auth/logout", "/api/auth/csrf");

    private final SessionService sessions;
    private final String cookieName;

    public SessionFilter(SessionService sessions, String cookieName) {
        this.sessions = sessions;
        this.cookieName = cookieName;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String token = Cookies.read(req, cookieName);
        if (token != null) {
            Optional<AppUser> found = sessions.resolve(token);
            if (found.isPresent()) {
                AppUser u = found.get();
                if (u.mustChangePassword && !ALLOWED_WHILE_PASSWORD_PENDING.contains(req.getRequestURI())) {
                    res.setStatus(403);
                    res.setContentType("application/json");
                    res.getOutputStream().write(
                            "{\"message\":\"You must choose a new password first.\",\"code\":\"PASSWORD_CHANGE_REQUIRED\"}"
                                    .getBytes(StandardCharsets.UTF_8));
                    return;
                }
                SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                        u, null, List.of(new SimpleGrantedAuthority("ROLE_" + u.role.name()))));
            }
        }
        chain.doFilter(req, res);
    }
}
