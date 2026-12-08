# Security

No system can honestly be called "perfectly" secure. This document lists what the platform does, what you must do when you deploy it,
and what is deliberately not covered yet, so nothing is left to assumption.

## Built into the application

| Area | Control |
|---|---|
| Sign-in | BCrypt (cost 12) password hashes. Password policy: 10+ characters, letters and numbers, no username, no easily guessed words. |
| Brute force | Account locks for 15 minutes after 5 wrong passwords. Sign-in attempts limited per address. A missing username takes as long as a wrong password, and the error text is the same, so usernames cannot be discovered. |
| Sessions | Random 256-bit value in an **HttpOnly, Secure, SameSite=Strict** cookie. The browser never holds a token script can read. The database stores only a hash. 60 min idle and 12 h absolute limit, at most 5 sessions per person. |
| Ending sessions | Sign out ends it on the server. A password change signs out all other devices. Switching an account off, or an Admin password reset, ends all its sessions at once. |
| CSRF | Token in a cookie and header on every change request (the app does this itself). No CORS: the API accepts the web app of its own address only. |
| Accounts | New accounts and Admin resets must be changed at first sign-in. The last active Admin cannot be switched off. A User can only manage Technician accounts. |
| Access control | Deny by default. Every API route checks role, jurisdiction and, for DEN/ADEN, the screens the Admin switched on. Machines outside a person's rights answer "not found". |
| Technicians | May install only a new or pre-registered machine, or one assigned to them. They cannot take over an installed machine. |
| Machine data | **Each machine has its own secret key** (created by the Admin, shown once, stored only as a hash). One stolen key cannot send data for another machine. Unknown machine and wrong key get the same answer. Readings with impossible times are refused. Rate-limited per key and per address. |
| Input | Every text has a length limit, every number a range, IDs and usernames a strict pattern. No raw SQL anywhere (JPA). The React app never inserts raw HTML. |
| Errors | Clear messages for our own rules; for anything else a plain "unexpected error", never a stack trace or SQL text. |
| Audit | Sign-ins (also failed and locked), password changes, account changes, machine changes, installations, assignments, key creation. Admin screen "Audit log". Passwords and keys are never logged; line breaks are removed so log lines cannot be forged. |
| Headers | HSTS, no framing, no sniffing, no referrer, strict CSP for the API. `deploy/nginx.conf` adds the CSP for the web app. |
| Startup guard | Outside the dev profile the application refuses to start if cookies are not Secure or the simulator is on. No default accounts exist outside dev: the first Admin comes from `TBL_BOOTSTRAP_ADMIN_PASSWORD`. |
| Device data on phones | The offline queue keeps each record with its owner, so another person signing in on the same phone cannot send it. Sign-out clears the cached machine data. Accounts, audit log and sign-in are never cached by the service worker. |

## You must do this when deploying

1. **HTTPS only.** Put the app behind the reverse proxy in `deploy/nginx.conf` with a real certificate. Run with `SPRING_PROFILES_ACTIVE=prod`.
2. **Do not expose the API port.** In `prod` it binds to 127.0.0.1. Keep MySQL private as well (firewall, no public IP).
3. **Secrets** only in environment variables or a secret store, never in Git: `TBL_DB_PASSWORD`, `TBL_BOOTSTRAP_ADMIN_PASSWORD`.
4. **Use a dedicated database user** with rights on the `tbl` database only. Turn on database backups and test restoring one. Encrypt the disk.
5. **Create a device key per machine** (machine page, Admin) and configure the router to send it in the `X-Device-Key` header.
6. **Router (Teltonika RUT200):** change the default password, switch off remote access from the internet (or use VPN / RMS only), keep firmware updated, use a private APN if the operator offers it.
7. **Updates:** keep the JDK, Spring Boot, npm packages and the server operating system patched. Commit `package-lock.json`, install with `npm ci`, and run `npm audit` and a Gradle dependency check (OWASP dependency-check) regularly.
8. **Review the audit log** now and then, mainly failed and locked sign-ins.
9. **Before go-live:** have an independent penetration test and, because this is railway infrastructure, the client's own security audit.

## Not covered yet (recommended next steps)

- **Two-factor sign-in (TOTP)**, at least for Admin accounts. This is the most valuable next control.
- Database migrations with Flyway and a locked schema (the pilot uses automatic schema updates).
- Limits that survive restarts and work across several servers (the rate limits are in memory per instance).
- Photo upload: when built, it needs type and size checks and storage outside the web root.
- Automated security tests in a build pipeline, dependency alerts, and central log collection.
- Sessions are not tied to a device or address (this avoids sign-outs on mobile networks).

## Reporting a problem

Tell the project owner privately. Do not post details in public chats or issue trackers.
