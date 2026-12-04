# FTTH Planner

A web tool for planning Fiber-To-The-Home networks: draw network assets and cables on a map, manage projects, run field surveys and check the network logic.

| Layer    | Stack |
|----------|-------|
| Frontend | Angular 22 (standalone, signals), Angular Material, OpenLayers |
| Backend  | Java 21, Spring Boot 3.5 (Web, Security, Data JPA, Validation), Hibernate Spatial, MapStruct, springdoc |
| Database | PostgreSQL 16 + PostGIS 3.4, Flyway |

## Status

| Phase | Scope | State |
|-------|-------|-------|
| 1 | Scaffolding, Docker Compose, DB schema | **done** |
| 2 | Auth (register/login/JWT) + guards + user admin | **done** |
| 3 | Dashboard + project CRUD | **done** |
| 4 | Map: draw / save / load / edit | **done** |
| 5 | Survey module (+ PWA, offline capture) | **done** |
| 6 | Network logic, import/export, tests, polish | **done** |

## Quick start (Docker)

Requires Docker Desktop.

```bash
cp .env.example .env          # adjust secrets if needed
docker compose up --build
```

| URL | What |
|-----|------|
| http://localhost:8081 | Frontend (nginx, proxies `/api` to the backend) |
| http://localhost:8080/swagger-ui.html | API docs |
| http://localhost:8080/api/v1/system/info | API + PostGIS + schema version |
| localhost:5432 | PostGIS (`ftth` / `ftth`) |

## Local development

Requires JDK 21+, Node 22+ and Docker (for the database and integration tests). You don't need Maven installed: use the wrapper (`./mvnw`, or `mvnw.cmd` on Windows).

```bash
# 1. Database only
docker compose up -d db

# 2. Backend (runs Flyway migrations on start)
cd backend
./mvnw spring-boot:run

# 3. Frontend (dev server proxies /api -> localhost:8080, see proxy.conf.json)
cd fronted
npm install
npm start                     # http://localhost:4200
```

### Tests

```bash
cd backend
./mvnw test     # unit + web-slice tests (no Docker needed)
./mvnw verify   # + integration tests (*IT) against a real PostGIS via Testcontainers

cd fronted
npx ng test --watch=false
```

### Configuration

The backend is configured through environment variables (defaults in `backend/src/main/resources/application.yml`):

