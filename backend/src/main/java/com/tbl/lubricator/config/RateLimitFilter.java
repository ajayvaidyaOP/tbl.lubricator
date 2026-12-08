package com.tbl.lubricator.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Slows down password guessing (per client address) and flooding of the machine endpoint (per device key and per address). */
public class RateLimitFilter extends OncePerRequestFilter {
    private final SlidingWindowLimiter login;
    private final SlidingWindowLimiter ingestKey;
    private final SlidingWindowLimiter ingestIp;

    public RateLimitFilter(AppProperties.Security sec) {
        this.login = new SlidingWindowLimiter(sec.loginPerMinute(), 60_000);
        this.ingestKey = new SlidingWindowLimiter(sec.ingestPerMinute(), 60_000);
        this.ingestIp = new SlidingWindowLimiter(sec.ingestPerMinute() * 20, 60_000);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        if ("POST".equals(req.getMethod())) {
            String path = req.getRequestURI();
            String ip = req.getRemoteAddr();
            boolean ok = true;
            if (path.equals("/api/auth/login")) {
                ok = login.allow(ip);
            } else if (path.startsWith("/api/ingest/")) {
                String key = req.getHeader("X-Device-Key");
                ok = ingestIp.allow(ip) && ingestKey.allow(key == null ? "none:" + ip : Hashing.sha256Hex(key));
            }
            if (!ok) {
                res.setStatus(429);
                res.setHeader("Retry-After", "60");
                res.setContentType("application/json");
                res.getOutputStream().write("{\"message\":\"Too many requests. Please wait a minute.\"}".getBytes(StandardCharsets.UTF_8));
                return;
            }
        }
        chain.doFilter(req, res);
    }
}
