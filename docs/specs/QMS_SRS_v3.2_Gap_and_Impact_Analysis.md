# Gap & Impact Analysis Report
## Centralized QMS Platform — Locked SRS v3.2 Baseline

| Attribute | Details |
|---|---|
| **Baseline Reviewed** | `Centralized_QMS_Unified_SRS_v3.0.md` (**Version 3.2 — All 16 Decisions Locked**) |
| **Date** | 2026-12-16 |
| **Purpose** | Identify hidden cross-decision gaps, technical/security/hardware edge cases, and component-level impacts across `DEC-01`–`DEC-16` **before** creating the Phase-by-Phase Development Plan. |
| **Status** | **ALL 10 GAPS LOCKED & APPROVED** — Ready for Phase-by-Phase Development Plan |

---

## 1. Executive Assessment

Locking `DEC-01` through `DEC-16` produced a **coherent, enterprise-grade, 10-year-ready baseline** with strong architectural fundamentals:
- **Zero license traps:** MinIO removed (`BlobStoragePort`: Local Volume + Apache 2.0 SeaweedFS / standard S3 portability); Redis replaced by Valkey (`BSD-3-Clause`); 100% permissive core stack.
- **Zero-Trust Security-First (`P0`):** Application Registry + four-eyes approval, one-time WebSocket tickets, PostgreSQL RLS, build-time deny-by-default route scanner, OWASP ASVS Level 2.
- **Universal Deployment & Hardware:** Single multi-tenant codebase for Cloud (`DM-A`/`DM-D`) and zero-internet Closed-LAN (`DM-B`), supporting Host-Driven (Headless) REST mode, QMS-native apps, Raspberry Pi/browser displays, and custom embedded SoC LED displays.

However, a deep cross-requirement audit of how the **16 locked decisions interact with each other** uncovered **10 concrete Gaps & Edge Cases** (4 High, 5 Medium, 1 Low-Medium) that MUST be resolved in our Phase-by-Phase Development Plan to avoid mid-sprint rework, latency breaches, or field deployment failures.

---

## 2. Deep Gap Analysis (10 Identified Gaps & Recommended Resolutions)

### High-Priority Gaps (Must Address in Phase 0 / Architecture Design)

#### `GAP-01` — Operator Single-Call Voice Override vs. Mandatory Voice-Display Language Sync (`FR-OPR-011` vs. `DEC-04` / `FR-DSP-005`)
- **The Conflict:** `DEC-04` mandates that on every Token Display Unit (TDU), **displayed token text language and spoken voice language MUST always match** to prevent visitor confusion. Meanwhile, `FR-OPR-011` lets an Operator override the voice language for a single token call (e.g., Floor 2 Display defaults to `["hi", "en"]`, and the operator overrides Token `G-042` to **Tamil `ta`**).
- **Risk:** If only the audio switches to Tamil while the screen keeps displaying Hindi text, it violates the Mandatory Sync Rule and confuses waiting visitors.
- **Locked Resolution (`APPROVED`):**
  - Treat `FR-OPR-011` as a **Single-Call Synchronized Language Override** (`overrideLanguage: "ta"`).
  - The `TOKEN_CALLED` WebSocket payload includes `overrideLanguage` plus localized labels for that language.
  - On the TDU, the **active "Now Calling" highlight card** temporarily renders `G-042` (service + counter label) in **Tamil (`ta`)** synchronized with the Tamil voice call, while the rest of the floor table retains its default floor language. Permanent TDU configuration remains untouched.

#### `GAP-02` — Headless Host-Driven Calling (`DEC-03`) vs. Operator Session Authorization & MIS Attribution (`FR-SEC-006`, `FR-RPT-001`)
- **The Conflict:** In QMS-native mode, a human `OPERATOR` logs into a counter (`POST /service-points/{id}/session-start`), and `FR-SEC-006` verifies that the authenticated user is assigned to that counter. In **Headless Host-Driven Mode (`DEC-03`)**, an external **Host Application** (e.g., Hospital HMIS backend using `API_CLIENT` credentials) calls `POST /service-points/{id}/call-next` on behalf of a doctor/teller.
- **Risk:** Either strict user-session enforcement blocks headless HMIS calling, OR bypassing it leaves `operator_id = NULL` in MIS Operator Productivity & Break reports and weakens audit trails.
- **Locked Resolution (`APPROVED`):**
  - Introduce an explicit high-privilege client scope **`queue:operate:proxy`** (approved in Application Registry) for trusted Host systems operating in Headless Mode.
  - Accept an optional structured **`actedBy: { externalUserId, displayName }`** header/payload field on host-driven operator calls, logged alongside `client_id` in `token_event` and `audit_log`.
  - Allow counters configured as `HEADLESS_HOST` to operate without interactive browser login while still recording full operator-level productivity metrics.

