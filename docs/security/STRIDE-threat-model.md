# `oneQMS` STRIDE Threat Model (Phase 0.2 Security Baseline)

> **Scope:** Single Multi-Tenant Codebase (`DM-A` Cloud SaaS, `DM-D` Dedicated Cloud, `DM-B` Zero-Internet Closed LAN)  
> **Target Standard:** OWASP ASVS Level 2 · India DPDP Privacy Compliance (`DEC-13`)

---

## 1. Trust Boundaries

1. **Public / Visitor Edge:** Touch Kiosks, Master/Counter Display TVs (`display-web`), Embedded SoCs (`qms.v1.compact`), and Mobile Visitor PWA (`visitor-web`).
2. **Local Edge Host (`127.0.0.1`):** `qms-device-agent` local thermal print & RS-485 hardware bridge (bound strictly to loopback; origin-locked + session-tokenized).
3. **API & Real-Time Control Plane:** `qms-core-api` (Java 25 / Spring Boot 4.2) + `qms-realtime-gateway` (RFC 6455 WebSocket) behind TLS 1.3 + HSTS Nginx/Ingress.
4. **Data & IAM Plane:** PostgreSQL 18 (RLS + monthly partitions), Keycloak 26 (OIDC/PKCE/MFA/RFC 8628), Valkey (BSD-3-Clause ephemeral cache/Pub-Sub), `BlobStoragePort` (Local Volume / SeaweedFS Apache 2.0 / Cloud S3).

---

## 2. STRIDE Threat & Mitigation Matrix

| Category | Specific Threat Scenario | Mandatory Control Implemented in `oneQMS` | Verification Gate |
|---|---|---|---|
| **S — Spoofing** | Forged JWT, wrong Keycloak realm, or unapproved host app calling `/api/v1/*` | Keycloak RS256 JWT validation + Application Registry (`PENDING` -> approved; four-eyes for high-risk scopes); `MfaStepUpValidator` (`amr`/`acr`) on sensitive admin toggles. | `AC-11`, `AC-12`, `SecurityAccessControlTest` |
| **S — Spoofing** | Bearer JWT leaked in WebSocket URLs or proxy access logs | Zero JWTs in WS URLs (`INT-WS-002`); clients exchange Bearer token via `POST /api/v1/ws/ticket` for a 30s single-use Valkey ticket (`getAndDelete`). `QmsWebSocketHandler` rejects `?access_token=` / `?jwt=` with `1008 POLICY_VIOLATION`. | `WsTicketServiceTest`, `QmsWebSocketHandlerTest` |
| **T — Tampering** | Cross-tenant ID guessing (BOLA / IDOR) or client forging `X-Tenant-Id` header | Tenant ID extracted **exclusively** from verified JWT claim (`TenantRlsContextFilter`). Every DB transaction sets `SET LOCAL app.tenant_id` (`TenantRlsEnforcer`) backed by PostgreSQL 18 RLS on every tenant-owned table. | `AC-10`, `rls-smoke-test.sql`, `Postgres18RlsAndConcurrencyIT` |
| **T — Tampering** | Offline license tampering or clock rollback in `DM-B` | Ed25519 cryptographic signature verification (`Ed25519LicenseVerifier`) + monotonic `last_seen_utc` watermark (`GAP-05`). Hard-blocks over-provisioned sites/counters; never halts live queues on expiry. | `LicenseEnforcementTest` |
| **T — Tampering** | Webhook payload spoofing, replay attack, or SSRF into internal LAN/cloud metadata | `WebhookSecurityValidator` + `WebhookDeliveryWorker`: HMAC-SHA256 signing with 5-min anti-replay timestamp, SSRF private/loopback/link-local IP blocker (explicit `DM-B` LAN allow-list only), and HTTP redirect following disabled (`Redirect.NEVER`). | `AC-15`, `WebhookSecurityAndSsrfTest`, `TierP0AdaptersAndRelayTest` |
| **R — Repudiation** | Operator or Headless Host app disputing token calls, breaks, or config changes | Append-only partitioned `audit_logs` & `token_events` recording `actor_id`, `client_id`, `acted_by_external_user` (`GAP-02`), `source_ip`, and `trace_id`. | `AC-15`, `V002`, `V005` |
| **I — Information Disclosure** | Visitor PII leaked on public TV displays, logs, or retained past DPDP window | Zero PII fields in `display-web` (`frontend-invariants.test.mjs`), phone masking in SMS/WhatsApp logs (`SmsDltNotificationAdapter.maskPhone`), AES-256-GCM field encryption (`PiiFieldCryptoService`), and scheduled DPDP purge (`DpdpRetentionPurgeService`). | `DEC-13`, `TierP1SecurityAndReportsTest` |
| **I — Information Disclosure** | Unprotected REST route accidentally exposed in future PR | Build-time ArchUnit **Deny-by-Default Route Scanner** (`DenyByDefaultRouteScannerTest`) fails CI if any controller route lacks `@PreAuthorize` (outside explicit allow-list). | `AC-14` |
| **D — Denial of Service** | Public visitor endpoint flooding, API client abuse, or Valkey outage | Sliding-window rate limiter on `/public/visitor/*` and authenticated clients (`ClientRateLimiterService`, `429`), PostgreSQL Transactional Outbox fallback if Valkey goes down (`NFR-AVL-003`), and k6 5x `RD-1` load tests. | `AC-01`, `AC-24` |
| **E — Elevation of Privilege** | Operator mutating TDU layouts/languages directly or Site Manager deleting HQ compliance ads | Role-gated controllers (`@PreAuthorize`): Operators submit `PENDING` language requests only; HQ-locked playlists reject Site Manager edits (`SignageCmsService`); container images run strictly non-root (`UID 10001`). | `DisplayMultilingualAndGovernanceTest`, `SignageCmsAndEmergencyTest` |
