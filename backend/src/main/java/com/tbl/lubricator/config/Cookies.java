package com.tbl.lubricator.config;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;

public final class Cookies {
    private Cookies() {}

    public static String read(HttpServletRequest req, String name) {
        Cookie[] all = req.getCookies();
        if (all == null) return null;
        for (Cookie c : all) if (c.getName().equals(name)) return c.getValue();
        return null;
    }

    /** HttpOnly (scripts cannot read it), Secure, SameSite=Strict (never sent from other sites). */
    public static String session(AppProperties.Security sec, String value, boolean clear) {
        return ResponseCookie.from(sec.cookieName(), value)
                .httpOnly(true).secure(sec.cookieSecure()).sameSite("Strict").path("/")
                .maxAge(clear ? 0 : -1)
                .build().toString();
    }

    public static final String SET_COOKIE = HttpHeaders.SET_COOKIE;
}
