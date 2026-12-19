# `oneQMS` — Operator, Site Manager & Administrator Manual (English)

> **Release 1 (`P0`–`P3`) Operational User Guide (`SVC-003`)**  
> Applicable to Cloud SaaS (`DM-A`), Dedicated Cloud (`DM-D`), and Zero-Internet Closed-LAN (`DM-B`).

---

## 1. Signing In & Security Controls
1. Open the Operations Console at `https://<qms-host>/console/`.
2. Click **OIDC Sign In** to authenticate via Keycloak (PKCE S256).
3. Privileged actions (Global Token Policy toggles, Four-Eyes Application Registry approvals) require MFA step-up verification.
4. Sessions automatically show only the workspaces authorized for your role (`OPERATOR`, `SITE_MANAGER`, `TENANT_ADMIN`, `PLATFORM_ADMIN`, `ANALYST`).

---

## 2. Counter Operator Workflow (`Operator` & `1-Tap Desk`)
1. **Select Site & Counter:** Confirm your active Service Point (e.g., `SP-1`).
2. **Call Next Token:** Click **Complete & Call Next** (single-click finishes the current token and atomically reserves the next highest-priority waiting token via `FOR UPDATE SKIP LOCKED`).
3. **Single-Call Language Override (`GAP-01`):** Select a language (`EN`, `TA`, `HI`, `ML`, `TE`, `KN`) before calling or recalling — both the Display "Now Calling" highlight card AND voice announcement synchronize in that language without altering floor defaults.
4. **Stage Actions:** Use **Start Serving**, **Recall**, **Hold**, **Skip**, **No-Show**, or **Complete** as needed.
5. **Mandatory Break Reason (`FR-OPR-006`):** Pausing a service point requires selecting/entering a break reason.
6. **Request Floor Display Language Change (`FR-OPR-011`):** Submit a 1-click request to your Site Manager; once approved, the target TDU updates live without affecting other floors.

---

## 3. Site Manager Workflow (`Floor & Chat`, `TDU & Signage`, `MIS & SLA`)
1. **Live Floor Monitoring:** Open **Floor & Chat** to view live counter statuses, waiting depth, and red SLA breach alerts (with audible beeper).
2. **1-Click Counter Activation & Floor Chat:** Activate idle counters directly or send real-time instructions via **Operator–Manager Floor Chat**.
3. **Emergency Broadcast (`FR-DSP-009`):** Enter an urgent safety announcement and click **Broadcast to All TDUs** (<2s override; pauses promo videos automatically). Click **Clear Broadcast** to resume normal queues.
4. **TDU Layout & Signage:** Use **TDU & Signage** to choose `FULL_TOKEN_GRID`, `SPLIT_LEFT_TOKENS_RIGHT_VIDEO`, `SPLIT_TOP_NOW_CALLING_BOTTOM_GRID`, or `PORTRAIT_VERTICAL` layouts and approve Operator language requests in 1 click.
5. **Webhook DLQ Replay:** Inspect dead-lettered host webhooks under **Floor & Chat** and click **Replay** to re-queue immediately.
6. **MIS & SLA Exports:** Open **MIS & SLA** to download **PDF (Red SLA)**, **XLSX**, **DOCX**, or formula-safe **CSV** reports served strictly from pre-aggregated rollup tables.

---

## 4. Administrator & Security Setup (`Admin & Security`, `Central HQ`)
1. **License Status:** Verify licensed site/counter caps and validity banner at the top of **Admin & Security**. Live queues never halt on license expiry; expansion above licensed caps returns `403 LICENSE_LIMIT_EXCEEDED`.
2. **Sites, Services & Counters:** Add Sites, Services (with SLA targets and token prefixes), and Service Points (`PC_BROWSER`, `TABLET_PWA`, `HEADLESS_HOST`, `CALL_PAD`).
3. **Global Token Mode (`DEC-05`, `GAP-08`):** Toggle `SITE` or `TENANT` boundary Global Token Mode. If active tokens exist mid-day, the Mid-Day Guard automatically schedules activation for `NEXT_ROLLOVER`.
4. **Application Registry & Four-Eyes Approval (`FR-SEC-001`–`004`):** Register host integrations (`PENDING`); a second authorized admin approves high-risk scopes (`queue:operate:proxy`, `token:issue:global`, `config:admin`). Revoking a client terminates its REST/WebSocket access within 10 seconds.
5. **Per-Site Logical Backup (`GAP-09`):** Open **Central HQ** and click **Export Site Backup JSON** for portable site-level configuration exports.

---

## 5. Self-Service Kiosk & Thermal Printer Operations
- Visitors complete token issuance in **4 taps or fewer** with **Accessible Height (Wheelchair)** mode, **Directory / Info** mode, and **6-language** self-hosted Noto Sans typography.
- The local `qms-device-agent` (`127.0.0.1:9100`) converts rendered 1-bit monochrome ticket bitmaps to direct ESC/POS `GS v 0` commands (~1s print) and reports `PAPER_LOW`, `PAPER_OUT`, `PAPER_JAM`, and `COVER_OPEN` telemetry alerts automatically.