#### `GAP-03` — 6-Language Offline Neural TTS (`DEC-04` + `DEC-10`) Memory, CPU & <500ms Latency Budget in Closed-LAN `DM-B`
- **The Conflict:** Running open-source Neural TTS models (Piper + AI4Bharat Indic-TTS) for **6 languages (`en`, `ta`, `hi`, `ml`, `te`, `kn`)** concurrently on CPU in an air-gapped `DM-B` server can consume **2–6 GB RAM** and **1–3 seconds per uncached sentence** — which would breach **`NFR-PRF-003` (< 500 ms LAN display + audio latency)** if invoked synchronously on the live call path.
- **Risk:** Delayed or stuttering audio announcements during morning OPD rush hour, or OOM crashes on `DM-B` servers.
- **Locked Resolution (`APPROVED`):**
  - **2-Clause Natural Prosody (Zero Choppy Word Stitching) + `-16 LUFS` Normalization:** The same Neural TTS speaker model generates just 2 complete natural clauses separated by a natural ~150 ms comma pause (`"Token number A-042,"` + `"please proceed to Cardiology Room 204."`), loudness-normalized to `-16 LUFS` with trimmed silence so live playback sounds seamless and natural in **< 20 ms** (zero live TTS inference on the hot call path; total cache < 150 MB in `BlobStoragePort`).
  - **Backend-Configurable Per-Language Voice Mode:** `TWO_CHUNK_PREWARMED_NEURAL` (default for `DM-B` CPU), `FULL_SENTENCE_ON_THE_FLY_CACHED` (ideal for Cloud TTS / fast servers), and `CUSTOM_STUDIO_UPLOAD` (optional studio overrides).
  - **1-Click Future Language Onboarding:** Adding a new language later requires zero code changes — select/drop in the Neural TTS voice model and click **"Pre-Warm Language Voices"** to auto-generate and normalize all clips in the background (~1–2 min).
  - **Lazy Model Load/Unload & Sizing:** Lazy-load Neural TTS models with idle unload for dynamic text, and budget **+2 vCPU / +4 GB RAM** in `DM-B` when the optional Offline Neural TTS sidecar is enabled.

#### `GAP-04` — Custom Embedded SoC LED Displays (`DEC-09`) vs. Full WebSocket Snapshots, RAM Limits & Internal CA TLS (`DEC-12`)
- **The Conflict:** Custom embedded SoC LED boards (e.g., ESP32 or lightweight ARM SoC) have tight RAM/flash budgets compared to a Raspberry Pi/Chromium browser:
  1. A full `STATE_SNAPSHOT` for an 82-room hospital floor can reach 20–50 KB JSON, overflowing MCU buffers.
  2. Embedded LED boards without a browser/keyboard cannot easily complete an interactive OAuth UI flow.
  3. On closed-LAN `DM-B` using an Internal Root CA (`DEC-12`), microcontrollers need explicit CA cert provisioning or a dedicated Device VLAN.
- **Locked Resolution (`APPROVED`):**
  - Define a formal **`qms.v1.compact` Embedded SoC WebSocket Profile** in Phase 0: minimal JSON frames (< 512 bytes: `{ "t": "G-042", "c": "04", "s": "CALLED", "l": "ta", "seq": 18290 }`) filtered strictly to the display's assigned counter/zone.
  - Support **Admin Pre-Provisioned Device Credentials / Short Pairing Token** (printed/flashed onto the SoC) alongside RFC 8628 screen-code pairing for browser displays.
  - Document a dedicated **Device VLAN** blueprint for closed-LAN deployments using either Internal CA TLS 1.3 or opt-in `INTERNAL_HTTP_APPROVED`.

