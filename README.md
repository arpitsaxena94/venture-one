# VENTURE ONE — Hybrid Business Analytics

## Production stack
- Java 17 + Spring Boot 3.4.3
- Spring Data JPA / Hibernate
- PostgreSQL 17 on Neon
- Render web service
- Responsive HTML/CSS/JavaScript frontend and Electron desktop launcher

## Included
- Multi-venture portfolio, finance, tasks, CRM, team, inventory, marketing, documents and reports.
- Shared PostgreSQL JSON state API (GET/PUT /api/state).
- Social Media Manager and manual metrics.
- System Connectors for SHUBH LABH and ComicVerse.
- Deterministic AI Business Assistant based on entered workspace data.
- API Basic authentication; all /api routes require configured admin credentials except /api/health.

## Database
The production database is PostgreSQL. Configure these environment variables:
- DB_URL (Neon pooled or direct JDBC URL; include sslmode=require)
- DB_USERNAME
- DB_PASSWORD
- VENTURE_ADMIN_USER
- VENTURE_ADMIN_PASSWORD

Never commit credentials. The application fails to start if the admin password is missing.

## Run locally (Windows)
1. Install Java 17 and Maven.
2. Set DB_URL, DB_USERNAME, DB_PASSWORD, VENTURE_ADMIN_USER and VENTURE_ADMIN_PASSWORD in your environment.
3. Run `mvn clean spring-boot:run`.
4. Open `http://localhost:8090`.
5. On first API use, enter the configured username and password. Credentials are kept only for the current browser tab session.

Build:
`mvn clean package -DskipTests`

## Render
Use Docker runtime with the repository Dockerfile. Set the five environment variables above in Render. The service exposes port 8090 via Render's PORT variable and uses `/api/health` as its health check.

## SHUBH LABH connector
The default private LAN address is intentionally not configured in cloud deployment. A Render-hosted service cannot reach a private LAN IP such as 192.168.x.x without a secure VPN/outbound agent. Do not expose the shop API or database publicly.

## ComicVerse connector
Set COMICVERSE_URL to its real HTTPS API base URL. Health probing verifies reachability only; it does not import business metrics unless the API contract is implemented.

## Data model and security
- Workspace collections remain in one JSON state row for MVP compatibility.
- This is a single-admin deployment, not a multi-tenant system.
- API routes are protected with HTTP Basic authentication over HTTPS.
- Rotate credentials if they are ever shared or exposed. Configure regular Neon backups and export workspace JSON backups.
- Never expose Neon connection strings in source control.


## Per-project business analytics
Each startup/project has an isolated business analytics workspace for privacy-safe visitor trends, recent anonymous visitors, verified ads earnings, premium revenue, refunds and revenue mix. Integration contracts and payload examples: [Project analytics integration](docs/project-analytics-integration.md). Metrics remain unavailable until the relevant project-side server integration and provider credentials are configured.
