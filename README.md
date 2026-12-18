# CryoTwin

A no-login cold-storage digital twin. Watch 16 simulated sensors stream across four warehouse zones, inject a fault, then replay the incident from PostgreSQL.

**Try it in 15 seconds.** In Freezer A, select the power sensor and choose **Inject Fault → Power spike → Inject Fault**. After three bad readings, acknowledge the critical incident. Choose **Clear Faults**, open **Incident Replay**, and click the red timeline marker.

![CryoTwin walkthrough showing a power spike, acknowledgement, recovery and replay](docs/demo.gif)

**Cold starts.** On [Render Free](https://render.com/docs/free), the backend can sleep after 15 minutes without inbound traffic. Allow about a minute for the first connection. The UI retries automatically.

## Architecture

```mermaid
flowchart LR
  UI["React + TypeScript<br/>Vite · Tailwind · Recharts"] <--> API["REST + JSON WebSocket"]
  API <--> Engine["Spring Boot 4.1.4<br/>Simulator + rule engine"]
  Engine <--> DB[("PostgreSQL<br/>H2 in dev")]
```

Cooling failure, door stuck open and power spike require a compressor, door or power sensor respectively. Packet drop requires any active sensor in the zone.

Spring writes a batch of readings and incident changes in one transaction each second, then broadcasts the committed snapshot. A stuck door raises heat, humidity and compressor load. Cooling failure stalls the compressor and warms neighboring zones. Power spikes breach electrical limits. Packet loss produces missing readings and an offline state.

## Local development

### Without Docker

Use JDK 21 or newer and Node.js 22 with npm. The included Maven Wrapper targets Java 21 bytecode, including when built with JDK 26. Run these commands from the repository root in separate terminals.

```sh
cd backend
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

```sh
cd frontend
npm ci
npm run dev
```

Open [localhost:5173](http://localhost:5173). H2 resets on backend restart. Vite defaults to `http://localhost:8080` and `ws://localhost:8080/ws/telemetry`. Override them in `frontend/.env.local` with `VITE_API_URL` and `VITE_WS_URL`. The API URL is the server origin without `/api`.

### Docker Compose

Stop local services using ports 5173, 8080 or 5432 first. Install Docker with Compose. The images support ARM64 and AMD64.

```sh
cp .env.example .env  # first run only
docker compose config --quiet
docker compose up --build -d
docker compose logs -f backend
```

Open [localhost:5173](http://localhost:5173). nginx serves the SPA and proxies `/api/` and `/ws/telemetry` to Spring. The backend is also reachable on port 8080. Compose reads the root `.env` and passes the two public Vite URLs at build time. Rebuild after changing them. Keep the sample database credentials local.

`docker compose down` preserves the PostgreSQL volume. For a hybrid setup, start only `docker compose up -d postgres`, then run `./mvnw spring-boot:run` in `backend` with the default credentials. Spring reads process environment variables directly. It does not load the root `.env`.

## Verification and smoke tests

```sh
(cd backend && ./mvnw -B -ntp -Dspring.profiles.active=dev clean verify)
(cd frontend && npm ci && npm run typecheck && npm run build)

curl -fsS http://localhost:8080/api/health
curl -fsS http://localhost:8080/api/sandbox | jq '.zones[].name'
curl -fsS 'http://localhost:8080/api/incidents?state=OPEN&severity=CRITICAL'
curl -fsS http://localhost:8080/api/incidents/export.csv -o incidents.csv

./scripts/smoke.sh
./scripts/smoke.sh --fault
```

Run the browser regression suite with `cd frontend && npm run test:e2e` after `npm ci`. It uses installed Google Chrome and starts its own Vite and H2 services on ports 5174 and 18767. Leave both ports free. The tests exercise live controls, all four fault types, placement, threshold edits, CSV downloads, reconnects, and replay.

The Bash script requires curl and jq. The default run is read-only. Use `--fault` on an unpaused test sandbox with no active faults. It injects a temporary power spike, acknowledges the resulting incident, clears that fault, and checks recovery and replay. The incident remains in history. Set `API_URL=http://localhost:5173` for the Compose proxy or use the Render HTTPS origin for a deployed check.

## API

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/api/health` | Process liveness |
| GET | `/api/sandbox` | Layout, sensors, controls, latest readings, active faults and recent incidents |
| GET, POST | `/api/sensors` | List or place a sensor |
| GET, PATCH, PUT, DELETE | `/api/sensors/{id}` | Read, edit thresholds, move within a zone or retire a sensor |
| POST | `/api/simulation/control` | Set `paused` and/or `speed` (1, 2, 5) |
| POST | `/api/faults/inject` | Supply `zoneId`, `faultType` and optional `severity`, `durationSeconds` (1–3600) |
| POST | `/api/faults/{id}/clear`, `/api/faults/clear-all` | Stop one or all faults |
| GET | `/api/incidents`, `/api/incidents/export.csv` | JSON or CSV with optional `state` and `severity` filters |
| POST | `/api/incidents/{id}/acknowledge` | Acknowledge an open alert |
| GET | `/api/replay?from=…&to=…&zoneId=…` | Ordered frames, sensor configuration changes and overlapping incidents. Use ISO-8601 timestamps up to one hour apart. Omit `zoneId` for all zones. |
| WS | `/ws/telemetry` | JSON snapshots with control state, readings, incident changes and active faults |

Sensor coordinates are zero-based within a zone. Choose `COOLING_FAILURE`, `DOOR_STUCK_OPEN`, `POWER_SPIKE` or `PACKET_DROP`. Speed advances the physics per tick. Fault expiry follows wall time even while paused.

## Free-tier deployment

### 1. Neon Free · PostgreSQL

For local verification after Neon CLI setup, run `node scripts/neon-backend.mjs` from the repository root. It reads `DATABASE_URL_UNPOOLED` from the ignored `.env.local` and verifies the server certificate with Java’s trust store. Stop the local simulator before deploying another instance against that branch.

Create a project near the intended Render region. In **Connect**, select the database and owner role. Copy the direct host, database name, role and password. Use the [JDBC connection format](https://neon.com/docs/guides/java) below. The role needs schema creation and alteration privileges on first startup.

[Neon Free scales down after five idle minutes](https://neon.com/docs/introduction/scale-to-zero). The running simulator writes every second, so an active backend can keep the database awake. Watch compute and storage usage.

### 2. Render Free · Spring Boot

Connect the GitHub repository to a new **Web Service**. Choose Docker, Free, root directory `backend`, Dockerfile path `./Dockerfile`, build context `.`, and health check `/api/health`. Leave the start command unset. Use one instance. Set these environment variables with your Neon values.

```dotenv
SPRING_DATASOURCE_URL=jdbc:postgresql://YOUR_HOST.neon.tech:5432/neondb?sslmode=require
SPRING_DATASOURCE_USERNAME=YOUR_ROLE
SPRING_DATASOURCE_PASSWORD=YOUR_PASSWORD
CORS_ALLOWED_ORIGINS=http://localhost:5173
```

Leave `SPRING_PROFILES_ACTIVE` unset. The Java 21 image binds to `0.0.0.0` on [Render's supplied PORT](https://render.com/docs/web-services), with 8080 as the local fallback. Deploy, copy the public URL and run `API_URL=https://YOUR_SERVICE.onrender.com ./scripts/smoke.sh`. Check the sandbox endpoint too if a database connection fails after startup.

### 3. Vercel Hobby · React

Import the same repository. Choose root directory `frontend`, framework Vite, Node.js 22, build command `npm run build`, and output `dist`. The [SPA rewrite](https://vercel.com/docs/frameworks/frontend/vite) lives in `frontend/vercel.json`. Set both public production variables before building.

```dotenv
VITE_API_URL=https://YOUR_SERVICE.onrender.com
VITE_WS_URL=wss://YOUR_SERVICE.onrender.com/ws/telemetry
```

Deploy, then replace Render's `CORS_ALLOWED_ORIGINS` with the exact Vercel production origin, for example `https://YOUR_APP.vercel.app`. Use comma-separated origins without trailing slashes if also testing locally. Save and redeploy Render. Verify **Connected**, changing readings and a [secure WebSocket](https://render.com/docs/websocket) upgrade (HTTP 101) in browser developer tools. Redeploy Vercel whenever its build variables change. Keep database credentials exclusively on Render.

## Engineering Trade-offs & Failure Modes

- **WebSocket vs SSE.** SSE could handle this one-way stream with built-in retries. A plain JSON socket leaves room for bidirectional controls. Today REST handles mutations. A 12-second watchdog detects stalls, retries back off from 1 to 30 seconds, and reconnects fetch a fresh snapshot. Slow clients can miss ticks.
- **Alert noise.** Three consecutive breaches delay detection but suppress spikes. Events deduplicate by sensor and fault context. Escalation updates the existing event. A safety margin below warning prevents repeated reopening during recovery.
- **Bounded telemetry.** Minute-wise cleanup keeps roughly 57,600 readings per hour at 16 sensors. Incident and fault records persist separately. Replay uses recorded statuses, labels, positions and thresholds, including retired devices. Older rows without snapshots use estimated metadata until they expire. In-memory physics and breach counters reset on restart.
- **Shared sandbox.** Everyone can change the same simulation. CORS controls browser origins only. Use synthetic data, isolate the database and add quotas or per-visitor sessions before exposing a high-traffic demo.
- **At 10,000 sensors.** One reading per second yields 36 million rows per hour. Per-row inserts, a single scheduler, full snapshots and browser rendering become bottlenecks. Partition workers by facility, batch writes into time partitions, stream subscribed deltas, and downsample long chart windows.
