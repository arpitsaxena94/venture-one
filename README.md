# VENTURE ONE — Hybrid Full Stack Upgrade

## Stack
- Java 17
- Spring Boot 3.4.3
- Spring Data JPA / Hibernate
- MySQL 8
- Existing responsive HTML/CSS/JavaScript frontend

## Included
- Existing multi-startup portfolio, finance, tasks, CRM, team, inventory, marketing, documents and reports.
- Shared MySQL state API (`GET/PUT /api/state`).
- Social Media Manager with account CRUD, startup mapping, profile links, followers, reach/views, engagement, revenue, expenses, status and CSV export.
- System Connectors page for SHUBH LABH local server and ComicVerse Render.
- Backend-side connector probe endpoints:
  - `POST /api/connectors/shubhlabh/probe`
  - `POST /api/connectors/comicverse/probe`
- Health endpoint: `GET /api/health`.

## Important port decision
SHUBH LABH already uses `192.168.1.58:8080`. Venture One therefore runs on **port 8090** by default to avoid a port conflict.

Open Venture One at:
`http://localhost:8090`

From another device on the same Wi-Fi:
`http://192.168.1.58:8090`

## MySQL setup
Create the database using `database/schema.sql`, or allow the JDBC URL to create it if the configured MySQL user has permission.

Default local configuration:
- Database: `venture_one`
- Username: `root`
- Password: `root`

Set environment variables if your local credentials differ:
- `DB_URL`
- `DB_USERNAME`
- `DB_PASSWORD`

Do not deploy with default credentials.

## Run on Windows
1. Extract this ZIP.
2. Open PowerShell in the extracted project folder.
3. Start MySQL 8.
4. Run:
   `mvn clean spring-boot:run`
5. Open `http://localhost:8090`.

Build a runnable JAR:
`mvn clean package -DskipTests`

Run:
`java -jar target/venture-one-1.0.0.jar`

## SHUBH LABH local connector
Default target:
- Base URL: `http://192.168.1.58:8080`
- State endpoint: `/api/state`

Configure environment variables if needed:
- `SHUBH_LABH_URL`
- `SHUBH_LABH_ENDPOINT`

The probe runs from the Venture One backend PC. Keep both PCs/servers on a network that can route to the shop server. If both apps run on the same PC, use the correct LAN address or localhost.

## ComicVerse cloud connector
Set:
- `COMICVERSE_URL=https://your-real-comicverse-render-domain`
- `COMICVERSE_ENDPOINT=/api/health`

The Render URL and health endpoint must match the actual deployed ComicVerse backend. A successful probe verifies reachability only; it does not yet import book sales, user counts or revenue. Those require the actual ComicVerse API contract and authentication.

## Social media
Social accounts and metrics are stored in Venture One's shared MySQL JSON state. The UI supports CRUD and CSV export. Metrics are manual entries in this release. Live Instagram, Facebook, YouTube, X, Pinterest, LinkedIn etc. metrics require platform developer apps, OAuth authorization and approved API scopes.

## Hybrid network limitation
A cloud-hosted Venture One instance cannot directly reach a private LAN IP such as `192.168.1.58`. This release is intended to run Venture One on the shop PC / same LAN for local SHUBH LABH probing. For remote cloud access, deploy a secure outbound local agent or VPN-based network connection. Do not expose MySQL or the shop API directly to the public internet.

## Data and security notes
- Existing data model remains in one JSON state row in MySQL for MVP compatibility.
- This is not yet a normalized multi-tenant system.
- Starter does not include user login or role permissions. Do not expose it publicly with real business data until authentication, authorization, HTTPS, audit logs and backups are implemented.
- Connector probe URLs are configured server-side through environment variables. Restrict network access to the Venture One server.
- Continue taking regular JSON backups from Settings & Backup.


## Live SHUBH LABH business-data sync
Venture One calls the documented SHUBH LABH `GET /api/state` endpoint through its backend and calculates a read-only summary:
- Total sales from `sales[].total`
- Recorded expenses from `expenses[].amount`
- Product count and low-stock count from `products[].qty` / `products[].min`
- Customer outstanding from `customers[].balance`
- Invoice count, supplier count, purchase count and pending delivery count

The summary is shown in System Connectors and saved with Venture One state. The sync does not write to SHUBH LABH.

## ComicVerse integration status
This package includes HTTPS health/reachability testing for the ComicVerse Render API. It does not yet import ComicVerse sales/revenue/books/users because the exact deployed ComicVerse reporting endpoint and response schema are not included in the source material available for this build. Do not guess those endpoint paths. Add the ComicVerse backend source/API contract to implement accurate read-only data synchronization.


## AI Business Assistant (Venture One Intelligence)
- New workspace page: AI Business Assistant, available in desktop navigation and mobile bottom navigation.
- Ask questions about recorded revenue, expenses, net result, monthly performance, best-performing venture, tasks, inventory reorder risks, CRM pipeline and social account records.
- Provides a live portfolio health snapshot and recommended actions.
- Backend endpoint: `POST /api/assistant/ask` with `{ "question": "...", "data": <current Venture One state>, "filter": "all" }`.
- This release uses deterministic, data-grounded analytics and does not call an external LLM. It requires no AI API key and does not invent missing metrics. The chat is an analytics assistant, not a general-purpose generative AI model.
- SHUBH LABH and ComicVerse data are not silently assumed to be imported; only records present in Venture One's current workspace are used in these calculations.
- The backend compilation was not run in the build environment because Maven is not installed there. JavaScript syntax validation passed. Build on Windows using `mvn clean package -DskipTests`.