---

### Medium-Priority Gaps (Address During Phase 0 / Phase 1 Design)

#### `GAP-05` — Offline Signed License (`DEC-02`) Clock-Tampering & Mid-Day Expiry Safety
- **The Gap:** In a zero-internet closed-LAN (`DM-B`), license expiry (`validUntil`) relies on the local OS clock. Abruptly locking the system at midnight or mid-day would endanger hospital operations; conversely, rolling back the OS clock could bypass expiry.
- **Locked Resolution (`APPROVED`):**
  - **Hard Cap on Provisioning Only:** Reject creating new sites/counters above `maxSites` / `maxActiveServicePoints` (`403 LICENSE_LIMIT_EXCEEDED`).
  - **Soft Expiry Grace Period (14–30 days configurable):** Never halt live token issuance/calling on expiry; show persistent Admin/Manager renewal banner and block *new* configuration expansion until renewed.
  - **Monotonic Timestamp Watermark:** Persist `last_seen_utc` in PostgreSQL to detect backward clock jumps and raise a `LICENSE_CLOCK_ANOMALY` audit event.

#### `GAP-06` — Complex-Script Shaping for 6 Indian Scripts on 58mm/80mm Thermal Printers (`DEC-04` + `FR-DEV-004`)
- **The Gap:** Tamil, Hindi (Devanagari), Malayalam, Telugu, and Kannada rely on complex Unicode ligatures and vowel-sign reordering. Standard ESC/POS printer character tables fail on all five Indic scripts, and naive Java `Graphics2D` rendering can mis-shape Malayalam/Telugu/Tamil conjuncts without proper OpenType shaping.
- **Locked Resolution (`APPROVED`):**
  - **Zero Central Server Load & ~1s Total Print Speed:** Central QMS returns only ~500 bytes of JSON (< 50 ms). The **Kiosk's local Chromium browser** renders the 58mm (`384px`) / 80mm (`576px`) 1-bit monochrome bitmap locally in **15–30 ms** using its native HarfBuzz/Skia complex-script shaping + pre-cached self-hosted **Noto Sans** 6-script fonts (`en`, `ta`, `hi`, `ml`, `te`, `kn`, ~3–5 MB total) + pre-cached logo, with auto-wrapping for longer regional labels and Admin live 58mm/80mm preview (`FR-CFG-004`).
  - **Direct ESC/POS Print via `127.0.0.1`:** Sends the ~8 KB raw 1-bit bitmap to the Local Device Agent on `127.0.0.1` (< 1 ms), which streams `GS v 0` + auto-cut directly to the USB/Ethernet thermal printer (bypassing slow OS print spoolers).
  - **Zero-Failure Safeguards:** Real-time printer health pre-check, backup-printer failover, local retry queue (never duplicates tokens), 5–10s on-screen token confirmation fallback, and physical 6-script certification in the Phase 2 Device Lab.

#### `GAP-07` — Bleeding-Edge Technology Stack Compatibility (`Java 25`, `Spring Boot 4.2.0`, `Angular 22`, `PostgreSQL 18`, `Flyway`)
- **The Gap:** Brand-new major versions (Spring Framework 7 / Jakarta EE 11, Angular 22 zoneless, PostgreSQL 18 native `uuidv7()`) frequently encounter third-party library lag — especially in document export libraries (PDF/XLSX/DOCX), `springdoc-openapi`, `Flyway Community` PostgreSQL 18 dialect support, and Keycloak Spring Security adapters.
- **Locked Resolution (`APPROVED`):**
  - Make **Phase 0 Week 1–2 Compatibility Spike** a mandatory Go/No-Go Gate: compile and run a skeleton Gradle + Spring Boot 4.2 + PostgreSQL 18 + Flyway + Keycloak + Angular 22 + PDF/XLSX/DOCX export test via Testcontainers, pinning exact verified patch versions in `gradle/libs.versions.toml` and ADR-001.

