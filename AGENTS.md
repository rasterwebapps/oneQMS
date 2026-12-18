# AGENTS.md — `oneQMS` Engineering & AI Coding Agent Guide

> **Authoritative operating instructions for all AI coding agents and contributors working on `oneQMS`.**
> Target operational lifespan: **10 years (2026–2036)**. Security, correctness, and maintainability always outrank speed.

---

## 1. Project Identity & Authoritative Specifications

- **Product:** `oneQMS` — Centralized, Multi-Tenant, Domain-Agnostic Queue & Token Management Platform (Hospitals/OPDs, Banks, Retail, Hotels, Labs, Colleges, Government).
- **Single Codebase, All Topologies (`DEC-01`):** Identical OCI container images serve **Cloud Multi-Tenant SaaS (`DM-A`)**, **Dedicated Cloud (`DM-D`)**, and **Zero-Internet Closed-LAN On-Premise (`DM-B`)** purely via configuration.
- **Release 1 Scope (`DEC-16`):** Phases 0–3 (`P0` Security -> `P1` Core Queue/Global Tokens -> `P2` Real-Time/Displays/TTS/Kiosk/Operator -> `P3` Appointments/Webhooks/Manager/HQ/Signage/MIS/Closed-LAN `DM-B` Pilot). Phase 4 (`P4`: Virtual Queue PWA, Visitor SMS/WhatsApp/DLT, ML ETA, Feedback, Hybrid Edge `DM-C`, SDKs) is post-R1 growth.
- **Authoritative Baseline Docs** *(currently in `/Users/sankarm/SANKARM/QMS/`; mirror into `docs/` during Phase 0)*:
  - SRS v3.2 (All 16 Decisions Locked): `Centralized_QMS_Unified_SRS_v3.0.md`
  - Gap & Impact Analysis (All 10 Gaps Locked): `QMS_SRS_v3.2_Gap_and_Impact_Analysis.md`
  - Phase-by-Phase Plan (Phases 0–4): `QMS_Phase_by_Phase_Development_Plan.md`
  - Architecture Decision Records (Phase 0+): `docs/adr/ADR-*.md`

---

## 2. Mandated Tech Stack & 10-Year License Hygiene

| Layer | Mandated Choice | License / Guardrail |
|---|---|---|
| **Backend** | Java 25 (LTS), Spring Boot 4.2.0 (`Spring Modulith`), Gradle | Apache 2.0 / GPLv2+CE. Verify exact patch matrix in `ADR-001` (`GAP-07`). |
| **Frontend** | Angular 22 (standalone, Signals, zoneless, strict TypeScript) | MIT. **100% self-hosted assets & Noto Sans fonts — ZERO external CDNs.** |
| **Database** | PostgreSQL 18 (`id BIGINT IDENTITY` PK + `public_id uuidv7()`, RLS, monthly partitioning) + Flyway | PostgreSQL License / Apache 2.0. Expand-and-Contract migrations only. |
| **IAM** | Keycloak (OIDC/OAuth 2.0, PKCE, `private_key_jwt`/mTLS, RFC 8628, MFA) | Apache 2.0. Realm-as-code; optional AD/LDAP/SAML federation (`DEC-11`). |
| **Cache / Pub-Sub** | **Valkey** (Linux Foundation, Redis-protocol compatible) | **BSD-3-Clause.** Ephemeral only — never source of truth; graceful DB fallback. |
| **Object Storage** | **`BlobStoragePort` SPI:** Local Volume (`DM-B` default) / **SeaweedFS** (`DM-B` HA) / Cloud S3 | **Apache 2.0.** Standard S3 API only; relative object keys only (`DR-008`). |
| **Neural TTS** | **`AudioEnginePort` SPI:** Offline Piper + AI4Bharat Indic-TTS sidecar / Cloud TTS | MIT / Apache 2.0. 2-clause `-16 LUFS` pre-warmed cache (`GAP-03`). |
| **Packaging** | Multi-stage, non-root OCI Docker images, Compose + Air-Gapped Bundle, Helm | Zero Critical CVEs (Trivy), CycloneDX SBOM, immutable digest promotion. |

