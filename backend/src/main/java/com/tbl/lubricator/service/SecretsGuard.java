package com.tbl.lubricator.service;

import com.tbl.lubricator.config.AppProperties;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Outside the dev profile the application refuses to start with unsafe settings. */
@Component
@Profile("!dev")
public class SecretsGuard {
    public SecretsGuard(AppProperties props) {
        if (!props.security().cookieSecure()) {
            throw new IllegalStateException("tbl.security.cookie-secure must be true outside the dev profile. Serve the app over HTTPS.");
        }
        if (props.simulator().enabled()) {
            throw new IllegalStateException("The simulator must be switched off outside the dev profile.");
        }
    }
}