#### `GAP-08` — Mid-Day Global Token Guard (`DEC-05`) on 24x7 Hospitals with Overnight Active Tokens (`DEC-06`)
- **The Gap:** A 24x7 hospital may still have 1–3 overnight tokens `WAITING` at the `04:00 AM` rollover boundary. If the Mid-Day Guard requires strictly `0` active tokens even at scheduled rollover, a scheduled Global Token Mode switch could get stuck indefinitely.
- **Locked Resolution (`APPROVED`):**
  - **Interactive Mid-Day Toggle:** Blocked (`409`) whenever active tokens > 0 and auto-scheduled for `NEXT_ROLLOVER`.
  - **Scheduled Rollover Activation:** Executes unconditionally at the site's rollover timestamp for the new `business_date`; any 1–3 carried-over tokens from the prior business date either auto-expire per EOD policy or finish cleanly under their original `policy_version_id` via `allowMixedMode: true`.

#### `GAP-09` — Per-Site Backup/Restore (`FR-MGR-009`) & Cold Parquet Archive Retrieval in Shared Multi-Tenant DB (`DM-A`)
- **The Gap:** Full database backup/PITR (`pg_basebackup`) works cleanly for single-tenant `DM-B`, but in shared multi-tenant `DM-A`, restoring a single branch from a cluster backup would roll back other tenants! Additionally, querying 3-year-old archived Parquet partitions needs a clear operational path.
- **Locked Resolution (`APPROVED`):**
  - Distinguish **Cluster DR Backup/PITR** (infrastructure-level `pg_basebackup` + WAL) from **Per-Site Logical Backup/Restore** (tenant/site-scoped JSON/Parquet export & idempotent import tool safe for `DM-A` and `DM-B`).
  - Document an on-demand **Cold Archive Query/Re-hydration Utility** for auditors needing >24-month historical token timelines.

---

### Low-Medium Priority Gap

#### `GAP-10` — Host-Driven Ticket Print Payload Format (`DEC-03`)
- **The Gap:** When an external Host app (HMIS/Bank/POS) calls `POST /api/v1/sites/{siteId}/tokens` and prints the ticket on its own desk printer, some hosts want structured JSON fields while others want a ready-to-print HTML/PNG ticket matching the site's QMS template.
- **Locked Resolution (`APPROVED`):** Always return structured `printPayload` JSON (token number, localized service name, waiting count, ETA, QR payload, promotional text) AND support an optional `?includeRenderedTicket=png|html` parameter so hosts can either render natively or print QMS's pre-rendered multilingual template directly.

---

## 3. Decision-by-Decision Component Impact Analysis (`DEC-01`–`DEC-16`)