### Hard Prohibitions (CI Fails on Violation)
- **NEVER** add **MinIO** (archived CE / commercial AIStor), proprietary/SSPL **Redis**, **AGPLv3**, or proprietary runtime dependencies to the default shipping bundle.
- **NEVER** add external CDN links (Google Fonts, unpkg, jsDelivr) — breaks zero-internet closed-LAN `DM-B` (`AC-26`).
- **NEVER** hardcode vertical-specific terms (hospital/bank/retail) in core domain code — use tenant terminology overrides and JSONB schemas.

---

## 3. Target Repository Layout & Module Boundaries

```text
qms-backend/          # Gradle multi-module (Spring Modulith + ArchUnit)
  qms-core-api/       # security-registry, licensing, tenant-config, token-engine, routing-policy,
                      # appointment, display-signage, audio-tts, storage, device-fleet,
                      # notification, webhook-integration, reporting-analytics, audit-ledger,
                      # visitor-portal (P4 Virtual Queue, CSAT Feedback, Hybrid Edge DM-C sync)
  qms-realtime-gateway/  # Scalable WS profile: qms.v1 + qms.v1.compact (<512B for custom SoCs)
  qms-arch-tests/     # Spring Modulith, ArchUnit, Build-Time Deny-by-Default Route Scanner
qms-frontend/         # Angular 22 workspace: console-web, display-web, kiosk-web, visitor-web [P4],
                      # libs/qms-ui (WCAG 2.2 AA), libs/qms-api-client, libs/qms-i18n (6 scripts)
qms-device-agent/     # Signed MSI/DEB: 127.0.0.1 bridge, direct ESC/POS GS v 0, optional 4x4/7-seg
qms-tts-sidecar/      # Optional DM-B offline Piper + AI4Bharat Indic-TTS + -16 LUFS normalizer
qms-infra/            # Docker Compose, Offline Air-Gapped DM-B bundle + Internal CA, Helm, Keycloak, CI
```

- **Hexagonal Boundaries:** Domain modules (`token-engine`, `routing-policy`, `tenant-config`) MUST NOT import transport, storage, TTS, notification, or hardware adapter implementations — depend strictly on SPI ports (`BlobStoragePort`, `AudioEnginePort`, `NotificationPort`, `RoutingStrategyPort`).

---

## 4. Non-Negotiable Security & Multi-Tenancy Invariants (`P0`)

1. **Deny-by-Default (`AC-14`):** Every REST endpoint MUST have an explicit authorization rule. The build-time route scanner MUST fail CI if any route lacks one. Unauthenticated endpoints are restricted strictly to `/health/live`, signed/rate-limited public visitor endpoints (`P4`), and non-prod OpenAPI docs.
2. **Strict Tenant Isolation (`AC-10`):** Extract `tenant_id` **exclusively** from the verified JWT / Application Registry context — NEVER trust client headers or path IDs. Set `SET LOCAL app.tenant_id` per transaction and enforce PostgreSQL RLS on every tenant-owned table. Prefix all Valkey keys, WS channels, and `BlobStoragePort` paths with `tenant:{tenantId}`.
3. **Zero Secrets in URLs (`INT-WS-002`):** WebSocket clients MUST exchange their Bearer/Device JWT for a single-use 30-second ticket via `POST /api/v1/ws/ticket` before connecting to `wss://{host}/ws/v1`.
4. **Application Registry & Headless Proxy (`FR-SEC-001`–`004`, `GAP-02`):** Every host app registers as `PENDING`, requires approval (four-eyes for `config:admin`, `report:export`, `pii:read`, `token:issue:global`, `queue:operate:proxy`), and revokes within **10 seconds** (closing active WS connections). Headless Host calling (`DEC-03`) uses `queue:operate:proxy` + optional `actedBy` metadata.
5. **Transport & Privacy (`DEC-12`, `DEC-13`):** Production mandates HTTPS/WSS (TLS 1.3) with HSTS and zero silent downgrade (opt-in `INTERNAL_HTTP_APPROVED` only for approved closed LANs). Zero PII on public displays or logs; optional contact PII encrypted with AES-256-GCM; signed HMAC-SHA256 webhooks with 5-min anti-replay & SSRF IP blocking (explicit LAN allow-list for `DM-B`).

