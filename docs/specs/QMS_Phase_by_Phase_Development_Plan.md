# Phase-by-Phase Development Plan
## Centralized Queue & Token Management System (QMS) Platform

> **Security-First · 10-Year Longevity Architecture · Single Multi-Tenant Codebase (`DM-A` Cloud + `DM-B` Zero-Internet Closed LAN)**

---

### Document Control

| Attribute | Details |
|---|---|
| **Document ID** | `QMS-DEV-PLAN-001` |
| **Version** | **1.0 (Execution Baseline)** |
| **Date** | 2026-12-16 |
| **Authoritative Inputs** | 1. [Centralized_QMS_Unified_SRS_v3.0.md](file:///Users/sankarm/SANKARM/QMS/Centralized_QMS_Unified_SRS_v3.0.md) *(Version 3.2 — All 16 Decisions `DEC-01`–`DEC-16` Locked)*<br>2. [QMS_SRS_v3.2_Gap_and_Impact_Analysis.md](file:///Users/sankarm/SANKARM/QMS/QMS_SRS_v3.2_Gap_and_Impact_Analysis.md) *(All 10 Gaps `GAP-01`–`GAP-10` Locked)* |
| **Release 1 Scope (`DEC-16`)** | **Phases 0, 1, 2, and 3** (`P0` Security + `P1` Core Queue/Global Tokens + `P2` Real-Time/Displays/TTS/Kiosk/Operator + `P3` Appointments/Webhooks/Manager/HQ/Signage/MIS/Closed-LAN `DM-B` Pilot) |
| **Growth Scope** | **Phase 4** (`P4`: Virtual Queue PWA, Visitor SMS/WhatsApp/DLT, ML ETA, CSAT/NPS Feedback, Visual Journey Designer, Hybrid Edge `DM-C`, SDKs & BI Export) |
| **Sprint Cadence** | 2-Week Sprints (26 Sprints total across Phases 0–4; **20 Sprints / ~10 Months** to Release 1 `RD-1` Production Pilot) |

---

## 1. Program Overview, Team Topology & Master Timeline

### 1.1 Delivery Philosophy & Hard Gates
1. **Security Before Features (`P0` Gate):** No `P1`–`P3` module may be deployed to any shared staging or production environment until `P0` controls (`AC-10`–`AC-15`, including PostgreSQL RLS, Application Registry, and Build-Time Deny-by-Default Route Scanner) pass CI automatically.
2. **Compatibility Before Sprints (`GAP-07` Gate):** Phase 0 Weeks 1–2 execute a mandatory Go/No-Go Compatibility Spike on `Java 25`, `Spring Boot 4.2.0`, `Angular 22`, `PostgreSQL 18`, `Flyway`, `Keycloak`, `Valkey`, `SeaweedFS`, and PDF/XLSX/DOCX export libraries before Sprint 1.1 starts.
3. **Zero Vendor/License Lock-In:** Every container and library in the default shipping bundle passes a strict **permissive open-source license gate** (Apache 2.0 / MIT / BSD-3-Clause / PostgreSQL / GPLv2+CE; zero MinIO, zero AGPLv3, zero proprietary runtime dependencies).

### 1.2 Recommended Core Team Composition (Parallel Execution Tracks)
- **Tech Lead / Solutions Architect (1):** Module boundaries (`Spring Modulith`), ADRs, OpenAPI/WebSocket contracts, security & performance reviews.
- **Backend Engineers (2–3):** Java 25, Spring Boot 4.2, PostgreSQL 18, Flyway, Keycloak resource server, `qms-realtime-gateway`, `BlobStoragePort`, `AudioEnginePort`.
- **Frontend Engineers (2):** Angular 22 monorepo (`console-web`, `display-web`, `kiosk-web`, `visitor-web`, shared WCAG 2.2 AA design system, 6-script ICU i18n, local Canvas raster printing).
- **DevOps / Security / Edge Engineer (1):** Docker/Compose, Offline Air-Gapped `DM-B` Bundle, Helm, 9-stage CI/CD pipeline, Keycloak realm-as-code, Local Device Agent (ESC/POS + 4x4/7-seg bridge), Offline Neural TTS sidecar.
- **QA & Automation Engineer (1):** Testcontainers concurrency/RLS suites, Playwright E2E, k6/Gatling 5x load tests, `axe` WCAG checks, Phase 2 Physical Device Lab (printers, TVs, Raspberry Pi, SoC).

### 1.3 Master Phase Dependency Flow

```mermaid
flowchart LR
    P0["Phase 0: Discovery & Spike (W1-W4)"]
    P1A["Phase 1A: P0 Security Gate (S1.1-S1.2)"]
    P1B["Phase 1B: P1 Queue, Global Tokens & Headless API (S1.3-S1.6)"]
    P2["Phase 2: P2 WebSocket, Multi-TDU, 6-Lang Neural TTS, Kiosk & Operator (S2.1-S2.6)"]
    P3["Phase 3: P3 Appointments, Webhooks, Signage, MIS, DM-B Bundle & RD-1 Pilot (S3.1-S3.6)"]
    P4["Phase 4: P4 Virtual Queue PWA, SMS/DLT, ML ETA, Feedback, DM-C Edge, SDKs (S4.1-S4.6)"]

    P0 -->|Go/No-Go Spike + Contracts| P1A
    P1A -->|AC-10..AC-15 Security Gate| P1B
    P1B -->|Core REST + Outbox Ready| P2
    P2 -->|Device Lab + AC-25 Certified| P3
    P3 -->|Pen-Test + 5x Load + RD-1 Go-Live| P4
```

---

## 2. Repository Structure & Hexagonal Module Architecture

### 2.1 Multi-Repository (or Governed Monorepo) Layout

```text
qms-platform/
├── qms-backend/                          # Gradle multi-module (Java 25 + Spring Boot 4.2.0)
│   ├── gradle/libs.versions.toml         # Pinned, verified dependency catalog (GAP-07)
│   ├── qms-core-api/                     # Spring Modulith deployable backend
│   │   ├── security-registry/            # App Registry, 4-eyes approval, scopes, route-auth metadata
│   │   ├── licensing/                    # Ed25519/RSA offline & SaaS entitlements, caps, watermark (DEC-02, GAP-05)
│   │   ├── tenant-config/                # Tenant, Site, Zone, Service, Counter, Policies, Rollover
│   │   ├── token-engine/                 # Atomic PG counters, Journey/Stage FSM, Global/Roaming, Mid-Day Guard
│   │   ├── routing-policy/               # Priority + Aging + Interleaving + Forward-Back fallback + SPI
│   │   ├── appointment/                  # Appointment projections, check-in, punctuality rules
│   │   ├── display-signage/              # Per-TDU layouts/sections/languages, Language Requests, Promo Video CMS
│   │   ├── audio-tts/                    # AudioEnginePort SPI, 2-clause -16 LUFS pre-warmer, Piper/Cloud adapters
│   │   ├── storage/                      # BlobStoragePort SPI (LocalFilesystem + Standard S3/SeaweedFS)
│   │   ├── device-fleet/                 # Device registry, RFC 8628 pairing, SoC pre-provisioning, telemetry
│   │   ├── notification/                 # NotificationPort SPI, R1 SmtpEmailAdapter, consent/DLT schema hooks
│   │   ├── webhook-integration/          # Transactional Outbox relay, HMAC-SHA256 dispatcher, SSRF guard, DLQ
│   │   ├── reporting-analytics/          # Hourly/daily rollups, 9+ MIS reports, PDF/XLSX/CSV/DOCX, Per-Site Export
│   │   └── audit-ledger/                 # Append-only token_event & audit_log, DPDP purge, Parquet archiver
│   ├── qms-realtime-gateway/             # Independently scalable WS profile (qms.v1 + qms.v1.compact <512B)
│   └── qms-arch-tests/                   # Spring Modulith, ArchUnit, Build-Time Deny-by-Default Route Scanner
│
├── qms-frontend/                         # Angular 22 Workspace (Standalone, Signals, Zoneless, Strict TS)
│   ├── apps/
│   │   ├── console-web/                  # Platform Admin, Tenant Admin, Site Manager, Operator, Doctor-Room, MIS
│   │   ├── display-web/                  # Master & Counter Display player (auto-grid, split-video, synced override)
│   │   ├── kiosk-web/                    # <=4-tap Touch Kiosk, Info Mode, WCAG mode, local 6-script Canvas print
│   │   └── visitor-web/                  # [Phase 4] Zero-install QR Virtual Queue & Live Tracking PWA (SSE fallback)
│   └── libs/
│       ├── qms-ui/                       # Shared WCAG 2.2 AA component design system
│       ├── qms-api-client/               # Auto-generated typed client from OpenAPI 3.1
│       └── qms-i18n/                     # 6-language ICU bundles (EN/TA/HI/ML/TE/KN) + self-hosted Noto Sans fonts
│
├── qms-device-agent/                     # Signed MSI (Windows 11 IoT) & DEB (Ubuntu LTS / Raspberry Pi)
│   ├── localhost-server/                 # 127.0.0.1 origin-locked, session-tokenized HTTP/WS bridge
│   ├── escpos-printer/                   # Direct GS v 0 1-bit raster print, auto-cut, failover, retry queue
│   ├── telemetry-poller/                 # Real-time PAPER_LOW/OUT/JAM/COVER_OPEN polling -> /telemetry
│   └── legacy-bridge-plugin/             # Optional 4x4 Call Pad & 7-Segment RS-485/USB/IP adapter
│
├── qms-tts-sidecar/                      # Optional Offline Neural TTS Docker container (DM-B)
│   ├── piper-runner/                     # English & Piper ONNX models
│   ├── indic-tts-runner/                 # AI4Bharat Indic-TTS / VITS models (TA, HI, ML, TE, KN)
│   └── normalizer/                       # ffmpeg/sox -16 LUFS loudness normalizer + silence trimmer + lazy unload
│
└── qms-infra/                            # Infrastructure-as-Code & Release Packaging
    ├── docker-compose/                   # Dev, DM-B Standard (Local Volume), DM-B HA (SeaweedFS + Standby)
    ├── offline-bundle/                   # Air-gapped tarballs, SHA-256 checksums, Internal CA cert script, 1-cmd install
    ├── helm/                             # Production Kubernetes chart (DM-A / DM-D) with HPA
    ├── keycloak/                         # Realm-as-code JSON, clients, scopes, MFA & AD/LDAP/SAML templates
    └── ci/                               # 9-Stage Declarative Jenkinsfile + portable GitHub Actions / GitLab CI
```

---

## 3. Flyway Database Migration Roadmap (PostgreSQL 18 — Expand-and-Contract)

Every table uses **`id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY`** (composite `(id, issued_at)` / `(id, created_at)` on monthly partitioned tables) with `BIGINT` foreign keys; externally exposed entities also carry **`public_id UUID NOT NULL DEFAULT uuidv7() UNIQUE`** (`DR-001`). Every tenant-owned table enforces `tenant_id BIGINT NOT NULL` + PostgreSQL Row-Level Security (`USING (tenant_id = current_setting('app.tenant_id')::bigint)`) + UTC timestamps + optimistic lock `version`.

| Migration | Phase | Schema Objects Created |
|---|---|---|
| `V001__rls_helpers_and_tenants.sql` | P1 (S1.1) | RLS session helper functions, `tenants`, `tenant_entitlements`, `license_watermarks`, `api_clients`, `client_approval_requests`. |
| `V002__audit_log_partitioned.sql` | P1 (S1.1) | Monthly range-partitioned `audit_logs` (immutable, append-only) + partition auto-creation helper. |
| `V003__hierarchy_catalog_counters.sql` | P1 (S1.3) | `sites`, `zones`, `departments`, `services` (hierarchical + Type 1/2 internal flags + JSONB form schema), `service_points` (`PC_BROWSER`/`TABLET_PWA`/`HEADLESS_HOST`/`CALL_PAD`), `service_point_services`, `visitor_categories`, `scheduling_policies` (versioned + Balanced Defaults seed). |
| `V004__numbering_and_journeys_partitioned.sql` | P1 (S1.3) | `numbering_counter` (`STRICT`/`BLOCK` + composite unique constraints), monthly partitioned `token_journeys` & `token_stages` (two-level FSM), `token_remarks`, `idempotency_records`. |
| `V005__token_events_and_outbox.sql` | P1 (S1.4) | Monthly partitioned `token_events` (append-only, includes `acted_by_external_user`), `outbox_events` (transactional relay), `operator_sessions`, `operator_breaks`. |
| `V006__global_token_policies.sql` | P1 (S1.5) | `global_token_policies`, `scheduled_policy_changes` (Mid-Day Guard & rollover scheduler), cross-area indexes. |
| `V007__displays_layouts_and_devices.sql` | P2 (S2.1) | `display_units` (layout presets, split ratios, unified synced `languages_json`, `protocol_profile`), `display_unit_sections` (grouped multi-counter M:N), `display_language_requests`, `devices` (RFC 8628 + SoC pre-provisioned), `device_telemetry`. |
| `V008__audio_tts_and_ticket_templates.sql` | P2 (S2.3) | `audio_language_configs` (`TWO_CHUNK_PREWARMED_NEURAL` / `FULL_SENTENCE_CACHED` / `STUDIO`), `audio_cache_index` (relative `BlobStoragePort` keys), `ticket_templates`, `kiosk_info_pages`. |
| `V009__appointments_and_webhooks.sql` | P3 (S3.1) | `appointments` (host projections), `webhook_subscriptions`, monthly partitioned `webhook_deliveries` + DLQ state. |
| `V010__signage_cms_and_chat.sql` | P3 (S3.2) | `media_assets` (relative keys), `signage_playlists`, `signage_schedules` (HQ-locked flag), `emergency_broadcasts`, `chat_messages`. |
| `V011__reporting_rollups_and_notifications.sql` | P3 (S3.3) | `rollup_hourly_service_stats`, `rollup_daily_operator_stats`, `saved_reports`, `notification_configs` (R1 SMTP), `notification_consents` & `notification_templates` (P4 schema hooks). |
| `V012__phase4_growth_tables.sql` | P4 (S4.1) | `virtual_queue_qr_secrets`, `feedback_responses`, `edge_node_number_leases` (`DM-C`), `notification_logs`. |

---

## 4. Phase 0: Discovery, Compatibility Spike & Foundations (Weeks 1–4 · Sprints 0.1–0.2)

**Goal:** Eliminate all technical/library unknowns (`GAP-07`), lock all companion engineering contracts, and stand up the automated CI/CD security skeleton before writing feature code.

### Sprint 0.1 (Weeks 1–2): Mandatory Tech Stack Compatibility Spike (`GAP-07` Go/No-Go)
- **Deliverables:**
  1. Bootstrap `qms-backend` (Gradle Wrapper + JDK 25 toolchain + Spring Boot 4.2.0 + `Spring Modulith` + `ArchUnit`) and verify compilation, `BIGINT IDENTITY` PK + `public_id uuidv7()` inserts, RLS enforcement, and `FOR UPDATE SKIP LOCKED` against **PostgreSQL 18** via Testcontainers.
  2. Validate **Flyway** clean-install + migration execution against PostgreSQL 18.
  3. Validate **Keycloak** JWT validation + **Valkey** Pub/Sub + **SeaweedFS** S3 SDK (`PutObject`/`GetObject`/presigned URLs) in Testcontainers.
  4. Validate **PDF, XLSX, CSV, and DOCX** export libraries on Java 25 / Spring Boot 4.2 (confirming zero Jakarta EE 11 incompatibilities).
  5. Bootstrap `qms-frontend` (**Angular 22** standalone/zoneless workspace) + bundle self-hosted **Noto Sans** 6-script fonts (`en`, `ta`, `hi`, `ml`, `te`, `kn`) + verify `axe` WCAG check.
  6. Prototype **Offline Neural TTS** (Piper + AI4Bharat Indic-TTS + `-16 LUFS` normalization) for 1 sample phrase across all 6 languages to confirm CPU latency and RAM footprint.
  7. Pin all verified versions in `gradle/libs.versions.toml` and write **`ADR-001` (Verified Tech Stack Matrix)**.

### Sprint 0.2 (Weeks 3–4): Architecture Contracts, Threat Model & CI Skeleton
- **Deliverables:**
  1. **STRIDE Threat Model** (covering tenant breakout, BOLA, WS ticket replay, webhook SSRF, offline license tampering, embedded SoC provisioning).
  2. **Contracts:** Draft OpenAPI 3.1 skeleton (`openapi.yaml`) + WebSocket protocol spec (`qms.v1` + `qms.v1.compact` <512B for custom SoCs `GAP-04`).
  3. **UX Wireframes:** Kiosk (<= 4 taps + accessible mode), Operator Console + Doctor-Room Mode, 16:9 / 9:16 TDU Layout Customizer + Live Preview, Manager Floor View.
  4. **Keycloak Realm-as-Code** (`qms-infra/keycloak/`) defining roles (`PLATFORM_ADMIN`, `TENANT_ADMIN`, `SITE_MANAGER`, `OPERATOR`, `ANALYST`, `AUDITOR`, `API_CLIENT`, `DEVICE`), scopes (including `queue:operate:proxy`, `token:*:global`), MFA policies, and AD/LDAP/SAML templates.
  5. **9-Stage CI/CD Pipeline Skeleton** (`DEV-002`): Gradle build, Testcontainers, **Build-Time Deny-by-Default Route Authorization Scanner (`AC-14`)**, SonarQube, OWASP dependency & license scan (blocking AGPLv3/proprietary), CycloneDX SBOM, Trivy container scan.

- **Phase 0 Exit Gate:** All 6 spike proofs green in CI; `ADR-001`, STRIDE Threat Model, OpenAPI 3.1, and `qms.v1`/`qms.v1.compact` specs signed off.

---

## 5. Phase 1: Security Foundation (`P0`) + Core Queue & Global Token Engine (`P1`) (Months 2–4 · Sprints 1.1–1.6)

### Sprint 1.1–1.2 (Weeks 5–8): `P0` Zero-Trust Security, Tenant Isolation & Licensing *(Mandatory Release Gate)*
- **Backend:**
  - Flyway `V001`–`V002`: Tenants, RLS policies (`SET LOCAL app.tenant_id` via servlet/transaction filter — never trusting client-supplied tenant headers), `audit_logs` (monthly partitioned).
  - **Application Registry (`FR-SEC-001`–`004`, `015`):** Client onboarding (`PENDING -> ACTIVE -> SUSPENDED -> REVOKED`), four-eyes approval for high-risk scopes (`config:admin`, `report:export`, `pii:read`, `token:issue:global`, `queue:operate:proxy`), credential rotation, 90-day inactivity auto-suspension, and <=10s revocation propagation via Valkey pub/sub.
  - **Per-Request Auth & Rate Limiting (`FR-SEC-005`–`009`, `018`):** JWT validation, 3-layer server-side authorization, strict schema validation (reject unknown fields), per-client rate limiting (`429` + `Retry-After`), MFA step-up enforcement (`FR-SEC-017`).
  - **Service-Provider Licensing (`DEC-02`, `GAP-05`):** Ed25519/RSA signed offline license verifier (`DM-B`) & SaaS plan reader (`DM-A`); hard-block exceeding `maxSites` / `maxActiveServicePoints` (`403`); 14–30 day soft expiry grace period + monotonic `last_seen_utc` watermark.
  - **Privacy & Storage Foundation:** AES-256-GCM field encryption for optional contact PII, DPDP retention purge scheduler (`DEC-13`), and `BlobStoragePort` SPI (`LocalFilesystemStorageAdapter` + `S3CompatibleStorageAdapter` tested against SeaweedFS `Apache 2.0`).
- **Verification Gate (`P0` Exit):** **`AC-10`, `AC-11`, `AC-12`, `AC-13`, `AC-14`, `AC-15`** pass 100% in automated CI (including cross-tenant adversarial ID-guessing tests and route-scanner failure test).

### Sprint 1.3–1.4 (Weeks 9–12): `P1` Hierarchy, Catalog & Two-Level Queue Orchestration Engine
- **Backend:**
  - Flyway `V003`–`V005`: Hierarchy (`Tenant -> Site -> Zone -> Dept`), Hierarchical Services, Internal Services (Type 1 & 2), JSON-Schema Custom Forms (`FR-CFG-010`), Counters & M:N service mapping, Visitor Categories, Versioned Scheduling Policies pre-seeded with Balanced Defaults (`DEC-07`).
  - **Atomic Numbering (`DEC-06`):** PostgreSQL `INSERT ... ON CONFLICT DO UPDATE ... RETURNING` in `STRICT` (default) and `BLOCK` modes with composite unique indexes + configurable site IANA business-day rollover.
  - **Two-Level State Machine:** Closed Java 25 Sealed-Type FSM for `token_journeys` (`OPEN`, `IN_PROGRESS`, `ACTIVE_IDLE`, `COMPLETED`, `PARTIALLY_COMPLETED`, `CANCELLED`, `EXPIRED`) and `token_stages` (`CREATED`, `WAITING`, `CALLED`, `SERVING`, `ON_HOLD`, `SKIPPED`, `TRANSFERRED`, `FORWARDED`, `COMPLETED`, `NO_SHOW`, `CANCELLED`, `EXPIRED`).
  - **Queue Operations & Scheduling:** `FOR UPDATE SKIP LOCKED` atomic `call-next`, single-click *Complete & Call Next*, out-of-turn call, recall, skip/reinstate, hold, transfer, **Forward-Back with origin-closed fallback (`DEC-08`)**, multi-service & multi-counter auto-advance, mandatory-reason counter breaks, immutable token remarks, and `Idempotency-Key` middleware.
  - **Transactional Outbox:** Every state mutation atomically writes `token_events` + `outbox_events` in the same PostgreSQL transaction.

### Sprint 1.5–1.6 (Weeks 13–16): `P1` On-Demand Global Tokens, Headless Host API & Concurrency Stress
- **Backend:**
  - Flyway `V006`: `global_token_policies` + `scheduled_policy_changes`.
  - **On-Demand Global Token Mode (`FR-GLB-001`–`015`, `DEC-05`, `GAP-08`):** Default `OFF`; configurable by `PLATFORM_ADMIN`, `TENANT_ADMIN`, `SITE_MANAGER` with MFA step-up; **Mid-Day Change Guard** (`409 ACTIVE_TOKENS_PRESENT` -> auto-schedule for `NEXT_ROLLOVER`; unconditional activation at rollover for 24x7 sites; break-glass override for `PLATFORM_ADMIN`/`TENANT_ADMIN` only).
  - **Cross-Area Roaming & Concurrency Guard:** All 4 enqueue channels (Kiosk/QR, Operator lookup, External API, Transfer/Forward-Back), `ACTIVE_IDLE` reuse, `allowParallelQueues` conflict deferral, `token:issue:global` / `token:read:global` / `token:route:global` scopes, and `config.numbering.changed` event.
  - **Headless Host-Driven API (`DEC-03`, `GAP-02`, `GAP-10`):** `queue:operate:proxy` scope + optional `actedBy` operator metadata + `HEADLESS_HOST` counter mode; `POST /tokens` returning fast structured `printPayload` JSON + optional `?includeRenderedTicket=html|png` (lightweight Skia/HTML).
- **Frontend (`console-web` Core Admin):** Login (PKCE), Tenant/Site/Service/Counter/Policy CRUD, Application Registry approval UI, Global Token Policy toggle UI (with preview & Mid-Day Guard notice).
- **Verification Gate (`P1` Exit):** **`AC-01`, `AC-02`, `AC-04`, `AC-06`, `AC-07`, `AC-08`, `AC-16`, `AC-17`, `AC-18`, `AC-19`** pass via Testcontainers (200-thread `call-next` race + 10,000-token global concurrency stress test).

---

## 6. Phase 2: Real-Time Displays, 6-Language Neural TTS, Touch Kiosk, Device Agent & Operator Console (`P2`) (Months 5–7 · Sprints 2.1–2.6)

### Sprint 2.1–2.2 (Weeks 17–20): Real-Time WebSocket Gateway & Multi-Section Master Displays
- **Backend (`qms-realtime-gateway` + Outbox Relay):**
  - Flyway `V007`: `display_units`, `display_unit_sections`, `display_language_requests`, `devices`, `device_telemetry`.
  - `POST /api/v1/ws/ticket` (30s single-use ticket — zero JWT in URLs), RFC 6455 `qms.v1` JSON protocol + **`qms.v1.compact` (<512B) Embedded SoC profile (`GAP-04`)**, Valkey Pub/Sub fan-out with PostgreSQL DB fallback (`NFR-AVL-003`), per-channel monotonic `seq`, `RESYNC(lastSeq)` & `STATE_SNAPSHOT`, <=10s socket termination on device revocation.
  - Device Fleet API: RFC 8628 Device Auth Grant pairing (browser displays/kiosks) + Admin pre-provisioned credentials (custom embedded SoCs).
- **Frontend (`display-web` + Layout Customizer in `console-web`):**
  - Multi-section counter grouping (`FR-DSP-002` — e.g., Doctors 1–6 + Cash 1–4, explicit or dynamic zone/service binding, auto-pagination with instant pin/flash on new call).
  - Per-TDU Layout Customizer (`FR-CFG-006`): `FULL_TOKEN_GRID`, `SPLIT_LEFT_TOKENS_RIGHT_VIDEO` (70/30, 65/35, 60/40, 50/50), `SPLIT_TOP_NOW_CALLING_BOTTOM_GRID`, `PORTRAIT_VERTICAL`, branding, WCAG high-contrast themes, burn-in pixel shift, and **live 16:9 / 9:16 TV preview**.
  - Self-healing reconnect (jittered backoff, discreet stale badge, auto-resync without reload `AC-05`).

### Sprint 2.3–2.4 (Weeks 21–24): 6-Language Pack, Mandatory Voice-Display Sync & Neural TTS
- **Backend (`audio-tts` + `qms-tts-sidecar`):**
  - Flyway `V008`: `audio_language_configs`, `audio_cache_index`, `ticket_templates`, `kiosk_info_pages`.
  - **6-Language Launch Pack (`DEC-04`):** Complete ICU bundles + Indian number-to-words engine for **English (`en`), Tamil (`ta`), Hindi (`hi`), Malayalam (`ml`), Telugu (`te`), Kannada (`kn`)** + **Zero-Error English Fallback** (never throws on missing key/clip).
  - **Per-TDU Sync & Governance (`FR-DSP-005`, `FR-OPR-011`, `FR-MGR-010`, `GAP-01`):** Unified TDU language config (display text == voice language), `PATCH /displays/{id}/languages` (Admin/Manager direct), Operator Synced Single-Call Highlight (`overrideLanguage` renders the active *"Now Calling"* card + voice together), and Operator Display Language Change Request -> real-time `DISPLAY_LANGUAGE_REQUEST` alert -> 1-click Manager approval.
  - **Hybrid Neural TTS Engine (`DEC-10`, `GAP-03`):**
    - `qms-tts-sidecar` Docker image (Piper ONNX + AI4Bharat Indic-TTS for all 6 languages + `-16 LUFS` normalizer + lazy model load/unload).
    - Configurable per-language mode (`TWO_CHUNK_PREWARMED_NEURAL` default -> <20 ms live playback, `FULL_SENTENCE_ON_THE_FLY_CACHED`, `CUSTOM_STUDIO_UPLOAD`), 1-click Admin *"Pre-Warm Language Voices"* background job, *"Generate & Preview Voice"* button, optional Cloud TTS adapters (Google/Azure/Bhashini), and automatic pre-recorded English fallback.
- **Frontend (`display-web` Audio Queue):** Strict FIFO audio playback queue (chime -> synchronized language sequence, zero overlapping voices, local browser cache, speech rate & quiet-hours volume).

### Sprint 2.5–2.6 (Weeks 25–28): Touch Kiosk, Zero-Delay Device Agent, Operator Console & Device Lab
- **Frontend (`kiosk-web` & `console-web` Operator):**
  - `kiosk-web`: <= 4 taps from welcome to print, >=64px touch targets, WCAG 2.2 AA + wheelchair/accessible-height toggle, 6-language UI with self-hosted Noto Sans fonts, custom JSON-schema forms, **Built-In Information Kiosk (`FR-TKN-009`)**, Rush-Hour Group Calling (`FR-TKN-013`), idle attract screen, and **local 6-script Canvas/HarfBuzz 1-bit raster ticket generator (`GAP-06`, 15–30 ms)**.
  - `console-web` Operator Console: Single-click *Complete & Call Next*, keyboard shortcuts, full lifecycle actions, Remarks Chain, Mandatory Break Reason modal, Lost-Ticket Reprint, Single-Call Language Override, Display Language Request button, and **Doctor-Room Mode (`FR-OPR-008`)** tablet PWA.
- **Edge (`qms-device-agent` Signed MSI/DEB):**
  - `127.0.0.1` origin-locked + session-tokenized bridge, direct ESC/POS `GS v 0` + auto-cut (bypassing OS print spooler -> ~1s total print), multi-printer failover, local retry queue, real-time `PAPER_LOW`/`PAPER_OUT`/`PAPER_JAM`/`COVER_OPEN` telemetry (`AC-20`), and optional **4x4 Call Pad & 7-Segment Bridge plugin (`DEC-09`)**.
- **Phase 2 Physical Device Lab Certification:** Verify all 6 Indian scripts on real 58mm/80mm thermal printers (Epson/TVS/Rugtek), Smart TV / Raspberry Pi `display-web`, `qms.v1.compact` embedded SoC simulator/board, and 4x4 call pad.
- **Verification Gate (`P2` Exit):** **`AC-03`, `AC-05`, `AC-20`, `AC-23`, `AC-25`** pass end-to-end.

---

## 7. Phase 3: Appointments, Webhooks, Manager/HQ, Digital Signage CMS, MIS Reports, Closed-LAN `DM-B` Bundle & `RD-1` Pilot (`P3`) (Months 8–10 · Sprints 3.1–3.6)

### Sprint 3.1–3.2 (Weeks 29–32): Appointments, Signed Webhooks, Manager Floor View & SLA Escalation
- **Backend:**
  - Flyway `V009`–`V010`: `appointments`, `webhook_subscriptions`, partitioned `webhook_deliveries` + DLQ, `emergency_broadcasts`, `chat_messages`.
  - **Appointments (`FR-APT-001`–`005`):** Host push/update/cancel projections, idempotent check-in (QR/UHID/mobile/API) into prioritized token or existing Global Token, configurable punctuality grace windows & walk-in interleaving (`DEC-07`).
  - **Signed Outbound Webhooks (`INT-WH-001`–`004`):** Per-subscription HMAC-SHA256 + 5-min anti-replay timestamp, 24h exponential backoff retries, DLQ + manual/bulk replay, SSRF private-IP block with explicit `DM-B` in-LAN HMIS allow-listing (`AC-09`).
  - **SLA Monitor, Escalation & R1 SMTP Alerts (`DEC-14`):** Real-time wait/service breach detector -> Manager WebSocket pop-up + audible beeper + Level 1/2 escalation + internal **`SmtpEmailAdapter`** (for SLA breaches and printer paper-out alerts).
  - **Emergency Broadcast (`FR-DSP-009`):** < 2s full-screen override across selected/all TDUs (pausing promo videos automatically) + Operator-Manager WebSocket Chat (`FR-OPR-010`).
- **Frontend (`console-web` Manager & Host Integration):**
  - Real-time Floor View (`FR-MGR-001`), 1-click Idle Counter Invoke, Priority Boost, 1-click Display Language Change Approval (`FR-MGR-010`), SLA Breach Pop-Up + Beeper, Surge Advice, Emergency Broadcast panel, and Webhook Delivery/Replay console.
  - Mock **HMIS** + Mock **Banking/Retail** host test harnesses verifying both Headless Host-Driven Calling (`DEC-03`) and Appointment Check-In (`AC-09`).

### Sprint 3.3–3.4 (Weeks 33–36): Promotional Video CMS, Central HQ, MIS Reports & Two-Tier Backup/DR
- **Backend & Frontend:**
  - Flyway `V011`: Pre-aggregated hourly/daily rollup tables (`rollup_hourly_service_stats`, `rollup_daily_operator_stats`), `saved_reports`, `notification_configs` + P4 consent/DLT schema hooks.
  - **Digital Signage & Promotional Video CMS (`FR-DSP-007`):** Upload MP4 (H.264)/WebM/PNG/JPEG into `BlobStoragePort` (MIME/size validation), playlist builder, date/day/time-window scheduler, HQ-locked mandatory compliance ads, muted-by-default / auto-ducked video audio during voice calls, full-screen idle mode with instant snap-back on call, and background local caching on `display-web` & `kiosk-web`.
  - **Central Monitoring HQ (`FR-MGR-009`):** Multi-site remote configuration, central signage campaigns, JSON site export/clone (`FR-CFG-009`), non-interactive live wallboard across all sites, and comparative cross-site KPIs.
  - **Full MIS Reporting Engine (`FR-RPT-001`–`009`):** All 9+ operational reports (Footfall/Mix, Service-Wise Breakup, Monthly Trend, Operator Productivity with `actedBy` headless attribution, Mandatory Breaks, Skipped/No-Show, Token Remarks Audit, Out-of-Turn/Forward-Back Audit, Unified Cross-Area Global Token Journey, Workforce Staffing Heatmap) running strictly against pre-aggregated rollups/read replica, with **red SLA breach highlighting** and **PDF, XLSX, CSV, and DOCX** exports (`AC-21`).
  - **Two-Tier Backup/DR & Cold Archive (`GAP-09`):** Cluster DR scripts (`pg_basebackup` + WAL PITR, RPO <= 5m, RTO <= 30m) + Per-Site Logical Export/Restore (tenant/site-scoped JSON config + Parquet data with idempotent restore, safe for `DM-A` & `DM-B`) + Cold Parquet Archive query/re-hydration CLI/UI.

### Sprint 3.5–3.6 (Weeks 37–40): Closed-LAN `DM-B` Offline Bundle, Hardening, Pen-Test & `RD-1` Pilot
- **DevOps & Security (`qms-infra`):**
  - **Signed Offline Air-Gapped `DM-B` Bundle (`DEV-003`, `AC-26`):** All OCI image tarballs (`qms-core-api`, `qms-realtime-gateway`, `qms-web` with 100% self-hosted Noto Sans fonts/assets, `qms-tts-sidecar`, PostgreSQL 18, Keycloak with realm import, Valkey, SeaweedFS `Apache 2.0`, Nginx, Prometheus/Grafana/Loki) + SHA-256 checksums + 1-command install/upgrade script + **automated Internal Root CA TLS 1.3 generator script** + explicit opt-in `INTERNAL_HTTP_APPROVED` startup validator (`DEC-12`).
  - **Storage Portability Verification (`AC-26`):** Automated test syncing buckets from SeaweedFS to a second S3 endpoint and switching `QMS_STORAGE_S3_ENDPOINT` with zero code/DB changes.
  - **Kubernetes Helm Chart (`DEV-004`):** Production `DM-A` / `DM-D` chart with HPA, TLS ingress, and Prometheus ServiceMonitors.
- **Hardening, Load, Chaos & Penetration Testing:**
  - **5x `RD-1` Load Test (k6/Gatling):** 5 kiosks, 14 reg counters, 82 consultant rooms at **5x peak hour** + **72-hour soak test** + **10,000-socket WebSocket reconnect storm** (`NFR-CAP-002`, `AC-24`).
  - **Chaos Drills:** Kill Valkey (verify DB fan-out fallback), fail over PostgreSQL primary, cut Master Display LAN for 5 min (`AC-05`), kill `qms-realtime-gateway` (verify 5s REST polling fallback), execute live backup/PITR restore drill.
  - **Independent Penetration Test (OWASP ASVS Level 2):** Close 100% of Critical and High findings before pilot sign-off.
  - **Deliverables (`SVC-003`):** Installation Guide, Admin & Operator Manuals (English & Hindi), OpenAPI Integration Guide, Embedded SoC `qms.v1.compact` Guide, Operations Runbooks, and training videos.
- **Release 1 Go-Live Gate (`RD-1` Pilot):** All 26 Acceptance Criteria **`AC-01`–`AC-26`** verified and signed off; **KCGMC (`RD-1`) Production Pilot** live!

---

## 8. Phase 4: Growth & Ecosystem (`P4`) (Months 11–13 · Sprints 4.1–4.6)

*Activated post-Release 1 Go-Live without touching the stable `P0`–`P3` core:*

| Sprint | Deliverables |
|---|---|
| **Sprint 4.1–4.2** | Flyway `V012`; **Virtual Queue & Visitor Tracking PWA (`visitor-web`, `FR-VQ-001`–`004`):** Zero-install QR join & live tracking via signed visitor tokens, SSE fallback (`INT-WS-006`), rotating QR anti-abuse + rate limits + CAPTCHA, one-time delay/leave queue, touch-free kiosk QR handoff (`FR-TKN-014`). |
| **Sprint 4.3–4.4** | **Visitor Multi-Channel Notifications (`FR-NTF-001`–`003`):** SMS (with India TRAI DLT template mapping), WhatsApp Business, Web Push adapters behind `NotificationPort` SPI with consent & opt-out enforcement; **Post-Service Feedback (`FR-FDB-001`–`002`):** CSAT/NPS via kiosk/QR/SMS with min-sample privacy; **Dynamic ETA (`FR-ETA-001`)** & **Visual Journey Designer (`FR-SVC-005`)**. |
| **Sprint 4.5–4.6** | **Hybrid Edge Node (`DM-C`, `FR-GLB-014`):** On-premise Edge Node with leased global number ranges surviving WAN outages and syncing back to Cloud HQ; **ML Arrival/Staffing Forecasting (`FR-ETA-002`)**; **Generated SDKs (Java, TypeScript, Python) & Sandbox Developer Portal (`INT-API-007`)**; **BI Parquet Export (`FR-RPT-010`)**; optional RTL layout (`FR-I18N-004`). |

---

## 9. Master Acceptance Gate Mapping (`AC-01`–`AC-26`), DoD & 10-Year Maintenance

### 9.1 Acceptance Criteria Verification Schedule

| Phase Gate | Mandatory Acceptance Criteria Passed | Primary Verification Method |
|---|---|---|
| **Phase 0 Exit** | `AC-14` (Route Scanner), `GAP-07` Spike | Gradle CI + Testcontainers Skeleton + `ADR-001` |
| **Phase 1A (`P0` Gate)** | `AC-10`, `AC-11`, `AC-12`, `AC-13`, `AC-14`, `AC-15` | Adversarial Cross-Tenant & AuthZ CI Suite + Keycloak Testcontainers |
| **Phase 1B (`P1` Exit)** | `AC-01`, `AC-02`, `AC-04`, `AC-06`, `AC-07`, `AC-08`, `AC-16`, `AC-17`, `AC-18`, `AC-19` | 200-Thread Call-Next Race + 10,000 Global Token Stress + Unit/Integration Tests |
| **Phase 2 (`P2` Exit)** | `AC-03`, `AC-05`, `AC-20`, `AC-23`, `AC-25` | Playwright E2E + `axe` WCAG 2.2 AA + Physical 6-Script Printer/TV/SoC Device Lab |
| **Phase 3 (`R1` Go-Live)** | `AC-09`, `AC-21`, `AC-22`, `AC-24`, `AC-26` *(+ full regression `AC-01`–`AC-26`)* | Mock HMIS/Bank Integration + Air-Gapped Closed-LAN `DM-B` Test + 5x Load/72h Soak + Pen-Test |

### 9.2 Sprint Definition of Done (DoD)
A sprint backlog item is **Done** only when:
1. Code passes Gradle/Angular build, >= 80% domain unit test coverage, `Spring Modulith` + `ArchUnit` boundary checks, and the **Build-Time Deny-by-Default Route Scanner (`AC-14`)**.
2. Database changes are strictly in immutable Flyway **Expand-and-Contract** migrations passing both clean-install and upgrade-from-previous-release tests (`AC-22`), with PostgreSQL RLS verified.
3. OpenAPI 3.1 contract diff passes with zero unintended breaking changes; Angular API client regenerated cleanly.
4. Security & supply-chain gates pass: SonarQube, zero secret leaks, zero Critical CVEs (Trivy/SCA), CycloneDX SBOM updated, **zero AGPLv3/proprietary runtime dependencies** in default bundle.
5. UI changes pass `axe` WCAG 2.2 AA automated checks and verify all 6 launch languages (`en`, `ta`, `hi`, `ml`, `te`, `kn`) with zero-error English fallback.

### 9.3 10-Year Post-Launch Operations & Longevity Cadence (2026–2036)
- **Monthly:** Automated encrypted backup restore drill + partition health/archival check + Trivy CVE patch rebuild.
- **Quarterly:** Application Registry client access recertification (`FR-SEC-015`) + 90-day inactive client review + dependency minor updates.
- **Semi-Annually:** Full DR failover exercise (`NFR-AVL-002`) + LTS dependency upgrade cycle (Java 25 -> 29 -> 33; PostgreSQL 18 -> 20 -> 22; Spring Boot & Angular major lines) + Cold Archive retrieval spot-check.
- **Annually:** Independent OWASP ASVS Level 2 penetration test + license & SBOM compliance audit.