| Decision | Backend (`Core` & `WS`) | Database (`PG 18`) | Frontend (`Angular 22`) | Security / IAM | DevOps / Infra | Hardware / Edge | Effort Impact |
|---|---|---|---|---|---|---|---|
| **DEC-01** (Single Multi-Tenant Codebase for `DM-A`/`DM-B`/`DM-D`) | Mandatory tenant context filter on every request; `Spring Modulith` isolation | `tenant_id` + PostgreSQL RLS (`SET LOCAL app.tenant_id`) on all tables | Role & tenant-aware shell; single build | Tenant claims in Keycloak JWT; cross-tenant CI tests | Identical OCI images for Docker Compose, Offline Bundle, and Helm | None | **High (Foundational)** |
| **DEC-02** (Signed Offline + SaaS Licensing) | `license-entitlement` module verifying Ed25519/RSA signature & caps | `tenant_entitlements`, `license_audit`, `last_seen_utc` watermark | Platform Admin license issuer UI + soft grace renewal banner | Asymmetric keypair (offline public key embedded; private key strictly isolated) | Mount signed license file in `DM-B` Compose | None | **Medium** |
| **DEC-03** (Host-Driven Headless + QMS-Native) | `queue:operate:proxy` scope, `actedBy` attribution, `HEADLESS_HOST` counters, optional rendered ticket | `acted_by_external_user` columns on `token_event` & `audit_log` | Show host-driven calls seamlessly in Floor View & Displays | App Registry approval + per-client rate limits + HMAC webhooks | Sandbox mock HMIS + Bank/Retail test harnesses | None | **Medium** |
| **DEC-04** (6-Language Pack + Mandatory Voice-Display Sync + EN Fallback) | ICU bundle resolver + strict English fallback + synchronized TDU language resolver | `display_units.languages_json` (unified display+voice set); `names_i18n` JSONB | 6-language ICU bundles + self-hosted Noto Sans fonts; synced "Now Calling" override card | Input validation on locale codes | Self-hosted font & audio pack bundled in Docker image | 6-script raster print in Device Agent | **High** |
| **DEC-05** (Global Token `SITE` Default + Mid-Day Guard) | Mid-Day active-token check (`409`) + rollover scheduler + break-glass override | `global_token_policy`, `scheduled_policy_changes` | Admin/Manager toggle UI with preview, active-token guard warning & rollover scheduling | `PLATFORM_ADMIN`, `TENANT_ADMIN`, `SITE_MANAGER` + MFA step-up + audit | Rollover job monitoring | Short-format option for 7-segment displays | **Medium** |
| **DEC-06** (Configurable Rollover + `STRICT` Counter) | Business-day resolver using site IANA timezone; `STRICT` atomic counter | `numbering_counter` + composite unique indexes | Site rollover time picker in Admin UI | None | NTP sync enforced in `DM-B` runbook | None | **Low** |
| **DEC-07** (100% Configurable Punctuality/No-Show + Defaults) | Policy-driven scheduler (zero hardcoded constants); seed default templates | `scheduling_policies` (versioned JSONB) | Policy editor UI with "Reset to Advisable Defaults" | Policy changes audited & versioned | Seed Flyway migration | None | **Medium** |
| **DEC-08** (Forward-Back Fallback) | Fallback router checking active service counters + Manager alert emitter | `return_to_service_point_id` + `fallback_policy` | Manager alert toast when no service counters active | None | None | None | **Low** |
| **DEC-09** (Browser/Tablet + RPi + Custom Embedded SoC + Legacy Bridge) | Add `qms.v1.compact` WebSocket profile (<512B frames) for embedded SoCs | `devices.protocol_profile` (`FULL_WEB` \| `COMPACT_SOC` \| `LEGACY_BRIDGE`) | `Doctor-Room Mode` tablet PWA + responsive `display-web` | RFC 8628 pairing + pre-provisioned SoC device credentials | Publish Embedded SoC protocol spec & simulator | Device Agent (ESC/POS + optional 4x4/7-seg plugin) | **Medium-High** |
| **DEC-10** (Hybrid Offline Neural TTS + Cloud TTS + Cache) | `AudioEnginePort` SPI + pre-warming worker + content-hash cache + EN fallback | `audio_cache_index` (relative object keys in `BlobStoragePort`) | Admin UI *"Generate & Preview Voice"* + studio override upload | Cloud TTS API keys in Secrets Manager | Offline Piper/Indic-TTS Docker sidecar (+2 vCPU / +4 GB RAM in `DM-B`) | Display client local audio cache | **High** |
| **DEC-11** (Keycloak Local + Configurable AD/LDAP/SAML) | Zero custom code (stateless JWT Resource Server) | None | Standard OIDC login redirect | Keycloak realm-as-code with IdP brokering templates | Documented Keycloak federation runbook | None | **Low** |
| **DEC-12** (TLS 1.3 Default + Opt-In Closed-LAN HTTP) | Startup transport policy validator (blocks silent downgrade) | None | Dynamic protocol detection (`http/ws` vs `https/wss`) | Strict HSTS/cookies in TLS mode; compliance warning log in opt-in HTTP | Automated Internal CA cert generator script in `DM-B` bundle | Dedicated Device VLAN guide for SoCs | **Low-Medium** |
| **DEC-13** (DPDP 2023 / CERT-In Retention Defaults) | Scheduled retention purge/anonymization & partition archival jobs | Monthly partitioning + AES-256-GCM encrypted contact columns | Tenant retention policy editor + data export/erasure UI | Encryption key rotation + PII-free logs | Cold Parquet archive job to `BlobStoragePort` | None | **Medium** |
| **DEC-14** (R1 SMTP Alerts + `NotificationPort` SPI; P4 SMS/WhatsApp) | `NotificationPort` SPI + R1 `SmtpEmailAdapter` + consent/DLT schema hooks | `notification_consents`, `notification_templates`, `notification_logs` | SMTP config in Tenant Admin UI | Encrypted SMTP credentials | Local SMTP relay config option in `DM-B` | None | **Low** |
| **DEC-15** (Software-First + Optional Turnkey / SoC / CMC) | Hardware-agnostic APIs | Device inventory & warranty metadata | Device Fleet Health dashboard | Remote device revocation | Certified Hardware Compatibility List (HCL) | Physical Device Lab for certification | **Low** |
| **DEC-16** (`P0`–`P3` Release 1; `P4` Growth) | Keep `P4` modules cleanly separated behind feature flags / SPIs | Include schema hooks (`consent`, `feedback`) without bloating R1 queries | Focus R1 on `console-web`, `kiosk-web`, `display-web` (defer `visitor-web` PWA to `P4`) | Enforce `P0` security gates before any `P1`–`P3` go-live | Staged CI/CD milestones aligned to `P0`–`P3` | None | **Scope Clarity** |