---

## 5. Non-Negotiable Domain, Concurrency & Product Invariants (`P1`–`P3`)

- **PostgreSQL 18 Is Sole Source of Truth:**
  - **Hybrid Key Standard (`DR-001`):** Every table uses `id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY` (composite `(id, issued_at)` / `(id, created_at)` on partitioned tables) with `BIGINT` foreign keys — NEVER 32-bit `SERIAL`. Externally exposed entities (`tenants`, `sites`, `zones`, `services`, `service_points`, `token_journeys`, `token_stages`, `appointments`, `display_units`, `devices`, `api_clients`, `webhook_subscriptions`, `media_assets`, `signage_playlists`) also include `public_id UUID NOT NULL DEFAULT uuidv7() UNIQUE` for REST/WS/QR/Edge sync; internal/join/log tables use `id` only.
  - Atomic numbering via `INSERT ... ON CONFLICT DO UPDATE ... RETURNING` (`STRICT` default, `DEC-06`) + composite unique indexes — NEVER `max()+1`, NEVER Valkey/Redis counters.
  - Atomic `call-next` via `SELECT ... FOR UPDATE SKIP LOCKED` (`AC-04`).
  - Commit business state + append-only `token_events` + `outbox_events` in **one ACID transaction**. REST is authoritative; WebSockets (`qms.v1` + `qms.v1.compact` <512B `GAP-04`) are self-healing projections (`RESYNC` / `STATE_SNAPSHOT`).
  - Persist all timestamps in UTC (DB clock); compute `business_date` using site IANA timezone and configurable rollover.
- **Two-Level State Machine:** Track `token_journeys` (`OPEN`, `IN_PROGRESS`, `ACTIVE_IDLE`, `COMPLETED`, `PARTIALLY_COMPLETED`, `CANCELLED`, `EXPIRED`) separately from `token_stages` (`CREATED`, `WAITING`, `CALLED`, `SERVING`, `ON_HOLD`, `SKIPPED`, `TRANSFERRED`, `FORWARDED`, `COMPLETED`, `NO_SHOW`, `CANCELLED`, `EXPIRED`).
- **Global Token Mode (`DEC-05`, `GAP-08`):** `OFF` by default; `SITE` default boundary (`TENANT` optional); configurable by `PLATFORM_ADMIN`, `TENANT_ADMIN`, `SITE_MANAGER` (MFA step-up + audit). **Mid-Day Guard:** Block immediate toggle (`409 ACTIVE_TOKENS_PRESENT`) when active tokens > 0 and auto-schedule for `NEXT_ROLLOVER` (activates unconditionally at rollover on 24x7 sites; break-glass override for `PLATFORM_ADMIN`/`TENANT_ADMIN` only). Enforce `allowParallelQueues` concurrency deferral.
- **6-Language Pack & Sync Rule (`DEC-04`, `GAP-01`):** Launch languages: **EN, TA, HI, ML, TE, KN** + unrestricted ICU extensibility. **Display text language and spoken voice language on every TDU MUST stay synchronized** (including Operator single-call override highlight card). **English (`en`)** is always the guaranteed zero-error fallback — never throw on missing translations/clips.
- **Per-TDU Governance & Signage (`FR-CFG-006`, `FR-DSP-002`, `FR-DSP-007`):** Only `TENANT_ADMIN`/`SITE_MANAGER` edit TDU layouts, counter sections, languages, and promo videos (`OPERATOR` submits 1-click approval requests for display language changes). Promo videos are muted/auto-ducked during voice calls and never obscure live tokens.
- **Zero-Delay Thermal Print (`GAP-06`):** Central QMS returns ~500B `printPayload` JSON (optional `?includeRenderedTicket=html|png` for hosts `GAP-10`); Kiosk browser renders 1-bit monochrome bitmap locally (Noto Sans) -> `127.0.0.1` -> Device Agent direct ESC/POS `GS v 0`.
- **Signed Licensing (`DEC-02`, `GAP-05`):** Hard-block provisioning above `maxSites`/`maxActiveServicePoints` (`403`); on expiry enter soft grace banner (live queues NEVER halt); persist monotonic `last_seen_utc` watermark.