| Variable | Default | Notes |
|----------|---------|-------|
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | local compose DB | |
| `JWT_SECRET` | dev-only value | **≥ 32 chars; required in `prod` profile** |
| `JWT_ACCESS_TTL` / `JWT_REFRESH_TTL` | `PT15M` / `P7D` | ISO-8601 durations |
| `JWT_REFRESH_TTL_REMEMBER_ME` | `P30D` | session length with "remember me" |
| `AUTH_MAX_FAILED_LOGINS` / `AUTH_LOCKOUT_WINDOW` | `5` / `PT15M` | failed-login throttling per account |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:4200` | comma-separated |
| `PHOTO_STORAGE_DIR` | `./data/photos` | survey photo files |
| `SPRING_PROFILES_ACTIVE` | `dev` | `prod` has no secret defaults and Swagger off |

## Authentication and roles

| Endpoint | Access | Purpose |
|----------|--------|---------|
| `POST /api/v1/auth/register` | public | Create an account |
| `POST /api/v1/auth/login` | public | Email + password (+ `rememberMe`) → access + refresh token |
| `POST /api/v1/auth/refresh` | public | Rotate the refresh token, get a new access token |
| `POST /api/v1/auth/logout` | public | Revoke a refresh token |
| `GET /api/v1/auth/me` | signed in | Current user |
| `GET /api/v1/users?q=&page=&size=` | ADMIN | Users of my organization |
| `PATCH /api/v1/users/{id}` | ADMIN | `{ "enabled": true, "roles": ["PLANNER"] }` |

**Registration.** The first person to register a new organization name becomes its **ADMIN** and is signed in right away. Registering with an existing organization name (case-insensitive) creates a **disabled VIEWER** that one of that organization's admins must approve on the *Users* page. Without this step, anyone could join any organization just by typing its name.

**Tokens.**
- Access tokens are HS256 JWTs that last 15 minutes and carry the user id, organization and roles.
- Refresh tokens are random 256-bit strings. Only their SHA-256 hash is stored. They are **rotated** on every refresh but keep the session's original expiry (7 days, or 30 with *remember me*).
- If a refresh token that was already rotated is presented again more than 30 seconds later, it is treated as stolen and **every session of that user is revoked**. The 30-second grace covers two tabs refreshing at the same time.
- Disabling a user or changing their roles revokes their refresh tokens, so the change takes effect within one access-token lifetime.

**Brute force.** After 5 failed logins for an account within 15 minutes, further attempts get `429` until the window passes. A successful login resets the count.

**Frontend.**
- *Remember me* keeps the session in `localStorage` (shared across tabs, survives a browser restart). Otherwise it uses `sessionStorage` (this tab only).
- The HTTP interceptor renews an expiring token before sending a request. On a `401` it refreshes once and retries. If renewal fails, it sends the user to `/login?returnUrl=…`.
- Route guards (`authGuard`, `guestGuard`, `roleGuard` with `data.roles`) only control what the UI shows. The API enforces the same rules with `@PreAuthorize`.

| Role | Projects | Users |
|------|----------|-------|
| ADMIN | create, edit, delete any | administer |
| PLANNER | create, edit any; delete only projects they own | — |
| SURVEYOR | read | — |
| VIEWER | read | — |

Each project response includes `canEdit` and `canDelete` for the caller. The UI uses these flags to show or hide buttons, and the API enforces the same rules.

## Projects and dashboard

| Endpoint | Access | Purpose |
|----------|--------|---------|
| `GET /api/v1/projects?q=&status=&page=&size=&sort=` | signed in | List projects. `q` matches name, code or area (case-insensitive) |
| `GET /api/v1/projects/{id}` | signed in | One project, with its boundary as GeoJSON |
| `POST /api/v1/projects` | ADMIN, PLANNER | Create. The owner defaults to the caller |
| `PUT /api/v1/projects/{id}` | ADMIN, PLANNER | Update. Send the `version` you loaded; `409` if someone saved in between |
| `DELETE /api/v1/projects/{id}` | ADMIN, owning PLANNER | Deletes the project with its whole network design and surveys |
| `GET /api/v1/projects/owner-candidates` | ADMIN, PLANNER | Enabled admins and planners who can own a project |
| `GET /api/v1/dashboard[?projectId=]` | signed in | KPIs, chart data, recent projects and activity, project extents |

**Project boundary.** Optional. A GeoJSON `Polygon` in EPSG:4326, drawn on a small map in the project form. Invalid shapes, such as self-intersecting polygons or unclosed rings, are rejected with `400` before they reach the database.

**Dashboard numbers**
- *Fiber length* = sum of cable `length_m + slack_m`.
- *Homes passed* = homes of CUSTOMER premises inside the project's SERVICE_AREA zones, each counted once even where areas overlap; an empty `homes_count` counts as 1. Projects without a service area count all their customers.
- *Survey completion* = approved surveys ÷ all surveys.
- The map shows each project's boundary, or else the extent of its features.

Every number is limited to the caller's organization.

**Charts** are built in plain SVG and HTML, with no chart library. They use a color palette checked for color-blind safety in light and dark mode. Every chart has a hover/keyboard tooltip and a *Table* view.

## Network map

Open it from a project ("Open map") or from **Map** in the sidebar, which offers a project picker.

### API

Each layer is a resource under its project. Data is GeoJSON in EPSG:4326 (`[lon, lat]`).

| Layer | Geometry | Path |
|-------|----------|------|
| Assets (OLT, FDT, FDB/FAT, splitter, splice closure, handhole, pole, customer) | Point | `/api/v1/projects/{id}/assets` |
| Cables (feeder, distribution, drop) | LineString | `/api/v1/projects/{id}/cables` |
| Ducts / trenches | LineString | `/api/v1/projects/{id}/ducts` |
| Zones (service area, FDT/FAT coverage, survey area) | Polygon | `/api/v1/projects/{id}/zones` |

| Method | Access | Notes |
|--------|--------|-------|
| `GET …/{layer}?bbox=minLon,minLat,maxLon,maxLat` | signed in | Returns a `FeatureCollection` of features that overlap the box. Without `bbox`, returns the whole layer. Capped at 5,000; `"truncated": true` means zoom in |
| `GET …/{layer}/{fid}` | signed in | One feature |
| `POST …/{layer}` | ADMIN, PLANNER | Body: `{"type":"Feature","geometry":…,"properties":{…}}` |
| `PUT …/{layer}/{fid}` | ADMIN, PLANNER | Replaces geometry and attributes. `properties.version` is required; `409` if someone else saved first |
| `DELETE …/{layer}/{fid}` | ADMIN, PLANNER | |
| `GET /api/v1/projects/{id}/features/search?q=` | signed in | Name or code across all layers, up to 20 hits with center and bbox |

Responses include `lengthM` (cables and ducts) or `areaM2` (zones), calculated by the database on the WGS84 ellipsoid. Validation errors come back per field, e.g. `{"errors":{"capacity":"must be greater than 0"}}`. Cross-field rules also return `400`: a splitter ratio is only allowed on splitters, a household count only on customers, and the geometry type must match the layer. A splitter's capacity defaults to its ratio (1:32 → 32 ports). Every change is recorded in the audit log and updates the project's "last updated" time.

### Editing

| Action | How |
|--------|-----|
| Draw | Choose a type under the point / line / polygon tools. Click to place points; double-click to finish a line or polygon. **Backspace** removes the last point, **Esc** cancels the sketch |
| Fast entry | After a feature is drawn, its form opens. Press **Enter** to save, and the same tool is ready for the next feature |
| Select and edit | Click a feature. Drag vertices to reshape (drag an edge to add a vertex, Alt+click to remove one). Switch the form to **Move** to drag a whole line or polygon. New points and vertices snap to existing features |
| Delete | **Delete** key or the form's Delete button (asks for confirmation) |
| Measure | Ruler tool, distance or area, measured on the ellipsoid |
| Find | Search box: name or code across all layers. Zooms to the feature and selects it |
| Layers | Show/hide, opacity and lock per layer, streets or satellite basemap, legend. Settings are remembered in this browser |

While a feature has unsaved changes, clicking another feature does nothing; you're asked to save or discard first. Leaving the page also asks for confirmation.

How the map draws features:
- **Status** is shown by line style and fill, never by color alone: dashed and hollow = planned, dash-dot and half-filled = under construction, solid = built.
- **Asset types** each have their own shape *and* color.
- **Cable colors** match the dashboard: feeder blue, distribution orange, drop aqua.

**Satellite imagery** defaults to Esri World Imagery, which requires attribution and is subject to Esri's terms. Before production use, set a licensed provider in `MAP_CONFIG` (`fronted/src/app/core/config/map.config.ts`).

## Field surveys

A planner creates a survey task with a project, title, instructions, surveyor, due date and an optional area drawn on a map. The surveyor captures points on a phone. A reviewer then approves the survey or rejects it with a comment.

```
ASSIGNED ──START──▶ IN_PROGRESS ──SUBMIT──▶ SUBMITTED ──APPROVE──▶ APPROVED
                         ▲                      │                      │
                         └──REOPEN── REJECTED ◀─┘ REJECT               │
                         └────────────── REOPEN (reviewer) ────────────┘