---

## 4. Locked Gap Resolutions Register (`GAP-01`–`GAP-10` — All Approved)

All 10 gaps identified above have been reviewed and **LOCKED** by stakeholders on `2026-12-16`:

| Gap ID | Status | Locked Architectural Action |
|---|---|---|
| **GAP-01** | **LOCKED** | Synced Single-Call Highlight on TDU (*"Now Calling"* card temporarily renders in override language synced with voice; rest of floor table unchanged). |
| **GAP-02** | **LOCKED** | Dedicated `queue:operate:proxy` scope for approved Host `API_CLIENT`s + optional `actedBy` operator metadata + `HEADLESS_HOST` counter mode. |
| **GAP-03** | **LOCKED** | Configurable per-language voice mode (`TWO_CHUNK_PREWARMED_NEURAL` default with `-16 LUFS` normalization + `FULL_SENTENCE_ON_THE_FLY_CACHED` + `CUSTOM_STUDIO_UPLOAD`), 1-click *"Pre-Warm Language Voices"*, lazy model unload, +2 vCPU / +4 GB RAM budget for `DM-B` TTS sidecar. |
| **GAP-04** | **LOCKED** | Formal `qms.v1.compact` (< 512-byte JSON) WebSocket profile + Admin pre-provisioned Device Credentials alongside RFC 8628 pairing + dedicated Device VLAN guide. |
| **GAP-05** | **LOCKED** | Hard-block provisioning above licensed caps (`403`); 14–30 day soft expiry grace period (live queues never halt; renewal banner + block new expansion); monotonic `last_seen_utc` watermark for clock-rollback alerts. |
| **GAP-06** | **LOCKED** | Zero-delay local Kiosk Browser Canvas/HarfBuzz 1-bit raster rendering (self-hosted Noto Sans 6-script pack) -> `127.0.0.1` -> Local Device Agent direct ESC/POS `GS v 0` (bypassing OS spooler); physical 6-script Phase 2 Device Lab certification. |
| **GAP-07** | **LOCKED** | Mandatory Phase 0 Week 1–2 Compatibility Spike validating Java 25 + Spring Boot 4.2 + PG 18 + Flyway + Keycloak + Angular 22 + PDF/XLSX/DOCX export via Testcontainers, pinned in `gradle/libs.versions.toml` and `ADR-001`. |
| **GAP-08** | **LOCKED** | Interactive mid-day Global Token toggles blocked (`409`) when active tokens > 0; scheduled rollover switches activate unconditionally for the new `business_date` while carried-over overnight tokens expire per EOD or finish cleanly under their original policy. |
| **GAP-09** | **LOCKED** | Two-tier backup/DR: Infrastructure `pg_basebackup` + WAL PITR for cluster DR + Per-Site Logical Export/Restore (JSON config + Parquet data, idempotent restore) safe for both `DM-A` & `DM-B` + Admin Cold Archive query/re-hydration utility. |
| **GAP-10** | **LOCKED** | Always return fast structured `printPayload` JSON (~500B) + optional `?includeRenderedTicket=html\|png` (lightweight Skia/HTML) only when a host explicitly requests a pre-rendered template. |

**Next Step:** Proceed to creating the **Phase-by-Phase Development Plan** (Phase 0 -> Phase 1 -> Phase 2 -> Phase 3 -> Phase 4).