---

## 6. Build, Test & Quality Gate Commands *(Activate in Phase 0)*

```bash
# Backend (from qms-backend/)
./gradlew check                      # Compile, unit tests (>=80% domain), Spring Modulith, ArchUnit, Route Scanner
./gradlew integrationTest            # Testcontainers: PostgreSQL 18 (RLS + Flyway), Keycloak, Valkey, SeaweedFS
./gradlew openApiDiff                # Fail on breaking OpenAPI 3.1 contract changes
./gradlew dependencyCheckAnalyze     # SCA vulnerability + permissive license gate + CycloneDX SBOM

# Frontend (from qms-frontend/)
npm run test:ci                      # 6-language i18n, zero-CDN (AC-26), zero-PII, thermal bitmap & sync invariants
npm run lint && npm run typecheck    # ESLint + strict TypeScript across all apps
npm run build                        # Production builds (console, display, kiosk, visitor)
npm run test:a11y && npm run e2e     # Automated axe WCAG 2.2 AA + Playwright E2E

# Local Print Bridge & Offline TTS Sidecar
npm test --prefix qms-device-agent   # ESC/POS GS v 0 encoder, DLE EOT telemetry, RS-485 legacy bridge, 127.0.0.1 API
python3 -m unittest discover -s qms-tts-sidecar/tests -t qms-tts-sidecar -v  # Piper/Indic-TTS + -16 LUFS cache

# Infra / Docker Server Verification Kit (from qms-infra/)
bash qms-infra/scripts/verify-server-stack.sh  # Full stack + PostgreSQL 18 Flyway V001..V013 + RLS isolation proof
docker compose -f qms-infra/docker-compose/compose.dev.yml up -d
```

---

## 7. Coding Conventions, Migrations & Git Workflow

- **Git:** Trunk-based short-lived feature branches, PR reviews, **Conventional Commits** (`feat:`, `fix:`, `sec:`, `docs:`, `refactor:`, `test:`, `chore:`), Semantic Versioning.
- **API Style:** `/api/v1`, RFC 9457 `application/problem+json` errors with stable `errorCode` + `traceId`, `Idempotency-Key` on mutating POSTs, `ETag`/`If-Match` on config updates, cursor pagination, reject unknown fields on mutating payloads.
- **Flyway Migrations:** Strictly immutable `V{nnn}__{description}.sql` using **Expand-and-Contract** (never edit applied migrations; every migration must pass clean-install AND upgrade-from-previous-release tests).
- **Reporting Isolation:** All MIS queries run against pre-aggregated rollup tables or read replicas — NEVER scan live `token_events` on OLTP paths.

---

## 8. AI Coding Agent Operating Rules

1. **Read Before Editing:** Inspect `AGENTS.md`, relevant `docs/adr/` entries, and existing module boundaries before modifying code. Stay strictly within the active Phase/Sprint scope.
2. **Never Weaken Safety Gates:** NEVER skip, disable, or loosen RLS policies, route-auth scanner rules, ArchUnit tests, concurrency tests, or license/CVE scans to force a green build.
3. **Zero Secret Leaks:** Never commit credentials, `.env` files, private Ed25519/RSA signing keys, or customer PII.
4. **Verify Before Reporting Done:** Run the relevant Gradle/Angular/Testcontainers checks after changes and report exact command results.
5. **Keep `AGENTS.md` Living:** Whenever repository paths, commands, or architectural invariants change in a PR, update `AGENTS.md` in the same commit.
