# TBL Lubricator Monitoring Platform

Monitoring platform for track-based lubricators (RDSO IRS:T-48, Annexure-III).
**Backend:** Java 21 + Spring Boot 3.5, built with **Gradle**. **Frontend:** React 18 + Vite, installable as a PWA.
**Design:** TBL navy and gold, with RDSO Green / Yellow / Red status lamps. **Security:** see [SECURITY.md](SECURITY.md).

```
backend/    Spring Boot API (Gradle): sign-in and sessions, roles, machines, machine data endpoint, alerts, battery estimate, audit log
frontend/   React app: dashboard, map, machine detail, alerts, technician installation, accounts, audit log
deploy/     nginx.conf: HTTPS reverse proxy with security headers
docs/       Project plan PDF for the client
```

## Run it (development)

You need JDK 21, Gradle 8.14+ (or IntelliJ IDEA / Eclipse with Buildship), Node 20+ and a running **MySQL 8** server.

```bash
# terminal 1 - backend (http://localhost:8080, reachable from this computer only)
cd backend
gradle wrapper --gradle-version 8.14.3    # once; creates ./gradlew. IntelliJ users can just open the backend folder.
./gradlew bootRun

# terminal 2 - frontend (http://localhost:5173)
cd frontend
npm install
npm run dev
```

Open http://localhost:5173. The default profile is `dev`: MySQL database `tbl` (created automatically; set `TBL_DB_USER` / `TBL_DB_PASSWORD` if your MySQL login is not root/root), demo accounts, and the machine simulator.
The `gradle.properties` file turns on the Gradle daemon, parallel builds and the build cache.

### Demo accounts (dev profile only)

| Login | Password | What it shows |
|---|---|---|
| `admin` | `admin123` | Full access, all accounts, audit log |
| `user1` | `user123` | Day-to-day operation; manages Technician accounts only |
| `tech1` | `tech123` | Assigned machines, installation and service records |
| `den1` | `den123` | View only, Pune division |
| `aden1` | `aden123` | View only, Pune-Lonavala section |

Things to try:
- **SIM-005** has stopped reporting: Red (communication loss). **SIM-006**: Yellow (low grease and battery). **SIM-007** is in Solapur, so `den1` and `aden1` do not see it.
- As `admin`, edit `den1` and switch screens on or off; sign in as `den1` and the menu follows.
- Enter a wrong password 5 times: the account locks for 15 minutes (see Audit log as `admin`).
- As `tech1`, open Install, capture a location and save. Try the same machine ID with a different technician account: it is refused.
- As `admin`, open a machine and create a device key, then send data with it (below).

## Send machine data

Every machine has its **own secret key** (Admin: machine page, "Create device key"). The key is shown once.
In dev, SIM-001 already has the key `dev-device-key-sim-001`.

```bash
curl -X POST http://localhost:8080/api/ingest/readings \
  -H "Content-Type: application/json" -H "X-Device-Key: dev-device-key-sim-001" \
  -d '{"machineCode":"SIM-001","batteryV":13.1,"greasePct":72,"door1":false,"door2":false,"door3":false,
       "pumpOn":false,"wheelCount":1200,"pumpRuns":4,"signalDbm":-82,"ts":"2026-11-06T10:30:00Z"}'
```

The RUT200 can send this with its "Data to Server" (HTTP) feature once the controller values are mapped. The SMS reader is not built yet.

## Build and run in production

```bash
cd backend && ./gradlew bootJar            # build/libs/lubricator-platform-0.1.0.jar 
cd frontend && npm ci && npm run build     # dist/ -> copy to the web root used in deploy/nginx.conf

export SPRING_PROFILES_ACTIVE=prod
export TBL_DB_PASSWORD='...'                       # MySQL database "tbl", user "tbl"
export TBL_BOOTSTRAP_ADMIN_PASSWORD='...'          # first start only; must be changed at first sign-in
java -jar build/libs/lubricator-platform-0.1.0.jar
```

The `prod` profile binds to 127.0.0.1 (only nginx reaches it), needs HTTPS cookies, switches the simulator off, creates no demo data
and refuses to start with unsafe settings. Full checklist: [SECURITY.md](SECURITY.md).

## How the main rules work

- **Status colour:** any Red condition makes the machine Red; otherwise any Yellow condition makes it Yellow; otherwise Green. No data yet = "Awaiting data".
  Red: no data for 30 min, battery critical, grease empty, lubricator failure, sensor out of range. Yellow: battery low, grease low, door open, service due.
- **Battery %** is an estimate. LiFePO4 voltage is almost flat and rises while charging, so it is recalculated only from a resting voltage (not charging, pump idle), with smoothing. Live voltage is the main value.
- **Lubricator failure:** the pump should run once per 300 wheel counts; two or more missed runs raise the alert. This assumes the controller reports cumulative `wheelCount` and `pumpRuns`; confirm against the Genie Pro registers.
- **Access:** Admin and User see everything. Technician sees assigned machines. DEN and ADEN see only their division (ADEN also section) and only the screens the Admin switched on. The API enforces this; the menu only follows it.

Limits are in `backend/src/main/resources/application.yml`.

## Before real use

- **Replace the example values:** the battery curve (`BatteryEstimator.java`) and the battery limits are examples. Use the AMPMAX datasheet and check them in the pilot.
- **Phone testing:** browsers only give GPS to pages served over HTTPS (or localhost).
- **Map tiles** come from the public OpenStreetMap server, fine for a pilot. Use your own tile provider for production (and update the CSP in `deploy/nginx.conf`).
- **Logo:** the supplied file is small (160 x 154 px), so the app icons are soft. A larger PNG or SVG with a transparent background will look sharper.

## Not built yet

Two-factor sign-in, CoF inspection records and MB-format reports, photo upload, uptime/breakdown log, lubricant consumption statistics, SMS reader,
per-machine-type templates, MQTT adapter, bulk machine upload, SMS / e-mail / push notifications, Flyway migrations, automated tests,
and the RUT200 / Genie Pro integration once the register list is available.

## Build status

Written without internet access, so it has **not been compiled or run end to end**. What was checked: the Java sources pass the JDK compiler's syntax check;
the battery estimate, password policy, rate limiter and hashing were run on their own and behave correctly; the React files pass a bracket check.
Everything else is untested. Send any error from the first `./gradlew bootRun` or `npm run dev` and it can be fixed quickly.
