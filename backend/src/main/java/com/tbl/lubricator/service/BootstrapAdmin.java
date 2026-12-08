package com.tbl.lubricator.service;

import com.tbl.lubricator.config.AppProperties;
import com.tbl.lubricator.domain.AppUser;
import com.tbl.lubricator.domain.Role;
import com.tbl.lubricator.repo.UserRepo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.Instant;

/** First start outside dev: creates the first Admin from TBL_BOOTSTRAP_ADMIN_PASSWORD. That password must be changed at first sign-in. */
@Component
@Profile("!dev")
public class BootstrapAdmin implements CommandLineRunner {
    private static final Logger log = LoggerFactory.getLogger(BootstrapAdmin.class);
    private final UserRepo users;
    private final PasswordEncoder encoder;
    private final AppProperties props;

    public BootstrapAdmin(UserRepo users, PasswordEncoder encoder, AppProperties props) {
        this.users = users;
        this.encoder = encoder;
        this.props = props;
    }

    @Override
    public void run(String... args) {
        if (users.count() > 0) return;
        String name = props.bootstrap().adminUsername();
        String pw = props.bootstrap().adminPassword();
        if (pw == null || pw.isBlank()) {
            throw new IllegalStateException("No accounts exist yet. Set TBL_BOOTSTRAP_ADMIN_PASSWORD for the first start.");
        }
        PasswordPolicy.violation(pw, name).ifPresent(why -> {
            throw new IllegalStateException("TBL_BOOTSTRAP_ADMIN_PASSWORD is not acceptable: " + why);
        });
        AppUser u = new AppUser();
        u.username = name;
        u.fullName = "System Admin";
        u.role = Role.ADMIN;
        u.passwordHash = encoder.encode(pw);
        u.mustChangePassword = true;
        u.passwordChangedAt = Instant.now();
        users.save(u);
        log.info("Created the first Admin account '{}'. The password must be changed at first sign-in.", name);
    }
}