```

| Who | Can |
|-----|-----|
| ADMIN, PLANNER | Create, edit and delete tasks; approve or reject (a rejection needs a comment); reopen approved surveys |
| The assigned surveyor (or an ADMIN) | Capture, edit and delete points and photos while the survey is open; submit |
| Everyone in the organization | View surveys, points and photos |

Rules enforced by the server:
- **Independent review:** nobody can approve or reject a survey assigned to themselves.
- **Submit needs data:** at least one point must be captured first.
- **Capturing reopens automatically:** a new point in an ASSIGNED or REJECTED survey moves it to IN_PROGRESS.
- **Closed means closed:** points can't be changed while a survey is SUBMITTED or APPROVED.

### Capturing on a phone (`/surveys/{id}/capture`)
- **One-tap capture.** "Capture point here" uses the browser's Geolocation API (high accuracy) and records the accuracy radius. Fixes worse than ±25 m are flagged. Without GPS, use **Place on map**.
- **Quick attributes:** tap chips for pole condition, duct availability, obstruction and building type; a stepper for the number of homes; free-text remarks.
- **Photos from the camera** (`capture="environment"`) are shrunk on the phone to ≤ 2048 px JPEG before upload. That saves mobile data and strips EXIF metadata, including the phone's own GPS tag.
- **Offline capture:**
  - Point IDs are generated on the device and uploaded with `PUT …/points/{id}`, so re-sending the same capture never creates a duplicate.
  - Without a connection, points wait in a queue on the device and are sent automatically when the connection returns.
  - Photos need a connection.
- **Installable as an app (PWA)**, with a manifest and service worker. Only the app shell is cached; API data is never cached on the device.

> Geolocation, camera capture and service workers only work over **HTTPS** (or `localhost`). Put the frontend behind TLS for field use.

### Photos
- Stored outside the database, at `surveys/<survey>/<point>/<photo>.<ext>` under `PHOTO_STORAGE_DIR` (a Docker volume in `docker-compose.yml`). The `PhotoStorage` interface allows switching to object storage later.
- The **file type is checked from the bytes** (JPEG, PNG, WebP, HEIC), never from the file name or header. Limits: 15 MB per photo, 10 per point.
- Photos are served only to signed-in members of the organization, with `nosniff`. Files are deleted only after the database delete commits.

### API
| Endpoint | Purpose |
|----------|---------|
| `GET /api/v1/surveys?projectId=&status=&mine=true` | List; each item includes the caller's `permissions` and available `actions` |
| `POST /api/v1/projects/{id}/surveys` · `GET/PUT/DELETE /api/v1/surveys/{id}` | Task CRUD (PUT needs `version`) |
| `POST /api/v1/surveys/{id}/transitions` | `{"action":"SUBMIT"}` · `{"action":"REJECT","comment":"…"}` … |
| `GET /api/v1/surveys/{id}/points` · `PUT/DELETE …/points/{pointId}` | Points as GeoJSON; PUT is idempotent |
| `POST …/points/{pointId}/photos` (multipart `file`) · `GET/DELETE /api/v1/surveys/{id}/photos/{photoId}` | Photos |
| `GET /api/v1/projects/{id}/survey-points?bbox=` | Points with their survey's status, for the network map |

On the **network map**, survey points are a read-only layer. Each marker combines a status color with a glyph: hollow = assigned, ▶ = in progress, ↑ = submitted, ✓ = approved, ✕ = rejected. Click one for details and a link to its survey.

**Fonts** (Roboto and Material Symbols) ship with the app from npm instead of loading from Google Fonts. The app makes no calls to Google, which avoids the GDPR issue with remotely loaded Google Fonts. Map tiles still load from OpenStreetMap.

## Network logic

### Automatic connectivity
After every change to a project's network (single edits and imports alike), one set-based SQL pass refreshes:

| What | Rule |
|------|------|
| Cable / duct `from_asset_id`, `to_asset_id` | The nearest asset within **2 m** of the first / last vertex. When an FDT and its splitter share a spot, the splitter wins |
| Splitter `parent_asset_id` | The nearest FDT, FAT, splice closure or OLT within **5 m**: the splitter sits *inside* it |
| Zone `homes_passed` | Sum of `homes_count` of customer premises inside the zone (`ST_Intersects`) |

Recomputing the whole project each time uses the GiST indexes and nearest-neighbour search (`<->`), so it stays fast and can never drift out of sync. Tolerances can be changed with `app.network.snap-tolerance-m` and `app.network.container-tolerance-m`.

The attribute form shows the result: *From OLT-1 → To FDT-1*, *Inside FDT-1*, *7 homes passed*, or a warning when a cable end isn't connected.

### Network check (`GET /api/v1/projects/{id}/network/analysis`)
Click the **Check network** toolbar button (stethoscope icon) on the map. The analysis:
1. builds a graph: assets are nodes, cables are edges (length + slack), and a splitter is joined to its container by a zero-length link. Ducts carry no fiber and are ignored;
2. finds every customer's **shortest fiber path from any OLT** (Dijkstra from all OLTs at once);
3. walks the path to find the **splitter cascade**: one splitter per site, the one the path traverses, or else the site's largest (a conservative choice);
4. computes the **optical loss budget** for each customer:

   | Term | Default |
   |------|---------|
   | Fiber | km × 0.35 dB/km (worst case at 1310 nm) |
   | Splitters | 1:2 3.7 · 1:4 7.3 · 1:8 10.5 · 1:16 13.7 · 1:32 17.1 · 1:64 20.5 · 1:128 23.8 dB |
   | Connectors | (2 + 2 per splitter) × 0.3 dB |
   | Splices | (cables on path + 1) × 0.1 dB |
   | Budget | GPON B+ 28 dB (C+ 32, XGS-PON N1 29 / N2 31 selectable), 3 dB margin |

   Status: **Pass** (headroom ≥ margin), **Low margin** (within budget), **Over budget**.
5. reports **issues**:
   - errors: no OLT, unreachable customer, total split above 1:64, over budget, overloaded splitter (more outputs used than its ratio);
   - warnings: unconnected cable end, more than 2 cascade levels, no splitter on the path, low margin, unreachable FDT/FAT/splitter.

All the settings above are query parameters. The panel lists issues (click one to zoom to it and select it), shows the worst customers with a per-term loss breakdown, and draws rings on the map at problem spots.

The analyzer is plain Java with no database access (`NetworkAnalyzer`) and is unit-tested on hand-built networks.

### Nearest asset (`GET …/network/nearest?lon=&lat=&types=FAT&limit=3`)
Uses PostGIS nearest-neighbour search (`ORDER BY geom <-> point`) on the spatial index, and reports the true geodesic distance. When a customer is selected on the map, the form lists the nearest FDB/FATs with **Connect with drop**, which draws the drop cable and links it automatically.

## Import and export

| | Formats | Notes |
|--|---------|-------|
| **Export** `GET …/export?format=` | `geojson`, `kml`, `shapefile` | All layers. KML has one folder per layer, with every attribute in `ExtendedData`. Shapefile is a zip with `.shp/.shx/.dbf/.prj/.cpg` per layer (WGS84, UTF-8) |
| **Import** `POST …/import` (multipart) | `.geojson/.json`, `.kml`, `.kmz` | WGS84 coordinates. Multi-geometries are split into single features |

How import works:
- **Choosing a layer:** an explicit `layer` property wins, then a type key (`assetType`, `cableType`, `ductType`, `zoneType`), then the geometry type with the dialog's defaults. Values are normalized (`"under construction"` → `UNDER_CONSTRUCTION`), and IDs or computed fields from other systems are dropped.
- **Check first, then import:** the default is a dry run, which returns counts per layer and numbered errors. A real import writes **all features or none**, using the same validation as a single save. Afterwards, connections and homes passed are recomputed once and one audit entry is written.
- **Safety:** XML is parsed with DOCTYPE, external entities and XInclude disabled. KMZ unpacking is size-limited. Files are capped at 25 MB and 50,000 features.
- **Round trip:** an exported KML (or GeoJSON) imports back without losing attributes.
- **No Shapefile import:** a Shapefile can be converted to GeoJSON in QGIS first.

## Testing

| Suite | Command | Count | Needs |
|-------|---------|-------|-------|
| Backend unit + web-slice | `./mvnw test` | 78 | JDK 21+ |
| Backend integration (Testcontainers PostGIS) | `./mvnw verify` | 56 | Docker |
| Frontend unit (Vitest) | `npx ng test --watch=false` | 57 | Node |

The integration tests cover:
- the schema and its triggers;
- auth flows: registration, approval, rotation, reuse detection and throttling;
- project permissions, edit conflicts and organization isolation;
- dashboard totals;
- every network layer, including bbox, validation and audit;
- the full survey workflow with photos;
- connectivity, analysis, homes passed, nearest-asset search, and import and export (including the KML round trip).

## Production checklist

- Serve the frontend over **HTTPS** (GPS, camera capture and the service worker require it). Set `SPRING_PROFILES_ACTIVE=prod` with real `JWT_SECRET`, `DB_*` and `CORS_ALLOWED_ORIGINS`.
- Replace the Esri satellite source in `MAP_CONFIG` with a licensed imagery provider. OSM tiles also have a [usage policy](https://operations.osmfoundation.org/policies/tiles/); use a commercial or self-hosted tile server for heavy use.
- Back up the `pgdata` **and** `photos` volumes together. For multi-instance deployments, move photos to object storage by implementing `PhotoStorage`.
- Refresh tokens are kept in browser storage. If your threat model requires it, switch to httpOnly cookies, which also means adding CSRF protection.

## Folder structure

```
.
├── docker-compose.yml          db (postgis) + backend + frontend
├── .env.example
├── backend/                    Spring Boot API
│   ├── Dockerfile
│   ├── pom.xml
│   └── src/
│       ├── main/java/com/ftthplanner/
│       │   ├── FtthPlannerApplication.java
│       │   ├── config/         AppProperties, Security, CORS, OpenAPI, Web
│       │   ├── common/
│       │   │   ├── error/      ApiException hierarchy + GlobalExceptionHandler (RFC 7807)
│       │   │   ├── geo/        BoundingBox (?bbox=) + converter
│       │   │   └── web/        PageResponse
│       │   ├── system/         GET /api/v1/system/info
│       │   │   ── later phases add one package per module, each with
│       │   │      controller/ service/ repository/ domain/ dto/ mapper/
│       │   ├── auth/           JWT, refresh tokens, login throttling, /auth endpoints
│   ├── user/           users, roles, admin endpoints (+ organization/, audit/)
│       │   ├── project/        project CRUD, permissions, owner lookup
│   ├── dashboard/      KPI / chart aggregates (SQL)
│       │   ├── network/        features API: one generic service + a LayerHandler per table,
│   │   │               NetworkMaintenance (connectivity, containers, homes passed)
│   │   ├── analysis/   NetworkAnalyzer (paths, cascade, issues), LossBudget, nearest
│   │   └── io/         GeoJSON/KML/KMZ reader, KML + Shapefile writers, import/export
│       │   └── survey/         tasks, workflow state machine, points, photos (+ storage/)
│       ├── main/resources/
│       │   ├── application.yml, application-dev.yml, application-prod.yml
│       │   └── db/migration/   V1..V8 Flyway scripts
│       └── test/java/…         *Test (unit) and *IT (Testcontainers)
└── fronted/                    Angular app
    ├── Dockerfile, nginx.conf, proxy.conf.json
    └── src/app/
        ├── app.config.ts, app.routes.ts
        ├── core/               api config, auth (service, interceptor, guards, token storage)
        ├── layout/shell/       toolbar + responsive sidenav
        ├── shared/             charts (bar list, segmented bar, line), maps, UI bits, formatting
        └── features/
            ├── auth/           login, register
            ├── users/          user administration (ADMIN)
            ├── dashboard/
            ├── map/            OpenLayers editor: map engine, styles, attribute form, layer panel, search
            ├── projects/       list, detail, create/edit form, boundary editor
            └── surveys/        list, form, detail, mobile capture (offline outbox), survey map
```

## Database

All geometries are stored in **EPSG:4326** with GiST indexes. Lengths and areas are computed on the WGS84 spheroid by casting to `geography` (`ST_Length(geom::geography)`, `ST_Area(geom::geography)`). This gives sub-metre accuracy anywhere without choosing a UTM zone. Web Mercator (3857) is only used for display: it overstates distances by 1/cos(latitude), about +41 % at 45°.

Derived values are maintained by triggers, so every writer (API, imports, manual SQL) gets the same results:

- `cables.length_m` and `ducts.length_m`: recomputed when `geom` changes
- `zones.area_m2`: recomputed when `geom` changes
- `updated_at` on every table that has it

Enumerations are `varchar` + `CHECK` constraints rather than PostgreSQL enums, so adding a value is a one-line migration and maps cleanly to Java enums.

### ER diagram

```mermaid
erDiagram
    organizations ||--o{ users : employs
    organizations ||--o{ projects : owns
    users }o--o{ roles : "user_roles"
    users ||--o{ refresh_tokens : has
    users ||--o{ projects : "owner_id"

    projects ||--o{ network_assets : contains
    projects ||--o{ cables : contains
    projects ||--o{ ducts : contains
    projects ||--o{ zones : contains
    projects ||--o{ surveys : has

    network_assets ||--o{ network_assets : "parent_asset_id (e.g. splitter in FDT)"
    network_assets ||--o{ cables : "from_asset_id / to_asset_id"
    network_assets ||--o{ ducts : "from_asset_id / to_asset_id"
    network_assets ||--o{ zones : "serving_asset_id"
    cables }o--o{ ducts : "cable_ducts"

    users ||--o{ surveys : "assigned_to"
    surveys ||--o{ survey_points : contains
    survey_points ||--o{ survey_photos : has

    organizations {
        uuid id PK
        varchar name UK
    }
    users {
        uuid id PK
        uuid organization_id FK
        varchar full_name
        varchar email UK "lower-case"
        varchar password_hash "BCrypt"
        boolean enabled
    }
    roles {
        smallint id PK
        varchar name UK "ADMIN PLANNER SURVEYOR VIEWER"
    }
    refresh_tokens {
        uuid id PK
        uuid user_id FK
        varchar token_hash UK "SHA-256"
        timestamptz expires_at
        timestamptz revoked_at
    }
    projects {
        uuid id PK
        uuid organization_id FK
        varchar name
        varchar area_name
        varchar status
        uuid owner_id FK
        geometry boundary "Polygon 4326"
    }
    network_assets {
        uuid id PK
        uuid project_id FK
        varchar asset_type "OLT FDT FAT SPLITTER SPLICE_CLOSURE HANDHOLE POLE CUSTOMER"
        varchar status "PLANNED UNDER_CONSTRUCTION BUILT"
        int capacity
        varchar splitter_ratio "1:2 .. 1:128"
        uuid parent_asset_id FK
        int homes_count
        jsonb properties
        geometry geom "Point 4326"
    }
    cables {
        uuid id PK
        uuid project_id FK
        varchar cable_type "FEEDER DISTRIBUTION DROP"
        int core_count
        varchar fiber_type
        uuid from_asset_id FK
        uuid to_asset_id FK
        numeric length_m "trigger"
        numeric slack_m
        geometry geom "LineString 4326"
    }
    ducts {
        uuid id PK
        uuid project_id FK
        varchar duct_type "DUCT TRENCH MICRODUCT CONDUIT"
        int diameter_mm
        int sub_duct_count
        numeric length_m "trigger"
        geometry geom "LineString 4326"
    }
    zones {
        uuid id PK
        uuid project_id FK
        varchar zone_type "SERVICE_AREA FDT_ZONE FAT_ZONE SURVEY_AREA"
        uuid serving_asset_id FK
        int homes_passed
        numeric area_m2 "trigger"
        geometry geom "Polygon 4326"
    }
    surveys {
        uuid id PK
        uuid project_id FK
        varchar title
        uuid assigned_to FK
        varchar status "ASSIGNED IN_PROGRESS SUBMITTED APPROVED REJECTED"
        date due_date
        geometry area "Polygon 4326"
    }
    survey_points {
        uuid id PK
        uuid survey_id FK
        varchar pole_condition
        varchar duct_availability
        varchar obstruction
        varchar building_type
        int homes_count
        numeric gps_accuracy_m
        geometry geom "Point 4326"
    }
    survey_photos {
        uuid id PK
        uuid survey_point_id FK
        varchar storage_key UK
        varchar content_type
        bigint size_bytes
    }
    audit_log {
        bigint id PK
        uuid organization_id FK
        uuid user_id FK
        varchar action
        varchar entity_type
        uuid entity_id
        uuid project_id
        jsonb changes
    }
```

Every editable table also has `created_at`, `updated_at`, `created_by` and `updated_by`. Tables edited concurrently on the map have a `version` column for optimistic locking, so two planners can't silently overwrite each other.
