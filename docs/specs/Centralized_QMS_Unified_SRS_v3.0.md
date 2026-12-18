# Software Requirements Specification (SRS)
## Centralized Queue & Token Management System (QMS) Platform

> **Security-First · Domain-Agnostic · Multi-Tenant · 10-Year Longevity Architecture · API-First & Real-Time**

---

### Document Control

| Attribute | Specification |
|---|---|
| **Document ID** | `QMS-SRS-UNIFIED-001` |
| **Version** | **3.2 (Approved Development Baseline — All 16 Decisions Locked)** |
| **Date** | 2026-12-16 |
| **Status** | **LOCKED Baseline** — Ready for Gap/Impact Review & Phase-by-Phase Development Plan |
| **Standard Alignment** | IEEE 29148:2018 · OWASP ASVS 5.0 (Level 2) · WCAG 2.2 AA · OpenAPI 3.1 · RFC 6455 · RFC 8628 · RFC 9457 |
| **Target Lifecycle** | **10-Year Operational Longevity (2026–2036)** |
| **Technology Baseline** | Java 25 (LTS) · Spring Boot 4.2.0 (Spring Modulith) · Angular 22 · PostgreSQL 18 · Flyway · Keycloak (OAuth2/OIDC) · Valkey (BSD-3-Clause) · `BlobStoragePort` (Local Volume / SeaweedFS Apache 2.0 / Standard S3) · Offline/Cloud Neural TTS SPI · Gradle · Docker / Kubernetes |
| **Sources Synthesized** | 1. `QMS_SRS.pdf` (v1.1, 19 pp.)<br>2. `Centralized_QMS_Service_SRS_v2.1_Chatgpt.pdf` (v2.0 + v2.1 Amendment, 16 pp.)<br>3. `Centralized Queue Management System - SRS_Gemini.pdf` (v1.2, 12 pp.)<br>4. `SRS_-_Unified_Queue___Token_Management_Platform__QFlow__Cluade.pdf` (v0.2, 42 pp.)<br>5. Reference Operational Baseline: `QMSSpec(KCGMC).PDF` (`HSCC/KCGMC/IT/2015/01`, Vol. IV, pp. 52–59) |

### Normative Conventions
- **Requirement Keywords (RFC 2119):** `SHALL` = mandatory; `SHOULD` = strongly recommended; `MAY` = optional.
- **MoSCoW Priority:** `M` (Must — Release 1 / MVP), `S` (Should — Release 1.5 / Phase 2), `C` (Could — Growth / Phase 3+).
- **Delivery Tiers:** `P0` (Security & Trust Foundation — mandatory gate before go-live), `P1` (Core Queue Correctness & Global Tokens), `P2` (Real-Time Displays, Kiosk, Edge & Operator), `P3` (Integrations, Manager/HQ, SLA, Reports & Signage), `P4` (Growth: Virtual Queue, Notifications, ETA, Feedback, Hybrid Edge, SDKs).
- **Requirement IDs:** `FR-<AREA>-nnn` (Functional), `NFR-<AREA>-nnn` (Non-Functional), `INT-<AREA>-nnn` (Interface), `DR-nnn` (Data), `DEV-nnn` (DevOps), `SVC-nnn` (Service/Operations), `AC-nn` (Acceptance), `DEC-nn` (Open Decision).
- **Boundary:** This SRS defines externally testable product behavior, security controls, contracts, and architectural guardrails. Detailed schemas, wireframes, and runbooks are produced in Phase 0 companion artifacts (SAD, OpenAPI 3.1 spec, ERD, STRIDE Threat Model, UX Specs, Ops Runbook).

---

## Table of Contents
1. [Executive Summary, Product Vision & 10-Year Longevity Mandate](#1-executive-summary-product-vision--10-year-longevity-mandate)
2. [Deep Comparative Review of Source SRS Documents & Conflict Resolution](#2-deep-comparative-review-of-source-srs-documents--conflict-resolution)
3. [Scope, Domain-Neutral Hierarchy & Deployment Topologies](#3-scope-domain-neutral-hierarchy--deployment-topologies)
4. [System Architecture & 10-Year Longevity Engineering](#4-system-architecture--10-year-longevity-engineering)
5. [Domain Model, Two-Level Lifecycle & Queue Orchestration Engine](#5-domain-model-two-level-lifecycle--queue-orchestration-engine)
6. [Functional Requirements Specification](#6-functional-requirements-specification)
7. [External Interface Specifications (REST, WebSocket, Webhooks, Hardware & UX)](#7-external-interface-specifications-rest-websocket-webhooks-hardware--ux)
8. [Data Architecture, PostgreSQL 18 Persistence & 10-Year Retention](#8-data-architecture-postgresql-18-persistence--10-year-retention)
9. [Non-Functional Requirements (NFRs)](#9-non-functional-requirements-nfrs)
10. [Exception Handling, Failure Modes & Recovery Matrix](#10-exception-handling-failure-modes--recovery-matrix)
11. [DevOps, CI/CD Quality Gates, Operations & Backup/DR](#11-devops-cicd-quality-gates-operations--backupdr)
12. [Testing Strategy & Formal Acceptance Criteria](#12-testing-strategy--formal-acceptance-criteria)
13. [Phased Implementation Roadmap, Risks & Open Decisions Register](#13-phased-implementation-roadmap-risks--open-decisions-register)
14. [Complete Requirements Traceability Matrix (RTM)](#14-complete-requirements-traceability-matrix-rtm)

---

## 1. Executive Summary, Product Vision & 10-Year Longevity Mandate

### 1.1 Business Objective & Universal Product Promise
The objective is to design, build, and operate a **Centralized, Multi-Tenant, Domain-Agnostic Queue & Token Management System (QMS)** that any external business application—such as a Hospital Management Information System (HMIS), Core Banking System (CBS), Hotel Property Management System (PMS), Laboratory Information System (LIMS), College ERP, Retail POS, or Government Citizen Portal—can plug into via standardized **REST APIs** and **Webhooks**, while driving real-time **WebSocket** displays, multilingual audio announcements, digital signage, self-service kiosks, visitor PWAs, and operator/manager consoles.

**Product Promise:** A consuming business application SHALL configure its published service catalog and call documented REST APIs without ever building its own token sequencing, queue scheduling, SLA tracking, or display broadcasting. The first reference deployment (`RD-1`) SHALL satisfy 100% of the operational requirements of Kalpana Chawla Govt. Medical College & Hospital (KCGMC, Karnal: 1,000–2,000+ daily OPD patients, 5 floors, 14 registration counters, 5 token kiosks, 82 consultant rooms) while scaling cleanly to multi-industry enterprise deployments over a **10-year operational horizon (2026–2036)**.

### 1.2 Five Core Design Pillars
1. **Security-First Zero Trust (`P0` Gate):** No anonymous callers (except strictly rate-limited, signed visitor tracking/join endpoints and minimal health probes). Every application, user, and device is registered, approved, authenticated, and authorized per request with deny-by-default enforcement and absolute tenant isolation.
2. **10-Year Architectural Longevity (2026–2036):** Hexagonal (Ports & Adapters) modular monolith with enforced module boundaries (`Spring Modulith` + `ArchUnit`), open industry standards only (OpenAPI 3.1, RFC 6455, RFC 9457, OIDC, OpenTelemetry), database range partitioning + cold archival from Day 1, and explicit LTS upgrade paths so the platform survives 3–5 major framework/hardware generations without a rewrite.
3. **Radical Usability for Every Persona:** Maximum 4 taps on touch kiosks (WCAG 2.2 AA, 64px+ targets, accessible height mode), single-click *Complete & Call Next* and simplified *Doctor-Room Mode* for operators (<= 30 minutes training), zero-app-install QR tracking PWA for visitors, and self-healing plug-and-play browser displays.
4. **Domain-Agnostic, Configuration-Driven Core:** Hospital, bank, hotel, college, retail, and government workflows are expressed entirely through configurable hierarchies, custom labels, JSON-schema metadata, routing policies, and on-demand Global Token / Cross-Area Roaming policies—never hardcoded branches.
5. **Transactional Correctness & Graceful Resilience:** PostgreSQL 18 is the sole durable source of truth (transactional outbox, atomic token counters, `FOR UPDATE SKIP LOCKED` reservations). REST is authoritative; WebSockets are self-healing projections. Systems degrade gracefully during Valkey, Keycloak, or WAN outages.

### 1.3 System Ownership Boundaries

| Concern | Authoritative Owner | Integration Boundary |
|---|---|---|
| Customer / Patient / Student / Account Master Record | **Host Application** (HMIS, CBS, PMS, ERP) | QMS stores opaque `externalRef` + minimal optional display label; never stores clinical, financial, or academic records. |
| Appointment Booking, Eligibility, Billing, Clinical Outcome | **Host Application** | Host pushes/updates appointment projections via REST; QMS manages check-in, priority, and live queue execution; QMS emits webhooks on lifecycle transitions. |
| Token Sequencing, Queue Ordering, Stage Routing, SLA, Display Feeds | **Centralized QMS** | Authoritative state in PostgreSQL 18; exposed via REST API v1 and WebSocket `qms.v1`. |
| Identity, SSO, MFA, Credential Issuance | **Keycloak (OIDC/OAuth 2.0)** | QMS acts as stateless Resource Server and enforces tenant/site/resource authorization + Application Registry checks. |
| Physical TVs, Kiosk Enclosures, Thermal Printers, Speakers, Cabling | **Customer / Integrator** | QMS provides browser clients, signed Device Agent (ESC/POS + legacy bridge), and vendor-neutral hardware specs. |

### 1.4 Delivery Priority Order (Security-First)
No feature tier may go live in any shared or production environment until the **`P0` Security & Trust Foundation** controls it depends on pass automated acceptance (`AC-11`–`AC-15`):
1. **`P0` — Security & Trust Foundation:** Keycloak realm/roles/scopes, Application Registry & approval workflow (four-eyes), per-request JWT & scope validation, PostgreSQL RLS tenant isolation, immutable audit trail, secrets management, RFC 8628 device pairing, CI security gates & deny-by-default route scanner.
2. **`P1` — Queue Correctness & Global Tokens:** Two-level Journey/Stage engine, atomic PostgreSQL numbering (`SERVICE`/`SITE`/`GLOBAL`), on-demand Global Token & Cross-Area Roaming with concurrency guard, priority/aging scheduler, idempotent REST API v1, concurrency stress suite.
3. **`P2` — Real-Time, Displays, Kiosk & Operator:** Transactional outbox, WebSocket gateway (`POST /ws/ticket`, `STATE_SNAPSHOT`, `RESYNC`), Master/Counter display web app, multilingual audio/TTS, touch kiosk + Device Agent (ESC/POS raster Devanagari printing + legacy call-pad/7-segment bridge), Operator Console.
4. **`P3` — Operations, Integrations & Governance:** Appointment check-in & interleaving, HMAC-signed webhooks with DLQ/replay, Manager Floor View & SLA escalation alerts, Central HQ monitoring, Digital Signage CMS, Emergency Broadcast, MIS Reports & exports (PDF/XLSX/CSV/DOCX), Device Fleet Health.
5. **`P4` — Growth & Ecosystem:** Virtual Queue & Visitor Tracking PWA (with SSE fallback), Multi-channel Notifications (SMS/WhatsApp/Email/Push + consent/DLT), Dynamic ETA & ML forecasting, Post-Service Feedback (CSAT/NPS), Visual Journey Designer, Hybrid Edge Node (`DM-C`), SDKs & Developer Portal, BI Parquet export.

---

## 2. Deep Comparative Review of Source SRS Documents & Conflict Resolution

### 2.1 Individual Deep Assessment of the 4 Source SRS Documents

| Source Document | Pages / Version | Key Strengths Retained | Critical Gaps & Weaknesses Identified |
|---|---|---|---|
| **Doc 1:** `QMS_SRS.pdf` | 19 pp. / v1.1 | Strongest concrete KCGMC operational detail & RTM; explicit `ACTIVE_IDLE` state and **Cross-Area Concurrency Guard** (`allow_parallel_queues`) for Global Tokens; 4 cross-area check-in channels; rich REST/WS payload samples including Hindi Devanagari TTS; ESC/POS, 4x4 call pad, and 7-segment hardware bridges; Operator-Manager chat & DOCX export. | **Security flaw:** JWT passed in WebSocket query string (`?token=`), leaking secrets in logs. Relies on **Redis** as primary token counter (durability risk). Flat single-level FSM mixes journey and step states. No technology stack pinned. Missing Application Registry, OWASP ASVS, DPDP/privacy controls, virtual queue, notifications, feedback, transactional outbox, and CI/CD. |
| **Doc 2:** `Centralized_QMS_Service_SRS_v2.1_Chatgpt.pdf` | 16 pp. / v2.0 + v2.1 | **Best domain modeling:** Clean separation of **Journey vs. Stage** states; Transactional Outbox in PostgreSQL 18; REST authoritative / WS projection rule; Flyway expand-and-contract migrations; Modular Monolith recommendation; honest Technology Baseline Validation (Appendix B); configurable HTTP/HTTPS policy without silent downgrade; comprehensive Exception & Recovery Matrix; 24 Open Decisions. | Lacks Zero-Trust Application Registry, four-eyes approval, one-time WS ticket, RFC 8628 device pairing, MFA step-up, and build-time route auth scanning. Omits virtual queue, visitor PWA, notifications, ETA, feedback, emergency broadcast, hybrid edge mode, hardware specs, and CI/CD. Global Token v2.1 amendment lacks ad-hoc cross-area check-in and cross-area concurrency guard. |
| **Doc 3:** `Centralized Queue Management System - SRS_Gemini.pdf` | 12 pp. / v1.2 | Clean executive synthesis and cross-industry mapping (Hospital, Bank, Retail); aligns target stack (`Java 25`, `Spring Boot 4.2.0`, `PostgreSQL 18`, `Flyway`, `Angular 22`, `Keycloak`, `Gradle`, `Docker`); highlights PostgreSQL 18 `UUIDv7`, RLS, JSONB+GIN, monthly partitioning, and Java 25 Virtual Threads; preserves all core KCGMC workflows. | Too high-level for direct sprint execution. Uses **STOMP over WebSocket** (adds broker coupling and hinders lightweight/IoT display clients). Missing state transition rules, concurrency locking semantics, transactional outbox, security governance, DPDP compliance, WCAG accessibility, exception matrix, CI/CD, and formal acceptance criteria. |
| **Doc 4:** `SRS_-_Unified_Queue___Token_Management_Platform__QFlow__Cluade.pdf` | 42 pp. / v0.2 | **Gold-standard Security-First IEEE 29148 spec:** Application Registry & four-eyes approval, deny-by-default build-time route scanner, one-time WebSocket ticket (`POST /ws/ticket`), RFC 8628 Device Grant, MFA step-up, OWASP ASVS L2, DPDP 2023 + CERT-In 180-day logs, AES-256-GCM PII field encryption, CycloneDX SBOM. **Richest modern product scope:** Virtual queue, Visitor PWA, Notifications (DLT), ETA, Feedback, Emergency Broadcast, Surge/Overflow, Hybrid Edge (`DM-C`) with leased number blocks, `FOR UPDATE SKIP LOCKED`, Spring Modulith + ArchUnit, vendor-neutral hardware spec, 20 ACs. | Downgrades several KCGMC-mandated features (Group Calling, Custom Form Schema, Operator Chat, DOCX export, 7-Segment Gateway) to "Could" without an explicit KCGMC compliance profile. Single-level Token FSM in Appendix B (less clean than Doc 2's Journey+Stage split). Lacks Doc 1's explicit Cross-Area Concurrency Guard & `ACTIVE_IDLE` ad-hoc check-in. Hardcodes Jenkins without CI-agnostic gates; omits Doc 2's explicit HTTP/HTTPS air-gapped policy. |

### 2.2 Architectural Contradictions & Authoritative Resolutions

| # | Conflict Across Source Docs | Authoritative Resolution in Unified SRS v3.0 | Rationale for 10-Year Longevity & Security |
|---|---|---|---|
| **1** | **WebSocket Auth:** Doc 1 puts JWT in URL query string; Doc 3 uses STOMP headers; Doc 4 uses one-time ticket (`POST /ws/ticket`). | **Adopt Doc 4's One-Time Ticket (`POST /api/v1/ws/ticket`, 30s TTL, single-use)** over `wss://.../ws/v1`. Long-lived tokens in URLs are strictly **forbidden**. | Eliminates credential leakage in reverse-proxy, load-balancer, and browser history logs. |
| **2** | **WebSocket Framing:** Doc 3 specifies STOMP; Docs 1, 2, 4 specify raw JSON over RFC 6455. | **Adopt Raw JSON over RFC 6455 (`sub-protocol: qms.v1`)** with explicit `SUBSCRIBE`, `RESYNC(lastSeq)`, `STATE_SNAPSHOT`, `PING/PONG`. | Universally supported by browsers, Android TV, Raspberry Pi, ESP32, Python, and legacy gateways for 10+ years without STOMP broker lock-in. |
| **3** | **Atomic Token Counter:** Doc 1 uses Redis `INCR`; Docs 2 & 4 use PostgreSQL transactional counter rows. | **Adopt PostgreSQL 18 atomic counter table** (`INSERT ... ON CONFLICT DO UPDATE ... RETURNING`) in the same DB transaction as token creation, with `STRICT`, `BLOCK` (leased blocks), and `EDGE_LEASE` (`DM-C`) modes. | Redis is volatile/ephemeral; PostgreSQL guarantees ACID zero-duplicate uniqueness with composite DB unique constraints even across crashes. |
| **4** | **State Machine Model:** Docs 1 & 4 use a flat Token FSM; Doc 2 separates **Journey** from **Stage**. | **Adopt Doc 2's Two-Level Journey + Stage State Machine**, enhanced with Doc 1's **`ACTIVE_IDLE`** Journey state for reusable Global Tokens. | Cleanly handles multi-service, multi-counter, forward-back, partial completion, and cross-area roaming without corrupting stage metrics or history. |
| **5** | **Global Token Reuse Model:** Doc 2 assumes pre-configured journey stages; Doc 1 adds ad-hoc cross-area check-in + concurrency guard; Doc 4 adds tenant-wide roaming + security scopes (`token:read:global`). | **Unify all three:** Support both pre-configured multi-area journeys AND ad-hoc cross-area check-in (QR/Kiosk, Operator, API, Transfer), guarded by `allow_parallel_queues` conflict deferral and Doc 4's strict `token:*:global` scopes. | Covers both structured hospital/bank journeys and free-form campus/clinic roaming safely and securely. |
| **6** | **HTTP vs. HTTPS Policy:** Doc 4 mandates TLS everywhere; Docs 2 & 3 allow configurable HTTP/HTTPS. | **Production default is mandatory HTTPS/WSS (TLS 1.3).** Plain HTTP/WS is permitted **only** in local dev, isolated test, or an explicitly approved air-gapped LAN via startup profile; never silently downgrade, never send bearer tokens over untrusted HTTP. | Balances strict production security (OWASP ASVS L2) with realistic government/hospital air-gapped LAN constraints. |
| **7** | **KCGMC Niche Features:** Doc 4 marks Group Calling, Custom Forms, Operator Chat, DOCX Export, and 7-Segment Bridge as "Could"; Docs 1–3 treat them as core. | **Retain all as first-class configurable modules:** Custom Forms (`P1/M`), 7-Segment & 4x4 Call-Pad Bridge (`P2/M` when legacy hardware selected), Group Calling (`P2/S`), DOCX Export (`P3/S` alongside mandatory PDF/XLSX/CSV), Operator-Manager Chat (`P3/S` isolated from queue engine). | Guarantees 100% KCGMC RFP compliance without polluting the core queue engine for non-hospital tenants. |
| **8** | **Build & CI/CD Tooling:** Docs 2 & 3 specify Gradle; Doc 4 specifies Jenkins. | **Build tool: Gradle (Wrapper + pinned Java 25 toolchain + dependency verification).** **CI/CD:** Define mandatory 9-stage **CI-agnostic quality gates** (reference implementation: Declarative `Jenkinsfile`, portable to GitHub Actions / GitLab CI). | Prevents vendor/tool lock-in over a 10-year lifespan while supporting enterprise Jenkins environments immediately. |
| **9** | **Event Publishing Reliability:** Docs 1 & 3 publish directly to Redis/WS; Docs 2 & 4 mandate Transactional Outbox. | **Mandate Transactional Outbox** in PostgreSQL 18; outbox relay publishes to Valkey Pub/Sub (or DB fallback if Valkey is down) for WebSocket fan-out and Webhook dispatch. | Guarantees zero lost or phantom events even if Valkey or the WebSocket gateway restarts mid-transaction. |
| **10** | **Microservices vs. Modular Monolith:** Doc 1 shows microservice boxes; Docs 2 & 4 mandate Modular Monolith first. | **Mandate Hexagonal Modular Monolith (`Spring Modulith` + `ArchUnit`)** with a separate scalable deployment profile for `qms-realtime-gateway`. | Preserves ACID transactional boundaries for token/stage invariants while allowing independent WebSocket horizontal scaling and future extraction if needed. |

---

## 3. Scope, Domain-Neutral Hierarchy & Deployment Topologies

### 3.1 In-Scope & Out-of-Scope
**In Scope:**
- Zero-Trust Security Foundation: Keycloak OIDC/OAuth 2.0, Application Registry & four-eyes approval, per-request authorization, PostgreSQL RLS, immutable audit trail, secrets management.
- Multi-Tenant & Multi-Site Administration: Tenant, Site/Branch, Zone/Floor/Area, Optional Department, Service Catalog (hierarchical/nested), Journeys, Service Points (Counters/Rooms), Categories, Policies, Calendars, Ticket & Display Templates.
- Core Queue & Token Engine: Single/multi/nested services, multi-counter chains, internal services (Type 1 & Type 2), atomic numbering (`SERVICE`, `SITE`, `GLOBAL`), On-Demand Global Token & Cross-Area Roaming, priority + aging + appointment interleaving, group calling, transfer, forward-back, hold, skip/reinstate, overflow.
- Omnichannel Acquisition & Visitor UX: Touch Kiosk (with Info Mode & custom forms), Operator issuance, Virtual Queue (QR/Web PWA), Appointment Check-In, Host REST API, optional WhatsApp/SMS.
- Real-Time Distribution & Signage: Authenticated WebSocket gateway (`qms.v1`), Selective Master Displays, Counter Displays, Multilingual Audio/TTS, Digital Signage CMS, Emergency Broadcast Override.
- Supervision, Analytics & Governance: Operator Console (PC/thin-client/tablet + Doctor-Room Mode + 4x4 call pad), Manager Floor View, SLA Breach Alerts & Escalations, Operator-Manager Messaging, Central HQ Multi-Branch Console, Drill-down MIS Reports (PDF/XLSX/CSV/DOCX), Workforce Optimization, Post-Service Feedback.
- Edge & Operations: Signed Local Device Agent (ESC/POS 58mm/80mm raster printing, printer fault telemetry, 4x4 call pad & 7-segment bridges), Docker Compose (including offline air-gapped bundle), Kubernetes Helm chart, OpenTelemetry observability, automated backups/PITR.

**Out of Scope (Integrated via API, Not Built):**
- Core host domain logic: EMR/clinical records, banking ledger/KYC, hotel reservations, POS checkout/payments, student grading.
- Physical civil/electrical works, structured LAN cabling, physical kiosk fabrication, and hardware procurement (covered by vendor-neutral specs in Section 7.4).
- Third-party telecom fees (SMS/WhatsApp gateway billing, India DLT template registration — client-side dependency).

### 3.2 Domain-Neutral Vocabulary & 6-Tier Configurable Hierarchy

```text
Platform (Global)
 └── Tenant (Organization — strict isolation boundary)
      └── Site / Branch (Physical location, IANA timezone, operating calendar, business-day rollover)
           └── Zone / Floor / Area (Logical/physical grouping; optional for small sites)
                └── Department (Optional organizational grouping)
                     ├── Service Catalog (Hierarchical: Parent → Child → Grand-child) & Journey Templates
                     ├── Queue(s) & Service Point(s) (Counters, Consultant Rooms, Bays, Desks)
                     └── Display Group(s) & Registered Device(s) (Kiosks, Master TVs, Counter Displays, Call Pads)
```

| Abstract QMS Term | Hospital / OPD (KCGMC) | Banking & Finance | Supermarket / Retail | Hotel / Hospitality | College / University |
|---|---|---|---|---|---|
| **Tenant** | Hospital Network / KCGMC | Commercial Bank | Retail Chain | Hotel Group | University |
| **Site / Branch** | OPD Building / Campus | City Branch | Store Outlet | Resort / Property | Main Campus |
| **Zone / Area** | Ground Floor / Floor 1–4 / Lab | Retail Hall / Wealth Wing | Deli / Billing / Returns | Lobby / Spa / Dining | Admin Block / Exam Cell |
| **Service** | OPD → Cardiology → Consult | Deposits → Cash / Forex | Express / Bulk / Pickup | Check-In / Concierge | Admissions / Fees |
| **Service Point** | Reg Counter 1–14 / Room 1–82 | Teller 1–8 / Loan Desk | Lane 1–12 / Help Desk | Front Desk 1–4 | Window 1–6 |
| **Visitor** | Patient | Account Holder | Shopper | Guest | Student / Applicant |
| **Host System** | HMIS / Appointment Portal | Core Banking (CBS) / CRM | POS / Loyalty App | Hotel PMS | College ERP |

### 3.3 User Personas, Actors & RBAC Matrix

| Role (`Keycloak Role`) | Scope | Primary Interface | Core Responsibilities & Guardrails |
|---|---|---|---|
| `PLATFORM_ADMIN` | Global | Platform Console | Onboard tenants, set quotas/entitlements/feature flags (e.g., Global Token entitlement), platform health, controlled support access. **MFA + Step-Up mandatory.** |
| `TENANT_ADMIN` | Single Tenant (All Sites) | Admin Console (Angular 22) | Manage sites, zones, services, journeys, policies, devices, **Application Registry approvals**, central signage, comparative MIS, per-branch backup/restore, runtime Global Token toggling. **MFA + Step-Up mandatory.** |
| `SITE_MANAGER` | Assigned Site(s) | Manager Console | Real-time floor view, handle SLA breach alerts, boost priority, invoke idle counters, open/close/pause service points, trigger emergency broadcasts, message operators, site reports. |
| `OPERATOR` | Assigned Service Point(s) | Operator Console / Doctor-Room UI / 4x4 Call Pad | Call next, single-click Complete & Call Next, recall, start, hold, skip, out-of-turn call, transfer, forward-back, add remarks, log mandatory break reasons. |
| `ANALYST` / `AUDITOR` | Assigned Tenant/Site(s) | Reporting & Audit Portal | Read-only access to MIS reports, exports, token timelines, and immutable security/config audit logs. **Zero mutation rights.** |
| `VISITOR` | Own Token Only | Touch Kiosk / Mobile PWA / Public Display | Select service, obtain printed/digital token, browse Info Kiosk, track live position/ETA via signed QR link, cancel/delay once, submit feedback. |
| `API_CLIENT` | Registered Tenant/Site + Explicit Scopes | REST API v1 + Webhooks | Host apps (HMIS/CBS/PMS/ERP) creating tokens, pushing/checking-in appointments, querying queues, receiving signed webhooks. **Pending Admin Approval; no shared accounts.** |
| `DEVICE` | Bound Site/Zone + Narrow Scope | Kiosk / Display Web / Device Agent | Displays (subscribe-only), Kiosks (issue/print-only), Call Pads (operate bound service point only). Paired via RFC 8628; remotely revocable. |

### 3.4 Deployment Models (Identical OCI Container Images Across All)

| Model | Code | Description | Target Use Case |
|---|---|---|---|
| **Cloud Multi-Tenant SaaS** | `DM-A` | Shared Kubernetes/container cluster with PostgreSQL 18 RLS enforcing strict tenant isolation. | Commercial SaaS customers, multi-industry SMB & enterprise chains. |
| **On-Premise Single-Tenant / Closed LAN** | `DM-B` | Self-contained Docker Compose + signed **Offline Air-Gapped Bundle** on customer servers. Operates **100% inside a closed LAN with zero internet access** (self-hosted fonts/assets, offline Neural TTS container, local filesystem or SeaweedFS storage, local LAN NTP, allow-listed in-LAN HMIS webhooks). External SMS/WhatsApp/Cloud TTS gracefully disable. | **KCGMC & government hospitals**, defense, strict data-residency banks, closed-LAN campuses. |
| **Dedicated Tenant Cloud** | `DM-D` | Isolated application & database infrastructure per tenant running identical release artifacts. | Large regulated enterprises requiring physical DB separation. |
| **Hybrid Cloud + Edge Node** | `DM-C` | On-premise Edge Node per site keeps token issuance (via leased number blocks), queues, and local displays running during WAN outages; syncs to cloud HQ when restored. | Multi-branch hospitals/banks with unreliable WAN links (`P4 / Should`). |

---

## 4. System Architecture & 10-Year Longevity Engineering

### 4.1 Core Architectural Principles
1. **API-First Without Back Doors:** Every Angular frontend (`console-web`, `kiosk-web`, `display-web`, `visitor-web`) and Device Agent consumes the exact same versioned public REST API (`/api/v1`) and WebSocket protocol (`/ws/v1`) used by external integrators.
2. **Hexagonal Modular Monolith (`Spring Modulith` + `ArchUnit`):** Start with a single deployable backend core (`qms-core-api`) organized into strictly bounded domain modules (`security-registry`, `tenant-config`, `catalog-journey`, `token-engine`, `routing-policy`, `appointment`, `display-signage`, `device-fleet`, `notification`, `reporting-analytics`, `webhook-integration`, `audit-ledger`) verified at build time by `Spring Modulith` and `ArchUnit`. Deploy `qms-realtime-gateway` as an independently scalable profile of the same codebase for high WebSocket fan-out.
3. **Transactional Outbox & Projection Separation:** Every state mutation commits business rows, an immutable `token_event` ledger row, and an `outbox_event` row in **one PostgreSQL ACID transaction**. An asynchronous relay fans out events to Valkey Pub/Sub -> `qms-realtime-gateway` -> WebSockets and to the Webhook Dispatcher. **REST is the authority; WebSocket is a replaceable real-time projection.**
4. **Zero-Trust & Deny-by-Default:** Network perimeter grants zero trust. Every endpoint requires explicit authorization rules enforced by a build-time route scanner.
5. **Stateless Compute:** Application and WebSocket nodes hold zero durable state, enabling horizontal scaling and zero-downtime rolling/blue-green deployments.

### 4.2 High-Level Logical Architecture

```mermaid
flowchart TB
    subgraph External["External Host Systems & Visitors"]
        HMIS["Host Apps (HMIS / CBS / PMS / ERP)"]
        PWA["Visitor Mobile PWA (QR Track / Virtual Queue)"]
    end

    subgraph Site["Site / Branch Edge & Clients"]
        Kiosk["Touch Kiosk (Angular 22) + Local Device Agent"]
        Printer["58mm/80mm Thermal Printer (ESC/POS)"]
        Display["Master & Counter Displays (Angular 22 + Audio)"]
        Legacy["4x4 Call Pads & 7-Segment Displays (Optional Bridge)"]
        Console["Operator / Manager / HQ Consoles (Angular 22)"]
    end

    subgraph Ingress["Edge Ingress & IAM"]
        Proxy["Reverse Proxy / API Gateway (TLS 1.3, Rate Limit, CORS)"]
        KC["Keycloak (OIDC/OAuth2, PKCE, mTLS, RFC 8628, MFA)"]
    end

    subgraph Core["Centralized QMS Backend (Java 25 + Spring Boot 4.2 Modular Monolith)"]
        API["qms-core-api (Spring Modulith): App Registry, Tenant/Config, Token Engine, Journey, Scheduler, SLA, Reports, Audit"]
        Relay["Transactional Outbox Relay & Webhook Dispatcher"]
        WS["qms-realtime-gateway (WSS qms.v1, Ticket Auth, Snapshot/Resync)"]
    end

    subgraph Data["Data, Messaging & Observability"]
        PG[("PostgreSQL 18 Primary + Standby (BIGINT ID + public_id UUIDv7, RLS, Partitioned, Flyway)")]
        Valkey[("Valkey (BSD-3-Clause: Pub/Sub Fan-Out, Rate Limits, Ephemeral Cache)")]
        S3[("BlobStoragePort SPI (Local Volume / SeaweedFS Apache 2.0 / Standard S3)")]
        TTS["Audio Engine SPI (Offline Neural TTS Sidecar / Cloud TTS + Cache)"]
        Obs["Observability (OpenTelemetry, Prometheus, Grafana, Loki)"]
    end

    HMIS -->|REST HTTPS + OAuth2| Proxy
    PWA -->|HTTPS / WSS or SSE| Proxy
    Kiosk -->|REST HTTPS| Proxy
    Kiosk <-->|127.0.0.1 Tokenized| Printer
    Legacy <-->|USB / RS-485 / IP| Kiosk
    Console -->|REST HTTPS + WSS| Proxy
    Display -->|WSS qms.v1 + REST Snapshot| Proxy

    Proxy --> API
    Proxy --> WS
    Proxy <--> KC
    API <--> KC
    WS <--> KC

    API --> PG
    Relay --> PG
    Relay -->|Pub/Sub| Valkey
    Relay -->|Signed HMAC Webhooks| HMIS
    WS <--> Valkey
    WS -->|Snapshot Read| PG
    API --> S3
    API --> TTS
    TTS --> S3
    API --> Obs
    WS --> Obs
```

### 4.3 Technology Stack Baseline & Phase 0 Validation Matrix

| Layer | Mandated Baseline | Architectural Rationale & Phase 0 Validation Gate |
|---|---|---|
| **Runtime** | **Java 25 (LTS)** | Virtual Threads (Project Loom) for high-concurrency REST/WS I/O, Records, Sealed Types & Pattern Matching for closed state machines. Pin distribution (e.g., Eclipse Temurin) & patch cadence. |
| **Backend** | **Spring Boot 4.2.0** | Spring Framework 7 / Jakarta EE 11, Spring Modulith, Spring Security OAuth2 Resource Server, Spring WebSocket (RFC 6455), Spring Data JPA + `JdbcClient`/jOOQ on hot queue paths, `springdoc-openapi`, Micrometer + OpenTelemetry. **Phase 0 Gate:** Validate exact Spring Boot 4.2.x GA & third-party plugin compatibility matrix. |
| **Frontend** | **Angular 22** | Monorepo (`console-web`, `display-web`, `kiosk-web`, `visitor-web`, shared design system); standalone components, Signals, zoneless change detection, strict TypeScript, ICU i18n, PWA Service Worker, OpenAPI-generated client. **Phase 0 Gate:** Pin Node.js & TypeScript versions. |
| **Database** | **PostgreSQL 18 + Flyway** | `id BIGINT GENERATED ALWAYS AS IDENTITY` PKs on all tables + native `uuidv7()` `public_id` on externally exposed entities, Row-Level Security (RLS), `SELECT ... FOR UPDATE SKIP LOCKED`, JSONB+GIN, declarative monthly range partitioning, streaming replication + PITR. **Phase 0 Gate:** Confirm Flyway edition compatibility with PostgreSQL 18. |
| **IAM** | **Keycloak (Current Stable)** | OIDC/OAuth 2.0, Authorization Code + PKCE, Client Credentials (`private_key_jwt`/mTLS), Device Auth Grant (RFC 8628), MFA + step-up, Organizations/realms, LDAP/AD/SAML federation. Realm-as-code. |
| **Messaging / Cache** | **Valkey (BSD-3-Clause)** | Linux Foundation open-source, 100% Redis-protocol compatible Pub/Sub fan-out, distributed rate limiting, and short-lived caches (avoids Redis RSALv2/SSPL license restrictions). **Never source of truth** (graceful DB fallback if unavailable). |
| **Object / Media Storage** | **`BlobStoragePort` SPI (Local Volume / SeaweedFS Apache 2.0 / Standard S3)** | Stores signage media, cached Neural TTS audio clips, async report exports, and cold Parquet archives. **MinIO is explicitly excluded** (community edition archived & commercial AIStor license required). Default for closed-LAN `DM-B`: `LocalFilesystemStorageAdapter` (zero extra container). Default for HA on-prem: **SeaweedFS (`Apache 2.0`)**. Strict standard S3 API ensures zero-code migration to **RustFS**, **Silo**, **licensed MinIO AIStor**, **Ceph**, or **AWS S3 / GCS / R2** via bucket sync + env var switch. |
| **Neural TTS / Audio** | **Audio Engine SPI (Piper / Indic-TTS Offline + Cloud TTS)** | Self-hosted open-source CPU-friendly Neural TTS container (`MIT`/`Apache 2.0`, 100% offline for closed-LAN `DM-B`) OR pluggable Cloud TTS adapters (Google/Azure/Polly/Bhashini) with permanent content-hashed audio caching. |
| **Build & Packaging** | **Gradle + Docker (OCI)** | Gradle Wrapper with pinned JDK 25 toolchain & dependency verification; multi-stage, non-root, minimal JRE OCI images; Docker Compose (online + offline bundle) & Kubernetes Helm chart. |

### 4.4 10-Year Longevity & Anti-Obsolescence Engineering (2026–2036)
To guarantee that this QMS remains secure, maintainable, and fast across a **10-year operational lifespan**:
1. **Strict Hexagonal Ports & SPIs:** External concerns—**Object Storage (`BlobStoragePort`)**, Notification providers (SMS/WhatsApp/Email/Push), **Neural TTS / Audio engines (`AudioEnginePort`)**, Routing strategies, Hardware adapters (ESC/POS, 7-segment, call pads), and Identity claims—SHALL be isolated behind clean Java Service Provider Interfaces (SPIs). Swapping a storage backend (e.g., Local Volume -> SeaweedFS -> Silo / licensed MinIO / AWS S3), TTS provider, or hardware generation requires zero core domain rewrites.
2. **10-Year Permissive License Hygiene & LTS Upgrade Policy:** The default shipping stack SHALL use **100% commercially safe, permissive open-source licenses** (Apache 2.0, MIT, BSD-3-Clause, PostgreSQL License, GPLv2+CE) with **zero proprietary or AGPLv3 runtime dependencies** in the default bundle (MinIO replaced by Local Volume / SeaweedFS Apache 2.0; Redis replaced by Valkey BSD-3-Clause). Architecture SHALL track Java LTS releases (25 -> 29 -> 33), PostgreSQL major releases (18 -> 20 -> 22), Spring Boot minor/major lines, and Angular releases on a documented semi-annual upgrade cadence.
3. **Open Standards Only:** Every external contract uses durable open standards: OpenAPI 3.1, RFC 6455 WebSocket, RFC 9457 Problem Details, OAuth 2.0 / OIDC / RFC 8628, W3C `traceparent`, OpenTelemetry, ICU MessageFormat, and standard SQL.
4. **10-Year Database Growth Immunity:** Transactional tables (`token_journeys`, `token_stages`, `token_events`, `audit_logs`, `webhook_deliveries`) SHALL be declaratively range-partitioned by month from Day 1. Automated jobs pre-create partitions 3 months ahead and detach/archive partitions older than the tenant retention window (default 24–36 months) to cold S3/Parquet storage, ensuring Day-3,650 query latency equals Day-1 latency.
5. **Backward-Compatible Evolution:** All database migrations follow **Expand-and-Contract** (zero-downtime rolling upgrades). REST APIs and WebSocket/Webhook event envelopes carry explicit schema versions; additive changes are non-breaking; breaking changes require a new major version with a minimum 12-month deprecation window.
6. **Hardware Independence:** Zero proprietary cabling (no VGA/SVGA, no 4-wire copper buses). Any display with a Chromium-compatible browser (Smart TV, Android TV box, Raspberry Pi, Mini-PC) is a first-class display over standard IP/Ethernet/PoE/Wi-Fi.

### 4.5 Multi-Tenancy & Strict Data Isolation
- **Shared Schema + PostgreSQL RLS (Default for `DM-A`):** Every tenant-owned table includes a non-null `tenant_id` column and composite foreign keys where applicable. On every authenticated request, the backend extracts `tenant_id` solely from the verified JWT/Application Registry context (never from a client header or path override) and executes `SET LOCAL app.tenant_id = '<uuid>'` within the database transaction. PostgreSQL RLS policies enforce `tenant_id = current_setting('app.tenant_id')::bigint` as defense-in-depth.
- **Dedicated DB / Instance (`DM-B` / `DM-D`):** Identical codebase and Flyway migrations deployable per tenant for government/regulated data residency.
- **Channel & Cache Isolation:** All WebSocket channel names, Valkey Pub/Sub topics, cache keys, and `BlobStoragePort` relative object keys (`tenants/{tenantId}/...`) SHALL be strictly tenant-prefixed. Cross-tenant access is verified impossible by automated adversarial tests in CI (`AC-10`).

---

## 5. Domain Model, Two-Level Lifecycle & Queue Orchestration Engine

### 5.1 Core Entity-Relationship Model

```mermaid
erDiagram
    TENANT ||--o{ SITE : owns
    TENANT ||--o{ API_CLIENT : registers
    TENANT ||--o{ VISITOR_CATEGORY : defines
    SITE ||--o{ ZONE : contains
    SITE ||--o{ SERVICE : offers
    SITE ||--o{ DISPLAY_GROUP : configures
    SITE ||--o{ DEVICE : pairs
    ZONE ||--o{ SERVICE_POINT : houses
    SERVICE ||--o{ SERVICE : "parent/child"
    SERVICE }o--o{ SERVICE_POINT : "mapped (M:N)"
    DISPLAY_GROUP }o--o{ SERVICE_POINT : "subscribes (M:N)"
    SITE ||--o{ TOKEN_JOURNEY : issues
    VISITOR_CATEGORY ||--o{ TOKEN_JOURNEY : classifies
    TOKEN_JOURNEY ||--|{ TOKEN_STAGE : "contains 1..N"
    TOKEN_JOURNEY ||--o{ TOKEN_REMARK : carries
    TOKEN_JOURNEY ||--o{ TOKEN_EVENT : "appends immutable"
    SERVICE ||--o{ TOKEN_STAGE : queues
    SERVICE_POINT ||--o{ TOKEN_STAGE : serves
    SERVICE_POINT ||--o{ OPERATOR_SESSION : runs
    OPERATOR_SESSION ||--o{ OPERATOR_BREAK : logs
    SITE ||--o{ APPOINTMENT : projects
    APPOINTMENT ||--o| TOKEN_JOURNEY : "checks-in to"
```

**Core Entities Summary:**
- **`tenant`**: `id` (`BIGINT IDENTITY`), `public_id` (`UUIDv7`), `name`, `terminology_overrides` (JSONB), `default_locale`, `supported_locales`, `global_token_entitled` (Platform Admin flag), `global_token_policy` (JSONB), `retention_policy` (JSONB), `status`.
- **`site`**: `site_id`, `tenant_id`, `code`, `name`, `iana_timezone` (e.g., `Asia/Kolkata`), `business_day_rollover_time`, `operating_calendar` (JSONB), `scheduling_policy_version_id`, `global_token_policy` (JSONB override), `group_calling_config` (JSONB).
- **`zone`**: `zone_id`, `site_id`, `floor_no`, `name_i18n`, `accepts_global_tokens` (boolean), `directions_text_i18n`.
- **`service`**: `service_id`, `parent_service_id`, `site_id`, `code`, `names_i18n`, `token_prefix`, `token_format`, `sla_wait_sec`, `sla_service_sec`, `is_internal_hidden_operator` (Type 1), `is_internal_hidden_display` (Type 2), `workflow_type` (`SINGLE` | `MULTI_COUNTER`), `custom_form_schema` (JSONB), `daily_capacity_cap`, `is_active`.
- **`service_point` (Counter / Room)**: `service_point_id`, `zone_id`, `code`, `display_name_i18n`, `hardware_type` (`PC_BROWSER` | `TABLET_PWA` | `CALL_PAD_4X4` | `VIRTUAL`), `external_resource_id` (e.g., Consultant ID), `roster_schedule` (JSONB), `status` (`ACTIVE` | `IDLE` | `PAUSED` | `OFFLINE`), `current_operator_id`, `current_stage_id`.
- **`numbering_counter`**: `tenant_id`, `scope` (`SERVICE` | `SITE` | `GLOBAL`), `scope_ref`, `period_key` (e.g., `2026-12-14`), `last_value`, `counter_mode` (`STRICT` | `BLOCK`), `version`.
- **`token_journey`**: `id` (`BIGINT IDENTITY`), `public_id` (`UUIDv7`), `tenant_id` (`BIGINT`), `origin_site_id`, `current_site_id`, `business_date`, `token_number` (visible short number), `base_number`, `group_subscript`, `number_scope` (`SERVICE` | `SITE` | `GLOBAL`), `is_roaming` (boolean), `category_id`, `source_channel`, `external_ref` (opaque host ID), `appointment_id`, `preferred_language`, `display_label` (PII-minimized), `contact_encrypted` (AES-256-GCM optional), `custom_data` (JSONB), `journey_status`, `policy_version_id`, `issued_at`, `expires_at`, `closed_at`, `version`.
- **`token_stage` (Queue Work Item)**: `id` (`BIGINT IDENTITY`), `public_id` (`UUIDv7`), `journey_id` (`BIGINT`), `sequence_order`, `site_id`, `zone_id`, `service_id`, `queue_id`, `enqueue_source` (`INITIAL_ISSUE` | `AUTO_ADVANCE` | `CROSS_AREA_CHECKIN` | `OPERATOR_TRANSFER` | `FORWARD_BACK`), `assigned_service_point_id`, `return_to_service_point_id`, `priority_score`, `stage_status`, `recall_count`, `enqueued_at`, `called_at`, `serving_started_at`, `completed_at`, `wait_breached`, `service_breached`, `attempt_no`, `version`.
- **`token_remark`**: `remark_id`, `journey_id`, `stage_id`, `service_point_id`, `operator_id`, `remark_text`, `created_at` (immutable).
- **`token_event`** & **`audit_log`** (append-only, monthly range-partitioned) and **`outbox_event`** (transactional relay queue).

### 5.2 Two-Level State Machine: Journey vs. Stage Lifecycle

To eliminate state ambiguity in multi-service, forward-back, and cross-area Global Token workflows, **Journey Status** is tracked separately from **Stage Status**:

```mermaid
stateDiagram-v2
    direction LR
    state "Stage Lifecycle (Individual Queue Work Item)" as Stage {
        [*] --> CREATED
        CREATED --> WAITING : Eligible / Enqueued
        WAITING --> CALLED : Atomic Call-Next / Specific Call
        WAITING --> CANCELLED : Cancel
        WAITING --> EXPIRED : EOD / TTL
        CALLED --> SERVING : Start Service
        CALLED --> WAITING : Recall (below limit)
        CALLED --> SKIPPED : No-Show / Timeout
        CALLED --> ON_HOLD : Temporarily Away
        SERVING --> COMPLETED : Complete Stage
        SERVING --> ON_HOLD : Temporarily Away
        SERVING --> TRANSFERRED : Transfer to Target Service
        SERVING --> FORWARDED : Forward-Back (saves origin)
        ON_HOLD --> WAITING : Return by Policy
        ON_HOLD --> CANCELLED : Cancel
        SKIPPED --> WAITING : Reinstate (within window)
        SKIPPED --> NO_SHOW : Window Expired
        TRANSFERRED --> [*]
        FORWARDED --> [*]
        COMPLETED --> [*]
        NO_SHOW --> [*]
        CANCELLED --> [*]
        EXPIRED --> [*]
    }
```

```mermaid
stateDiagram-v2
    direction LR
    state "Journey Lifecycle (Overall Visitor Token)" as Journey {
        [*] --> OPEN : Issued (1+ stages pending)
        OPEN --> IN_PROGRESS : First Stage CALLED/SERVING
        IN_PROGRESS --> ACTIVE_IDLE : Stage Done & Roaming/Global Reusable
        ACTIVE_IDLE --> IN_PROGRESS : Cross-Area Check-In / New Stage Enqueued
        IN_PROGRESS --> COMPLETED : All Required Stages Done (Standard)
        ACTIVE_IDLE --> COMPLETED : Explicit Checkout / Close
        ACTIVE_IDLE --> EXPIRED : EOD / Validity Window Elapsed
        IN_PROGRESS --> PARTIALLY_COMPLETED : Some Done, Remaining Expired/Cancelled
        OPEN --> CANCELLED : Cancelled Before Service
        OPEN --> EXPIRED : EOD / TTL
    }
```

**Mandatory Lifecycle Invariants:**
1. A `token_stage` SHALL NEVER be reserved (`CALLED` or `SERVING`) by two service points simultaneously.
2. All transitions execute inside a single PostgreSQL transaction using row locking / optimistic locking (`version`) and append an immutable `token_event` record (actor, timestamp from DB clock in UTC, reason code, correlation ID, before/after state).
3. Re-queuing or recalling a skipped/held stage creates a new queue-entry attempt (`attempt_no + 1`) without erasing prior wait/call timings.
4. **Metric Separation:** Waiting time (`enqueued_at` to `called_at`), active service time (`serving_started_at` to `completed_at`, optionally excluding `ON_HOLD` per tenant policy), inter-area transition latency, and total door-to-door dwell time SHALL be recorded and reported separately.

### 5.3 Queue Consistency & Atomic Concurrency Rules
- **Atomic Token Numbering:** Generated strictly inside the issuance DB transaction via `INSERT INTO numbering_counter ... ON CONFLICT (tenant_id, scope, scope_ref, period_key) DO UPDATE SET last_value = numbering_counter.last_value + 1 RETURNING last_value`, backed by composite unique indexes: `(tenant_id, period_key, token_number)` for `GLOBAL` scope and `(site_id, period_key, token_number)` for `SITE`/`SERVICE` scopes.
  - **`STRICT` mode (Default):** Strictly sequential, collision-free numbers.
  - **`BLOCK` mode (Optional `Should` for ultra-high throughput):** Application nodes lease atomic number blocks (e.g., 100 numbers) from PostgreSQL to eliminate hot-row contention while preserving uniqueness.
  - **`EDGE_LEASE` mode (`DM-C`):** On-premise Edge Nodes pre-lease disjoint number ranges from the central counter so global uniqueness survives WAN outages.
- **Atomic Call-Next Reservation:** `SELECT ... FROM token_stages WHERE ... ORDER BY effective_priority_score DESC, enqueued_at ASC FOR UPDATE SKIP LOCKED LIMIT 1`. Guarantees two concurrent operators calling next on the same queue can never claim the same stage.
- **Idempotency:** All mutating `POST` endpoints accept `Idempotency-Key`; duplicate retries within the retention window (24h) return the exact original response without allocating a second token or double-transitioning a stage.
- **Authoritative Clock:** All instants are persisted in UTC from the database clock; site `business_date` is derived using the site's IANA timezone and configurable rollover time (e.g., `00:00` or `04:00` for 24x7 hospitals).

### 5.4 Scheduling, Priority & Fairness Engine
- **Deterministic Effective Priority Formula (configurable per site/service, versioned):**
  $$\text{EffectiveScore} = W_{\text{cat}} \cdot \text{CategoryWeight} + W_{\text{mgr}} \cdot \text{ManagerBoost} + W_{\text{emg}} \cdot \text{EmergencyFlag} + W_{\text{apt}} \cdot \text{AppointmentBonus} + \left\lfloor \frac{\text{WaitedSeconds}}{\text{AgingIntervalSec}} \right\rfloor \cdot W_{\text{age}}$$
- **Starvation Prevention (Aging):** Lower-priority waiting stages automatically accrue aging points over time so general visitors are never starved by continuous priority arrivals.
- **Appointment Interleaving:** Configurable per service/site: strict time-slot priority, or ratio-based interleaving (e.g., 2 appointments : 1 walk-in) within configurable early/late grace windows.
- **Counter Eligibility Filter:** Only `ACTIVE` (non-paused, non-offline, within operating schedule) service points mapped to the stage's service are eligible. Resource-bound stages (e.g., specific Consultant ID) route strictly to the bound room unless manager-overridden.
- **Policy Versioning:** Policy changes apply to newly created stages/journeys and never silently reorder or renumber in-flight stages unless an authorized manager triggers explicit re-evaluation.
- **Pluggable Routing SPI:** Default strategy is `Priority + FIFO + Aging`; optional policy modules (Weighted Fair Queuing, Least-Loaded, Skill-Based, Conditional DAG branching) plug in via SPI without modifying core engine code.

---

## 6. Functional Requirements Specification

### 6.1 Security, Application Registry & Zero-Trust Authorization (`FR-SEC`) — *`P0` Mandatory Foundation*

| ID | Pri | Tier | Requirement |
|---|---|---|---|
| **FR-SEC-001** | M | P0 | **Application Registry:** Every consuming application (HMIS, CBS, PMS, LIMS, ERP, mobile app, script, kiosk, display) SHALL be registered as a client with owner, contact, tenant, environment, allowed sites, allowed scopes, optional IP allow-list, expiry date, and lifecycle status (`PENDING`, `ACTIVE`, `SUSPENDED`, `REVOKED`). |
| **FR-SEC-002** | M | P0 | **Approval & Four-Eyes Governance:** New clients start in `PENDING` with zero access. A `TENANT_ADMIN` approves and assigns scopes. High-risk scopes (`config:admin`, `report:export`, `pii:read`, `token:issue:global`) SHALL require a second approver (four-eyes). One client per application per environment; shared integration accounts are forbidden. |
| **FR-SEC-003** | M | P0 | **Class-Based Credentials:** Server apps SHALL use OAuth 2.0 Client Credentials with `private_key_jwt` or mTLS (client secret permitted only as documented minimum fallback); browser apps use Auth Code + PKCE; devices use OAuth 2.0 Device Auth Grant (RFC 8628); visitors use signed short-lived visitor tokens. API keys in URLs are strictly forbidden. |
| **FR-SEC-004** | M | P0 | **Credential Lifecycle & Fast Revocation:** Access tokens SHALL live <= 10 minutes (configurable); refresh tokens rotate on use; client secrets expire <= 90 days with overlap rotation, shown once, stored hashed. Revoking a client or device SHALL terminate API access and close active WebSocket connections within **10 seconds**. |
| **FR-SEC-005** | M | P0 | **Per-Request Validation:** Every REST request and WebSocket connection SHALL validate JWT signature, issuer, audience (`qms-api`), `exp`, `nbf`, client status `ACTIVE`, `tenant_id` claim, and required scopes. Return `401` (unauthenticated) or `403` (unauthorized); log both. |
| **FR-SEC-006** | M | P0 | **Three-Layer Authorization:** Server-side authorization SHALL verify: (1) token scope permits the operation, (2) client's tenant/site/zone grant covers the target resource, and (3) for human users, role and active service-point assignment permit the action. Tampering with resource IDs SHALL NEVER cross tenant boundaries. |
| **FR-SEC-007** | M | P0 | **Deny-by-Default Build Gate:** No endpoint without an explicit authorization rule SHALL be served. A CI build-time route scanner SHALL list all routes and fail the pipeline if any route lacks an explicit security annotation/rule (`AC-14`). |
| **FR-SEC-008** | S | P0 | **Sender-Constrained Tokens:** Support mTLS-bound or DPoP access tokens for high-security server integrations so stolen tokens cannot be replayed from another host. |
| **FR-SEC-009** | M | P0 | **Rate Limiting & Anomaly Suspension:** Enforce per-client rate limits, quotas, and optional IP allow-lists; return `429` with `Retry-After`; auto-suspend and alert on anomalies (bursts, repeated 401/403, unexpected networks). |
| **FR-SEC-010** | M | P0 | **Signed Outbound Webhooks:** Sign every webhook delivery with per-subscription HMAC-SHA256 + timestamp (5-minute anti-replay window); optionally support OAuth2 bearer or mTLS toward receiver. |
| **FR-SEC-011** | M | P0 | **Inbound Host Parity:** Calls from host systems (e.g., HMIS appointment push) SHALL use the exact same registry, approval, and per-request validation as all other clients. |
| **FR-SEC-012** | M | P0 | **Minimal Public Surface:** Only these endpoints MAY be unauthenticated: minimal health probe (`/health/live`), visitor virtual-queue join/tracking (rotating QR secret + rate limits + bot protection), and OpenAPI docs in non-production. Inventory reviewed every release. |
| **FR-SEC-013** | M | P0 | **Narrow Device Scopes:** Displays = subscribe-only; Kiosks = issue/print-only; Call Pads = operate bound service point only. Devices are bound to site/zone and remotely revocable. |
| **FR-SEC-014** | M | P0 | **Security Audit & SIEM Export:** Tamper-evident audit of every auth failure, authz denial, client approval, scope change, secret rotation, and suspension (actor, client, IP, resource, decision, trace ID) with SIEM export. |
| **FR-SEC-015** | M | P0 | **Applications Console & Recertification:** Admin UI listing all registered clients, scopes, last-used, expiry, and owner with revoke/rotate actions. Quarterly access recertification; auto-suspend clients inactive for 90 days. |
| **FR-SEC-016** | S | P0 | **Isolated Sandbox Tenant:** Dedicated sandbox tenant with separate credentials; production credentials never work in sandbox and vice versa. |
| **FR-SEC-017** | M | P0 | **MFA & Step-Up Auth:** `PLATFORM_ADMIN` and `TENANT_ADMIN` roles SHALL require MFA, plus recent re-authentication (step-up) for privileged actions (approving clients, changing scopes, toggling Global Token Mode, exporting data). |
| **FR-SEC-018** | M | P0 | **Strict Boundary Validation:** Schema-validate all API payloads, reject unknown fields on mutating calls, enforce payload size limits, and sanitize inputs. |

### 6.2 Multi-Tenant, Site, Hierarchy & Dynamic Configuration (`FR-CFG`)

| ID | Pri | Tier | Requirement |
|---|---|---|---|
| **FR-CFG-001** | M | P1 | Define Tenants, Sites/Branches, Zones/Floors/Areas, and optional Departments; each site has IANA timezone, locale set, working calendar (hours, breaks, holidays), and business-day rollover time. |
| **FR-CFG-002** | M | P1 | Define Service Points (counters/rooms) with label, hardware type, zone, supported services, and operating timings; add, remove, or modify on the fly without service restarts. |
| **FR-CFG-003** | M | P1 | Configure Visitor Categories with priority weight, SLA multiplier, localized name, and icon (KCGMC seed: General, Ladies, Hospital Staff, Senior Citizen/Differently-Abled, Pre-Booked Appointment). |
| **FR-CFG-004** | M | P2 | Configure Ticket Print Templates per language and kiosk group (logo, header/footer, token number, waiting count, ETA, promotional text, QR code, font sizes) with live preview. |
| **FR-CFG-005** | M | P2 | Configure Kiosk UI themes (services shown, ordering, icons, colors, fonts, languages, layout) and configurable UI terminology overrides per tenant (e.g., *Patient/OPD/Room* vs. *Customer/Teller*). |
| **FR-CFG-006** | M | P2 | **Per-TDU Screen Layout Templates & Live Preview:** `TENANT_ADMIN` and `SITE_MANAGER` (`OPERATOR` read-only) SHALL configure per-Display Unit layout presets (`FULL_TOKEN_GRID`, `SPLIT_LEFT_TOKENS_RIGHT_VIDEO`, `SPLIT_TOP_NOW_CALLING_BOTTOM_GRID`, `PORTRAIT_VERTICAL`), configurable split ratios (`70/30`, `65/35`, `60/40`, `50/50`), landscape (16:9) / portrait (9:16) orientation, branding (logo, header, WCAG high-contrast themes, font scale with minimum legibility guardrails), ticker visibility, and live 16:9 / 9:16 TV preview in `console-web` before publishing via `CONFIG_UPDATED`. |
| **FR-CFG-007** | M | P1 | Dynamically tune scheduling algorithm parameters per site/zone (FIFO, priority weights, appointment-to-walk-in interleave ratio, aging interval, no-show limits, group-calling windows) with versioning and one-click rollback. |
| **FR-CFG-008** | M | P1 | Every configuration change SHALL be versioned, audited, and propagated live to affected kiosks/displays/consoles via `CONFIG_UPDATED` WebSocket event without restart. Active tokens retain creation policy unless explicitly migrated. |
| **FR-CFG-009** | S | P3 | Export/import site configuration as JSON and clone sites as templates for rapid multi-branch onboarding. |
| **FR-CFG-010** | M | P1 | Configure JSON-Schema custom forms per service to collect domain-specific metadata at token issuance (e.g., UHID, Phone, Age, Reference No., Visit Type), validated and stored in `custom_data` JSONB. |
| **FR-CFG-011** | M | P1 | **Service-Provider Licensing & Metering (`DEC-02`):** `PLATFORM_ADMIN` controls tenant onboarding, signed entitlements (`maxSites`, `maxActiveServicePoints`, `enabledFeatures` such as Global Token/Neural TTS/Signage, `validUntil` with soft grace renewal banner so live queues never abruptly halt), and API rate limits. Enforced via cryptographically signed offline Ed25519/RSA license file (`DM-B`) or SaaS plan (`DM-A`). |

### 6.3 Service Catalogue, Internal Services & Multi-Stage Journeys (`FR-SVC`)

| ID | Pri | Tier | Requirement |
|---|---|---|---|
| **FR-SVC-001** | M | P1 | Support arbitrarily nested hierarchical services (`Parent -> Child -> Grand-child`, e.g., `OPD -> Orthopedics -> Dr. Sharma`) with stable IDs, localized names, expected duration, benchmark wait time, and benchmark service time. |
| **FR-SVC-002** | M | P1 | Support single-service and multi-service selection in one issuance request, automatically creating deterministic sequential stages in a Journey. |
| **FR-SVC-003** | M | P1 | Support Multi-Counter Chained Services (ordered stages e.g., `Registration -> Vitals -> Consultant`); completing Stage $N$ automatically enqueues Stage $N+1$ without issuing a new ticket. Works standalone or combined with multi-service selection. |
| **FR-SVC-004** | S | P3 | Support optional/conditional journey steps (branched workflows) behind explicit policy guardrails, satisfied by any eligible service point in a service group. |
| **FR-SVC-005** | S | P4 | Provide a Visual Journey Designer in the Admin Console for configuring multi-step flows. |
| **FR-SVC-006** | M | P1 | **Internal Services (Two Independent Flags):** (a) **Type 1 (`is_internal_hidden_operator`)**: hidden from kiosk and operator selection lists, reachable only via system transfer/routing/API; (b) **Type 2 (`is_internal_hidden_display`)**: associated service points are suppressed from public Master Displays (e.g., back-office/sensitive rooms). |
| **FR-SVC-007** | M | P1 | Activate/deactivate services dynamically per site and per service point; inactive services immediately disappear from kiosks and are rejected by REST API (`422`). |
| **FR-SVC-008** | M | P1 | Many-to-many mapping of services to service points with configurable preference order. |
| **FR-SVC-009** | S | P3 | Bind a service point to an external resource ID (e.g., HMIS Consultant ID) with a roster so consultant rooms open/close automatically per roster. |

### 6.4 Token Issuance, Kiosk, Custom Forms & Group Calling (`FR-TKN`)

| ID | Pri | Tier | Requirement |
|---|---|---|---|
| **FR-TKN-001** | M | P1 | Generate strictly unique token numbers per configured scope (`SERVICE`, `SITE`, `GLOBAL`) and period with configurable alphanumeric formats/prefixes (e.g., `001`, `OPD-A012`, `G-0001`). |
| **FR-TKN-002** | M | P1 | Support issuance channels: `KIOSK`, `OPERATOR`, `API`, `APPOINTMENT` (`P1/P2`), `WEB`/`MOBILE` (`P4`), and `WHATSAPP`/`SMS` (`P4`). |
| **FR-TKN-003** | M | P2 | Kiosk touch issuance: language selection, visitor category, single/multi/nested services, and optional service custom form in <= 4 screens. |
| **FR-TKN-004** | M | P2 | Print physical tickets in the visitor's chosen language via raster image rendering (ensuring accurate Devanagari/Hindi and Indian regional scripts on 58mm/80mm thermal printers) showing token, service, date/time, waiting count, ETA, promotional text, and signed QR tracking URL. |
| **FR-TKN-005** | M | P2 | Operators at reception/registration desks SHALL be able to issue tokens on behalf of visitors. |
| **FR-TKN-006** | M | P1 | Idempotent REST issuance accepting `externalRef`, category, services, language, priority hint, optional contact (with consent), and JSONB `customData`. |
| **FR-TKN-007** | M | P1 | Simultaneous multi-kiosk issuance (reference: 5 kiosks; design target: 50+ per site) with zero duplicate numbers and zero lock contention failures. |
| **FR-TKN-008** | M | P2 | Idle kiosks display admin-editable promotional and compliance screens/media (attract mode). |
| **FR-TKN-009** | M | P2 | **Built-In Information Kiosk:** Localized, admin-editable info mode allowing visitors to browse service descriptions, required documents, floor directories, and institutional schemes without issuing a token. |
| **FR-TKN-010** | M | P1 | Enforce operating hours and daily queue capacity caps; display clear closed/queue-full guidance with alternatives. |
| **FR-TKN-011** | S | P2 | Support token cancellation by operator/manager (with mandatory reason) or by visitor (via signed tracking link). |
| **FR-TKN-012** | S | P2 | Lost-ticket recovery: authorized operator/kiosk lookup by mobile, QR, or `externalRef` and ticket reprint. |
| **FR-TKN-013** | S | P2 | **Rush-Hour Group Calling:** Configurable per site and rush-hour window; issues 2, 3, or 4 linked sub-tokens sharing a base number with distinct subscripts (`104-A`, `104-B`, `104-C`) called together and served sequentially with independently auditable stage outcomes. |
| **FR-TKN-014** | C | P4 | Touch-free handoff: visitor scans a dynamic kiosk QR to complete selection and receive a digital token on their phone. |

### 6.5 On-Demand Global Token Generation & Cross-Area Roaming (`FR-GLB`)

> *Synthesizes the strongest capabilities of all 4 source SRS documents: runtime toggle (`OFF` by default), atomic PostgreSQL numbering, 4 cross-area check-in channels, concurrency guard, `ACTIVE_IDLE` reuse, effective-time continuity, and strict security scopes.*

| ID | Pri | Tier | Requirement |
|---|---|---|---|
| **FR-GLB-001** | M | P1 | **On-Demand Runtime Toggle & Mid-Day Change Guard (`DEC-05`):** Default `OFF`. Configurable by `PLATFORM_ADMIN` (tenant entitlement + full control), `TENANT_ADMIN` (tenant/site), and `SITE_MANAGER` (assigned site only, once tenant-entitled) with MFA step-up + mandatory reason + audit (optional four-eyes). **Mid-Day Guard:** If the target site has any active (non-terminal) tokens, immediate mid-day toggling SHALL be blocked (`409 ACTIVE_TOKENS_PRESENT`) and auto-scheduled for the **next business-day rollover**; when zero active tokens exist, changes apply immediately. Emergency break-glass immediate toggle is restricted to `PLATFORM_ADMIN` / `TENANT_ADMIN` only with MFA + written justification. |
| **FR-GLB-002** | M | P1 | **Graceful Effective-Time Continuity & Mixed Mode:** Toggling Global Token Mode applies ONLY to journeys created after the effective time. In-flight journeys retain their original numbers and policies (never silently renumbered). Switching OFF and ON again continues existing period counters with zero duplicates. When `allow_mixed_mode: true`, Global Tokens and Service/Site-Scoped Tokens coexist seamlessly in the same queues and displays. |
| **FR-GLB-003** | M | P1 | **Atomic Global Numbering:** When enabled, issue exactly one globally unique journey token number from PostgreSQL's atomic counter scoped to `SITE` (all zones/floors/departments in a site) or `TENANT` (across all sites of the organization), with configurable reset period (`DAILY`, `WEEKLY`, `MONTHLY`, `NEVER`) and distinct prefix/format (e.g., `G-0001`). May be issued with or without an initial service. |
| **FR-GLB-004** | M | P1 | **Single Identity Across All Areas:** A roaming Global Token preserves one `journey_id`, visible `token_number`, category, priority, remarks chain, metadata, and timeline across all participating zones/floors/departments/sites (e.g., `Registration -> OPD -> Lab -> Radiology -> Billing -> Pharmacy`). Each area visit appends a new `token_stage` with independent queue position, status, counter, and timings—never generating a new visible token number. |
| **FR-GLB-005** | M | P1 | **Four Cross-Area Enqueue Channels:** An active Global Token SHALL be reusable across participating areas via: (1) **Area Kiosk / QR Scan** (visitor scans ticket QR or enters token number and picks local service); (2) **Operator / Reception Lookup & Enqueue** (by token number, `externalRef`, or phone); (3) **External Host API Trigger** (e.g., HMIS places a Lab order and calls `POST /api/v1/tokens/{id}/enqueue`); and (4) **Operator Transfer / Forward-Back** preserving Global Token identity across zones/sites. |
| **FR-GLB-006** | M | P1 | **Cross-Area Concurrency & Conflict Guard:** The Queue Engine SHALL prevent the same Global Token from being simultaneously `CALLED` or `SERVING` at two different service points/areas. By default (`allow_parallel_queues: false`), a Global Token occupies at most one active waiting stage at a time; when `allow_parallel_queues: true` is configured, it may wait in multiple area queues concurrently, but the scheduler SHALL automatically defer calling it in Area B while `CALLED` or `SERVING` in Area A. |
| **FR-GLB-007** | M | P1 | **Reusable `ACTIVE_IDLE` Closure & Expiry:** Upon completing a stage in an area, a roaming Global Token transitions to Journey state `ACTIVE_IDLE` (immediately reusable in any participating area) rather than terminal `COMPLETED`, until explicitly closed (`POST /api/v1/tokens/{id}/close`) or auto-expired at EOD / configurable TTL. Multi-day validity is permitted only with `NEVER` reset period. |
| **FR-GLB-008** | M | P1 | **Per-Request On-Demand Override:** `POST /api/v1/tokens` accepts optional `numberScope` (`LOCAL` | `GLOBAL`) and `roaming` (`true` | `false`) when policy permits and caller holds `token:issue:global`; returns `409` with stable error code if disabled. Operators may also upgrade a local token to roaming if policy allows. |
| **FR-GLB-009** | M | P1 | **Global Duplicate Guard:** Optionally enforce at most one active roaming Global Token per `externalRef` and journey type per business day. |
| **FR-GLB-010** | M | P2 | **Cross-Area Display & Hardware Consistency:** Calling a roaming token announces ONLY on the destination area's authorized displays (optional configurable pointer on origin display) in the destination/visitor language. Configurable short numeric formats preserve compatibility where legacy 3-digit 7-segment displays exist. |
| **FR-GLB-011** | M | P1 | **Cross-Area Security Scopes:** Cross-area lookup (`GET /api/v1/tokens/by-number/{number}`) and cross-area routing require explicit `token:read:global` and `token:route:global` scopes. Global lookup returns minimal data (token number, status, current area)—never PII. |
| **FR-GLB-012** | M | P1 | **Audit & Webhook Notification:** Toggling Global Token Mode emits `config.numbering.changed` webhook, alerts affected Site Managers, and records actor, old/new policy, effective timestamp, and reason. All token APIs and events include `numberScope`, `roaming`, `originArea`, and `currentArea`. |
| **FR-GLB-013** | S | P2 | **Preview & Rollback:** Admin UI provides pre-activation preview (sample format, impacted sites/services) and one-click rollback to prior numbering policy. |
| **FR-GLB-014** | S | P4 | **Hybrid Edge Range Leasing (`DM-C`):** Edge nodes lease disjoint global number ranges from the central counter so global uniqueness survives WAN outages; unused ranges return at period end. |
| **FR-GLB-015** | M | P3 | **Unified Cross-Area Journey Reporting:** Reports treat a roaming visit as one journey with door-to-door dwell time, per-area wait/service times, and inter-area transition latency. |

### 6.6 Virtual Queue & Visitor Tracking PWA (`FR-VQ`)

| ID | Pri | Tier | Requirement |
|---|---|---|---|
| **FR-VQ-001** | S | P4 | Visitors scan a site QR or open a web link to select a service and obtain a virtual token with zero app installation and zero login. |
| **FR-VQ-002** | S | P4 | Mobile-responsive Visitor Tracking PWA displays live token status, queue position, ETA, and cross-area route (using signed visitor token, never raw token numbers), allowing the visitor to leave the queue or request a one-time delay. |
| **FR-VQ-003** | M | P0/P4 | **Public Anti-Abuse Controls:** Rotating QR secrets, per-phone/IP/device rate limits, optional proximity/arrival check-in activation, and CAPTCHA/bot protection on suspicious bursts. |
| **FR-VQ-004** | C | P4 | Join and track queues via WhatsApp Business or SMS keyword adapters. |

### 6.7 Appointments & Host System Check-In (`FR-APT`)

| ID | Pri | Tier | Requirement |
|---|---|---|---|
| **FR-APT-001** | M | P3 | **Host-Driven (Headless) & QMS-Native Integration (`DEC-03`):** Host systems (HMIS/CBS/PMS/POS/ERP) SHALL be able to operate QMS headlessly via REST API v1 — both **issuing tokens** (`POST /tokens` returning token number + formatted `printPayload`) and **calling/operating tokens** (`POST /service-points/{id}/call-next`, `call-specific`, `recall`, `complete`, `skip`, `transfer`) while QMS drives displays + multilingual voice over WebSocket — AND optionally push/update/cancel appointment projections (`resource`, `service`, `slotStart/End`, `externalRef`). |
| **FR-APT-002** | M | P3 | Check-in via Kiosk (QR/barcode/code/mobile), Operator, PWA, or REST API converts an appointment into a prioritized token (or binds it to an existing Global Token). Duplicate check-in is idempotent. |
| **FR-APT-003** | M | P3 | **Configurable Punctuality & Interleaving (`DEC-07`):** Zero hardcoded rules — all punctuality windows, interleaving ratios, recall limits, and reinstatement windows are 100% configurable per Site/Service, pre-seeded with advisable Balanced Defaults (`30m` early / `15m` late grace -> late converts to walk-in; `2:1` appointment-to-walk-in interleave; `3` recalls or `3m` timeout -> `SKIPPED`; `30m` reinstatement window re-entering 2 positions back). |
| **FR-APT-004** | M | P3 | Unified walk-in and appointment queue with configurable interleaving (strict slot order or ratio e.g., 2 appointments : 1 walk-in). |
| **FR-APT-005** | M | P3 | Emit signed webhooks on `appointment.checked_in`, `token.called`, `token.started`, `token.completed`, and `token.no_show`. No-show expiry in QMS SHALL NEVER delete/modify the host appointment. |
| **FR-APT-006** | S | P4 | Send automated appointment check-in reminders via notification channels. |

### 6.8 Queue Engine, Priority, Routing, Hold & Overflow (`FR-QE`)

| ID | Pri | Tier | Requirement |
|---|---|---|---|
| **FR-QE-001** | M | P1 | Real-time atomic `call-next` reservation (`FOR UPDATE SKIP LOCKED`); zero double-allocation under concurrent load (`AC-04`). |
| **FR-QE-002** | M | P1 | Configurable priority scoring (category weight + manager boost + emergency flag + appointment bonus + wait-time aging). |
| **FR-QE-003** | M | P1 | Call modes: Call Next, Recall, Call Specific Token (Out-of-Turn), Call from Another Queue, and optional Auto-Call on completion. |
| **FR-QE-004** | M | P1 | Configurable No-Show policy: after $N$ recalls or timeout, transition to `SKIPPED`; retain in skipped list; allow reinstatement within policy window under configurable queue re-entry position rule; report all skips. |
| **FR-QE-005** | M | P1 | **Transfer & Forward-Back (`DEC-08`):** Redirect stage to another service/counter; **Forward-Back** forwards to an auxiliary service (e.g., Lab/Verification) and upon completion automatically returns the token to the originating counter's queue at highest priority. Configurable fallback if origin counter closed: default = auto-route at highest priority to another active counter mapped to the same Service, and alert Site Manager if no counters for that Service are active. |
| **FR-QE-006** | M | P1 | Pause/Resume service point with mandatory break reason; immediately excludes paused service point from automatic allocation. |
| **FR-QE-007** | M | P2 | Manager remote invoke of an idle service point to call the next waiting visitor. |
| **FR-QE-008** | M | P1 | **Hold (`ON_HOLD`):** Temporarily hold a token when visitor steps away; returns to `WAITING` per policy. |
| **FR-QE-009** | S | P3 | **Overflow Routing:** Automatically reroute waiting tokens to an alternate service group when a service point goes offline or queue wait/depth exceeds threshold. |
| **FR-QE-010** | S | P3 | Configurable daily/hourly queue capacity cap per service with visitor guidance. |
| **FR-QE-011** | M | P1 | Support both resource-bound queues (e.g., specific Consultant Room) and pooled queues (any eligible counter). |
| **FR-QE-012** | C | P4 | Pluggable Routing Strategy SPI (Weighted Fair Queuing, Skill-Based, Least-Loaded). |

### 6.9 Counter Operator Console, Remarks, Breaks & Call Pad (`FR-OPR`)

| ID | Pri | Tier | Requirement |
|---|---|---|---|
| **FR-OPR-001** | M | P2 | Browser-based Operator Console compatible with existing PCs, thin clients, and tablets. Displays aligned services, upcoming queue, active token, past served tokens, and skipped tokens. |
| **FR-OPR-002** | M | P2 | **Single-Click Complete & Call Next** action marking current stage `COMPLETED` and atomically calling the next eligible stage. |
| **FR-OPR-003** | M | P2 | Full operator action bar with keyboard shortcuts: Call Next, Recall, Start Serving, Hold, Skip, Out-of-Turn Call, Transfer, Forward-Back, Complete, Add Remark. |
| **FR-OPR-004** | M | P2 | **Immutable Token Remarks Chain:** Operators attach remarks auto-stamped with `service_point_id`, `operator_id`, and UTC timestamp; visible to all downstream operators and included in MIS audit reports. |
| **FR-OPR-005** | M | P2 | Visitor Context Panel showing token number, category, journey progress, wait duration, appointment details, custom form fields, and configurable deep link to the host system record (e.g., HMIS patient chart). |
| **FR-OPR-006** | M | P2 | Mandatory Break Reason selection when pausing/stopping a counter (e.g., Lunch, Tea, System Issue, Clinical Emergency); logged for operator break MIS. |
| **FR-OPR-007** | M | P2 | **Non-PC Counter Support:** Support physical 4x4 call pads (with 3-digit display over USB/RS-485/IP via Device Agent) or simplified Tablet/Phone PWA; PC and non-PC counters SHALL operate seamlessly in the same site. |
| **FR-OPR-008** | S | P2 | **Doctor-Room Mode:** Ultra-clean, low-distraction console showing appointment-ordered patient list, large *Next* button, and keyboard shortcuts. |
| **FR-OPR-009** | S | P3 | Configurable operator idle detection that prompts the operator and can auto-pause unattended counters. |
| **FR-OPR-010** | S | P3 | **Built-In Operational Text Chat:** Real-time WebSocket messaging (`Operator <-> Operator` and `Manager <-> Operator`), decoupled from queue engine correctness. |
| **FR-OPR-011** | M | P2 | **Single-Call Voice Override & Display Language Change Request:** An operator MAY select/override the voice announcement language for the **single token currently being called** (affecting only that call, never mutating the shared floor display config). To change a Display Unit's default language, the operator SHALL submit a **Display Language Change Request** (target Display Unit, desired screen/voice languages, reason) routed in real time to the Site Manager/Admin for 1-click approval. |

### 6.10 Branch Manager Floor View, SLA Escalation & Central HQ (`FR-MGR`)

| ID | Pri | Tier | Requirement |
|---|---|---|---|
| **FR-MGR-001** | M | P3 | **Real-Time Floor View:** Live dashboard of all service points (Active/Serving/Idle/Paused/Offline), current token, queue depth, workload distribution, arrival time, waited time, and ETA. |
| **FR-MGR-002** | M | P3 | Manager direct alert messaging to specific operators/counters (pop-up + audible chime). |
| **FR-MGR-003** | M | P3 | Manager live interventions: boost token priority (with reason/audit), move/reassign token, invoke idle counter, open/close/pause service point, pause service, trigger emergency display broadcast. |
| **FR-MGR-004** | M | P3 | **SLA Benchmarks & Real-Time Breach Alerts:** Per-service max wait time and max service time benchmarks. Breaches trigger instant WebSocket pop-up + audible beeper on Manager Console, highlight values in **red** in live views and reports, and dispatch optional email/SMS/webhook alerts. |
| **FR-MGR-005** | S | P3 | Multi-level SLA escalation chain (Level 1 Site Supervisor -> Level 2 Tenant Admin after configurable duration). |
| **FR-MGR-006** | S | P3 | Surge recommendation alerts suggesting opening additional counters when predicted wait exceeds threshold. |
| **FR-MGR-007** | M | P3 | Drill-down inspection of any service point's mapped services, workload, and active/waiting tokens. |
| **FR-MGR-008** | M | P3 | Authorized per-token detail view (arrival time, external reference, waited duration, ETA, full remarks & event timeline). |
| **FR-MGR-009** | M | P3 | **Central Monitoring HQ:** Multi-site remote configuration, central signage campaign scheduling, comparative cross-site KPIs, per-site drill-down reports, per-site backup/restore trigger, and non-interactive read-only live wallboard across all sites. |
| **FR-MGR-010** | M | P2 | **Display Language Governance & 1-Click Approval:** `TENANT_ADMIN` and `SITE_MANAGER` SHALL directly configure `uiLanguages`, `voiceLanguages`, and `tickerLanguage` on any authorized Display Unit (fully audited), and receive real-time WebSocket alerts for operator-submitted Display Language Change Requests with 1-click approve/reject controls. |

### 6.11 Master Displays, Counter Displays, Digital Signage, Audio & Emergency Broadcast (`FR-DSP`)

| ID | Pri | Tier | Requirement |
|---|---|---|---|
| **FR-DSP-001** | M | P2 | **Universal Display & Embedded SoC Support (`DEC-09`):** Any Chromium-capable browser screen (Smart TV, Android TV, Raspberry Pi/SoC) pairs via RFC 8628 code and runs `display-web`, AND custom **embedded SoC LED displays** connect directly to raw JSON WebSocket (`qms.v1`) without requiring a browser. |
| **FR-DSP-002** | M | P2 | **Multiple, Selective & Multi-Section Master Displays:** Support 2+ independent Master LED Displays per site, configured centrally in PostgreSQL by `TENANT_ADMIN` or `SITE_MANAGER` (`OPERATOR` read-only). A single TDU SHALL support grouped multi-counter sections (e.g., Section 1: Doctors 1–6 + Section 2: Cash Counters 1–4) using either explicit counter lists or dynamic Zone/Service bindings, configurable visible row count, and auto-pagination rotation (with instant pop/pin highlight of any newly called token). |
| **FR-DSP-003** | M | P2 | **Counter / Room Displays:** Show current token for one service point on a web mini-display/tablet or legacy 4" 3-digit 7-segment display with beeper via Device Agent bridge. |
| **FR-DSP-004** | M | P2 | Visual flash/highlight on call/recall; **Dynamic Auto-Grid Reflow** when counters are added/removed/renamed without clipping or loss of legibility. |
| **FR-DSP-005** | M | P2 | **Per-Display Unit Multilingual Sync & Voice Announcements (`DEC-04`):** Every individual Token Display Unit (TDU) SHALL support independent language sets (e.g., Floor 1 `["hi", "en"]`, Floor 2 `["ta", "en"]`, Floor 3 `["ml", "en"]`), propagated live via `CONFIG_UPDATED` **only to that TDU** with zero cross-floor impact. **Mandatory Voice-Display Synchronization Rule:** On any TDU, the displayed token information language(s) and the spoken voice announcement language(s) SHALL always be synchronized (identical language set) to eliminate visitor confusion. **Zero-Error English Fallback:** English (`en`) is always the guaranteed fallback; missing translations or audio clips fall back gracefully to English and SHALL NEVER throw an error. Calling/recalling plays chime + queued audio (zero overlap), configurable repeat on recall, speech rate, and quiet-hours volume. |
| **FR-DSP-006** | M | P2 | **Multilingual Neural TTS & Pluggable Audio Engine SPI (`AudioEnginePort`):** Support generating Neural TTS audio for all supported languages via two pluggable providers: (a) **Self-Hosted Offline Neural TTS Container** (`DM-B`/Closed LAN: CPU-friendly open-source models such as Piper TTS / ONNX and AI4Bharat Indic-TTS / VITS for Indian regional languages — 100% offline, zero API cost), and (b) **Cloud Neural TTS Adapters** (Google Cloud TTS, Azure AI Speech, Amazon Polly, Bhashini), alongside offline pre-recorded phrase stitching and optional custom studio MP3/OGG overrides per counter/room. Clips SHALL be pre-warmed on config save and permanently cached by `(language, voice, text_hash)` in `BlobStoragePort` + local Display Client cache, with Admin UI *"Generate & Preview Voice"* and automatic offline fallback so displays never go silent. |
| **FR-DSP-007** | M | P3 | **Built-In Digital Signage & Promotional Video CMS:** Managed by `TENANT_ADMIN` (central/all-sites with optional locked mandatory compliance videos) and `SITE_MANAGER` (site-local TDUs/kiosks; `OPERATOR` no access). Supports MP4 (H.264)/WebM videos, PNG/JPEG slides, and multilingual tickers stored in `BlobStoragePort`, scheduled by date range, days-of-week, and time-of-day per Site/Floor/TDU. Plays in split-screen side panel during active queues (muted by default or auto-ducked whenever a token voice call plays; **never obscures live token calls**), expands to full-screen after configurable idle timeout (snapping back immediately on new call), and pauses instantly on Emergency Broadcast (`FR-DSP-009`). |
| **FR-DSP-008** | M | P2 | Live admin editing of scrolling ticker text; updates propagate to displays within seconds. |
| **FR-DSP-009** | S | P3 | **Emergency Broadcast Override:** Single authorized action pushes full-screen emergency text + optional audio to selected/all displays within **2 seconds**. |
| **FR-DSP-010** | M | P2 | **Self-Healing Display Resilience:** Retain last known state with discreet stale/reconnecting badge on network loss, auto-reconnect with jittered backoff, auto-resync via `RESYNC`/`STATE_SNAPSHOT`, offline media cache, auto-reload on new app version, and watchdog recovery. |
| **FR-DSP-011** | S | P2 | Accessible high-contrast, color-blind-safe themes, viewing-distance font scaling, burn-in pixel shift; **public displays NEVER show full personal names or clinical data**. |

### 6.12 Notifications, Wait-Time Estimation & Visitor Feedback (`FR-NTF`, `FR-ETA`, `FR-FDB`)

| ID | Pri | Tier | Requirement |
|---|---|---|---|
| **FR-NTF-001** | M/S | P3/P4 | **NotificationPort SPI (`DEC-14`):** Release 1 (`P3/M`) includes an internal **SMTP Email adapter** for Manager/Admin operational alerts (SLA breaches, printer paper-out, device faults) plus consent & DLT schema hooks. Visitor SMS, WhatsApp Business, Web Push, and In-App adapters activate in Phase 4 (`P4/S`, client owns India TRAI DLT registration). |
| **FR-NTF-002** | S | P4 | Localized templates for: token issued, $N$ people ahead, now calling, missed/skipped, completed, appointment reminder, and delay notice. |
| **FR-NTF-003** | M | P0/P4 | Explicit visitor consent capture, opt-out enforcement, regulatory template ID mapping (e.g., India TRAI DLT), bounded retries, and delivery audit logs. |
| **FR-ETA-001** | S | P4 | Real-time ETA calculation from queue depth, active counters, rolling average service time by service & hour, and appointment load; surfaced with `calculatedAt` and basis (explicitly labeled as estimate). |
| **FR-ETA-002** | C | P4 | ML arrival and staffing forecast module unlocked after >= 3 months of historical rollup data. |
| **FR-FDB-001** | S | P4 | Post-service visitor feedback (smiley/CSAT, optional NPS and comment) via kiosk, QR tracking page, or SMS; anonymous by default; configurable questions. |
| **FR-FDB-002** | S | P4 | Feedback analytics by service and service point enforcing minimum-sample privacy thresholds before displaying operator-level aggregates. |

### 6.13 MIS Reporting, Analytics & Workforce Optimization (`FR-RPT`)

| ID | Pri | Tier | Requirement |
|---|---|---|---|
| **FR-RPT-001** | M | P3 | Standard operational reports (daily, period-wise, day-wise monthly): (1) EOD/Period Footfall & Category/Transaction Mix, (2) Service-Wise Token Breakup & Wait/Service Time vs. Benchmarks, (3) Day-Wise Monthly Trend, (4) Operator Productivity & Efficiency, (5) Operator Breaks & Mandatory Reasons, (6) Skipped/No-Show Detailed Log, (7) Token-Wise Journey & Remarks Audit, (8) Out-of-Turn & Forward-Back Exception Audit, (9) Cross-Area Global Token Journey Report. |
| **FR-RPT-002** | M | P3 | Interactive drill-down: `Tenant -> Site -> Zone -> Service -> Service Point -> Operator -> Single Token Timeline`. |
| **FR-RPT-003** | M | P3 | Automatic **red highlighting** for every wait time or service time exceeding its configured SLA benchmark. |
| **FR-RPT-004** | M | P3 | Authorized exports to **PDF, Excel (XLSX), and CSV** (`M`), plus **MS Word (DOCX)** (`S`, KCGMC requirement). |
| **FR-RPT-005** | M | P3 | Central Comparative Branch Reports (side-by-side KPIs across sites) and per-site detailed reports. |
| **FR-RPT-006** | S | P3 | Non-interactive, read-only live statistics wallboard across all sites for HQ leadership. |
| **FR-RPT-007** | S | P3 | Scheduled recurring report delivery via email and saved report definitions. |
| **FR-RPT-008** | S | P3 | **Workforce & Staffing Optimization:** Hourly arrival heatmaps vs. active counters and operator efficiency generating staffing recommendations (operator-level views restricted to Managers/Admins). |
| **FR-RPT-009** | M | P3 | Reports SHALL execute against pre-aggregated hourly/daily rollup tables or a read replica and SHALL NEVER degrade live OLTP queue performance. |
| **FR-RPT-010** | C | P4 | Read-only BI reporting schema and scheduled Parquet/CSV export to external data warehouses. |

### 6.14 Device Fleet Management & Local Edge Agent (`FR-DEV`)

| ID | Pri | Tier | Requirement |
|---|---|---|---|
| **FR-DEV-001** | M | P2 | Central Device Registry for kiosks, displays, call pads, printers, audio units, and gateways: online status, last heartbeat, app version, bound site/zone, RFC 8628 pairing, and remote revocation. |
| **FR-DEV-002** | M | P2 | Real-time hardware fault telemetry (`PAPER_LOW`, `PAPER_OUT`, `PAPER_JAM`, `COVER_OPEN`, `DEVICE_FAULT`, `OFFLINE`) alerted to Manager/HQ consoles, email, and webhooks within 30 seconds (`AC-20`). |
| **FR-DEV-003** | M | P2 | Remote device commands: config push, reload, restart (`M`), and remote diagnostic screenshot (`S`). |
| **FR-DEV-004** | M | P2 | **Local Device Agent (Signed MSI/DEB):** Silent ESC/POS raster printing for 58mm/80mm thermal printers (USB/Serial/Ethernet) with auto-cut, retry queue, reprint, and ticket-per-roll counter (50m roll / 500+ tickets) for proactive low-paper warnings. |
| **FR-DEV-005** | M | P2 | Locked kiosk runtime: fullscreen locked browser, auto-start on boot, crash watchdog, inactivity auto-reset, attract screen. |
| **FR-DEV-006** | S | P2 | Multi-printer failover per kiosk (automatic switch to secondary printer on fault/paper-out). |
| **FR-DEV-007** | S | P4 | Offline handling: clear unavailable banner when central server unreachable; in `DM-C`, local Edge Node seamlessly continues issuing leased-range tokens and serving local displays. |
| **FR-DEV-008** | M* | P2 | **Legacy Hardware Gateway Adapter:** Translates WebSocket `qms.v1` events to RS-485/Serial/USB/IP for 4x4 physical call pads and 4" 3-digit 7-segment counter displays with beepers (*`M` for KCGMC/legacy sites; optional plugin otherwise*). |

### 6.15 Audit Trail, Privacy & Internationalization (`FR-AUD`, `FR-I18N`)

| ID | Pri | Tier | Requirement |
|---|---|---|---|
| **FR-AUD-001** | M | P0 | Immutable, exportable audit log for all security, configuration, policy, credential, and manual-override events (who, client, when, source IP, entity, reason, correlation ID, before/after JSON). |
| **FR-AUD-002** | M | P1 | Append-only `token_event` ledger enabling deterministic reconstruction of any token's complete timeline. |
| **FR-AUD-003** | M | P0 | Configurable tenant retention jobs: auto-anonymize/purge visitor contact data after $N$ days (default 30 days after close); per-tenant data export and right-to-erasure workflow. |
| **FR-I18N-001** | M | P1 | **Unrestricted Multilingual Pack & Zero-Error Fallback (`DEC-04`):** Full UTF-8 Unicode & ICU MessageFormat i18n with **English (`en`), Tamil (`ta`), Hindi (`hi`)** (mandatory core) + **Malayalam (`ml`), Telugu (`te`), Kannada (`kn`)** pre-built and QA-tested at Release 1 launch, and unrestricted extensibility for any language via resource bundles with zero code changes; 100% self-hosted Indic/Devanagari fonts. **English (`en`)** is always the guaranteed zero-error fallback. |
| **FR-I18N-002** | M | P2 | Visitor's selected language at issuance drives printed ticket text, tracking PWA, on-screen labels, and voice announcements. |
| **FR-I18N-003** | M | P2 | Language-specific announcement templates with grammatically accurate number-to-words for English, Hindi, and Indian regional languages. |
| **FR-I18N-004** | C | P4 | Right-to-Left (RTL) layout support (Urdu, Arabic) on displays, kiosks, and consoles. |

---

## 7. External Interface Specifications (REST, WebSocket, Webhooks, Hardware & UX)

### 7.1 REST API Specification (`INT-API`)
- **`INT-API-001` (M):** Versioned base URL `https://{qms-host}/api/v1` (configurable scheme per Section 9.4). OpenAPI 3.1 contract auto-generated from code and verified in CI for breaking changes. Breaking changes require a new major version with >= 12 months deprecation notice.
- **`INT-API-002` (M):** OAuth 2.0 Bearer JWT from Keycloak + Application Registry active-status verification. Fine-grained scopes follow `resource:action` (`token:issue`, `token:issue:global`, `token:read`, `token:read:global`, `token:route:global`, `queue:operate`, `appointment:write`, `config:admin`, `report:read`, `report:export`, `display:subscribe`, `device:telemetry`, `pii:read`).
- **`INT-API-003` (M):** Error responses strictly follow **RFC 9457 (`application/problem+json`)** containing `type`, `title`, `status`, `detail`, stable `errorCode`, and `traceId` (never stack traces or internal DB details).
- **`INT-API-004` (M):** All mutating `POST` endpoints require/support `Idempotency-Key`; all requests/responses honor W3C `traceparent` and `X-Request-Id`; rate-limited calls return `429 Too Many Requests` with `Retry-After`.
- **`INT-API-005` (M):** Cursor-based pagination, filtering, and sorting on all collection endpoints; `ETag` / `If-Match` optimistic concurrency on updatable configuration resources.
- **`INT-API-006` (M):** All timestamps are ISO-8601 with UTC offset; token responses include site-local `businessDate`.
- **`INT-API-007` (S):** Auto-generated SDKs (Java, TypeScript, Python), Postman collection, and Developer Portal with isolated Sandbox tenant.
- **`INT-API-008` (M):** Angular consoles/kiosks/displays consume ONLY this public REST contract.

#### Core REST Endpoint Catalog (`/api/v1`)

| Domain | Method & Path | Purpose |
|---|---|---|
| **Tokens & Journeys** | `POST /sites/{siteId}/tokens` | Issue token (local or global depending on active policy / `numberScope`; single/multi/nested services, category, language, `externalRef`, JSONB `customData`). |
| | `POST /tokens/{tokenId}/enqueue` | Enqueue existing active Global/Roaming Token into a target zone/service queue (with concurrency guard). |
| | `POST /sites/{siteId}/tokens/checkin` | Check in existing Global Token at any participating area by `tokenNumber`, QR payload, or `externalRef`. |
| | `POST /tokens/{tokenId}/close` | Explicitly close an `ACTIVE_IDLE` Global Token (`COMPLETED`). |
| | `GET /tokens/{tokenId}`, `GET /tokens/by-number/{number}`, `GET /tokens/by-external-ref/{ref}` | Retrieve journey, stages, position/ETA, and remarks (global lookup requires `token:read:global` and returns PII-free summary). |
| | `GET /tokens/{tokenId}/timeline` | Full immutable event history of a token journey. |
| | `POST /tokens/{tokenId}/{cancel, priority, remarks}` | Cancel journey, override priority (audited), or append counter-tagged operator remark. |
| **Operator & Stages** | `POST /service-points/{id}/call-next` | Atomically reserve next eligible stage (`completeCurrent: true` for single-click Complete & Call Next). |
| | `POST /service-points/{id}/call-specific` | Out-of-turn call of specific `stageId`/`tokenId` or from another service queue. |
| | `POST /stages/{stageId}/{recall, start, hold, resume, complete, skip, reinstate, transfer, forward-back}` | Execute audited stage lifecycle transitions. |
| | `POST /service-points/{id}/{session-start, pause, resume, session-end}` | Operator login, mandatory-reason break pause, resume, logout. |
| | `POST /admin/service-points/{id}/invoke` | Manager remotely invokes an idle service point. |
| **Appointments** | `POST /appointments`, `PUT /appointments/{id}`, `DELETE /appointments/{id}` | Host system pushes/updates/cancels appointment projections. |
| | `POST /sites/{siteId}/appointments/checkin` | Check in pre-booked appointment (QR/code/UHID/mobile) into prioritized token or bind to Global Token. |
| **Snapshots & Live** | `GET /displays/{groupId}/snapshot`, `GET /queues/{queueId}/snapshot`, `GET /sites/{siteId}/floor` | Authoritative REST state snapshots for display recovery, queue status, and Manager Floor View. |
| **WebSocket Auth** | `POST /ws/ticket` | Exchange Bearer/Device JWT for a single-use 30-second WebSocket connection ticket. |
| **Config & Policies** | `CRUD /tenants, /sites, /zones, /services, /journeys, /service-points, /categories, /policies, /ticket-templates` | Dynamic hierarchy, service, counter, and scheduling policy management. |
| | `PATCH /tenants/{id}/global-token-policy`, `PATCH /sites/{id}/global-token-policy` | Runtime toggle & configuration of On-Demand Global Token Mode (MFA step-up + audit). |
| **Signage & Devices** | `CRUD /displays, /playlists, /media`; `PATCH /displays/{id}/languages`; `POST /announcements/broadcast` | Display groups, per-TDU independent screen/voice/ticker language config (Admin/Manager direct), digital signage CMS, and <2s Emergency Broadcast. |
| | `POST /displays/{id}/language-requests`; `POST /displays/language-requests/{reqId}/{approve, reject}` | Operator-submitted Display Unit language change requests and 1-click Manager/Admin approval workflow (audited). |
| | `POST /audio/tts/preview`; `POST /audio/tts/prewarm` | Generate & preview Neural TTS audio clips in Admin UI and pre-warm cached multilingual clips for services/counters. |
| | `CRUD /devices`; `POST /devices/pair`; `POST /devices/{id}/telemetry`; `POST /devices/{id}/command` | RFC 8628 pairing, printer/hardware fault telemetry, remote reload/restart. |
| **Security & Webhooks** | `CRUD /clients`; `POST /clients/{id}/{approve, suspend, revoke, rotate}` | Application Registry onboarding, four-eyes approval, credential rotation, revocation. |
| | `CRUD /webhooks`; `GET /webhooks/{id}/deliveries`; `POST /webhooks/{id}/replay` | Signed webhook subscription management, delivery audit, and DLQ replay. |
| **Reports & Public** | `GET /reports/{type}`; `POST /reports/export`; `POST /sites/{id}/{backup, restore}` | Drill-down MIS analytics, PDF/XLSX/CSV/DOCX exports, per-site backup/restore. |
| | `POST /public/sites/{code}/tokens`; `GET /public/tokens/{signedRef}`; `POST /feedback` | Rate-limited, rotating-QR Visitor Virtual Queue, signed tracking PWA, and CSAT/NPS feedback. |

#### HTTP Status Code Contract
- `200 OK` / `201 Created` / `202 Accepted` — Read, created, or async export/job accepted.
- `400 Bad Request` — Malformed JSON or unknown fields on mutating call.
- `401 Unauthorized` / `403 Forbidden` — Missing/invalid JWT or insufficient scope/tenant/site grant (logged to security audit).
- `404 Not Found` — Missing resource or intentionally concealed cross-tenant ID.
- `409 Conflict` — Invalid state transition, idempotency payload mismatch, optimistic lock version conflict, or disabled Global Token request.
- `422 Unprocessable Entity` — Business validation failure (inactive service, queue full, outside hours).
- `429 Too Many Requests` — Rate limit exceeded (includes `Retry-After`).
- `5xx` — Unexpected server error (returns `traceId` only; zero secrets/stack traces).

#### Sample REST Payloads
**1. Issue Token (`POST /api/v1/sites/{siteId}/tokens` with `Idempotency-Key`)**
```json
{
  "serviceIds": ["svc-reg-01", "svc-opd-med-04"],
  "categoryCode": "SENIOR_CITIZEN",
  "preferredLanguage": "hi",
  "source": "EXTERNAL_APPLICATION",
  "numberScope": "GLOBAL",
  "roaming": true,
  "externalRef": { "sourceApp": "HMIS", "appointmentId": "APT-2026-88421", "subjectRef": "KCGMC-009412" },
  "customData": { "visitType": "FOLLOW_UP" }
}
```
**2. Enable On-Demand Global Token Policy (`PATCH /api/v1/sites/{siteId}/global-token-policy`)**
```json
{
  "enabled": true,
  "uniquenessScope": "SITE",
  "resetPeriod": "DAILY",
  "tokenPrefix": "G",
  "tokenFormat": "G-0001",
  "participatingZoneIds": ["ALL"],
  "allowParallelQueues": false,
  "allowMixedMode": true,
  "autoExpirePolicy": "EOD",
  "effectiveAt": "2026-12-15T06:00:00+05:30",
  "reason": "Enable unified campus token across OPD, Lab, and Pharmacy"
}
```

### 7.2 Real-Time WebSocket Protocol Specification (`INT-WS`)
- **`INT-WS-001` (M):** Endpoint `wss://{host}/ws/v1`, sub-protocol `qms.v1`, raw JSON text frames over **RFC 6455** (universal compatibility across browsers, Smart TVs, Android TV, Raspberry Pi, ESP32, and legacy gateways).
- **`INT-WS-002` (M) — Zero Secrets in URLs:** Client authenticates via REST `POST /api/v1/ws/ticket` using its Bearer or Device JWT to obtain a single-use, 30-second opaque ticket, then connects with `wss://{host}/ws/v1?ticket=<one-time-ticket>`. Long-lived JWTs or API keys in URLs are strictly prohibited.
- **`INT-WS-003` (M) — Tenant-Scoped Authorized Channels:**
  - `tenant:{t}:site:{s}:display:{groupId}` — Selective Master LED Displays
  - `tenant:{t}:site:{s}:servicepoint:{spId}` — Operator Console & Counter Display
  - `tenant:{t}:site:{s}:manager` — Site Manager Floor View & SLA Breach Alerts
  - `tenant:{t}:hq:live` — Central HQ Multi-Branch Wallboard
  - `tenant:{t}:device:{deviceId}` — Remote Device Commands
  - `tenant:{t}:token:{signedVisitorRef}` — Visitor Tracking PWA
  - `tenant:{t}:site:{s}:chat:{roomId}` — Operator-Manager Messaging
  Every subscription is authorized server-side; revoking a client/device closes all its sockets within **10 seconds**.
- **`INT-WS-004` (M) — Standard Envelope & Message Types:**
  - Envelope: `{ "v": 1, "eventId": "uuid", "type": "...", "channel": "...", "seq": 18290, "ts": "ISO-8601", "traceId": "...", "payload": { ... } }`
  - Client -> Server: `SUBSCRIBE`, `UNSUBSCRIBE`, `PING`, `RESYNC(channel, lastSeq)`, `ACK`.
  - Server -> Client: `STATE_SNAPSHOT`, `TOKEN_ISSUED`, `TOKEN_CALLED`, `TOKEN_RECALLED`, `STAGE_STATUS_UPDATED`, `SERVICEPOINT_STATUS`, `QUEUE_METRICS_UPDATED`, `CONFIG_UPDATED`, `GLOBAL_TOKEN_POLICY_CHANGED`, `SIGNAGE_UPDATED`, `SLA_BREACH_ALERT`, `DISPLAY_LANGUAGE_REQUEST`, `DEVICE_HEALTH_ALERT`, `EMERGENCY_BROADCAST`, `CHAT_MESSAGE`, `PONG`, `ERROR`.
- **`INT-WS-005` (M) — Delivery & Self-Healing Recovery:** Monotonically increasing per-channel `seq`; at-least-once delivery; clients deduplicate by `eventId`/`seq`. Heartbeat every 20s; reconnect with jittered exponential backoff (`1s -> 2s -> 4s -> max 30s`). On reconnect, client sends `RESYNC(lastSeq)`; if gap is unrecoverable, server sends `STATE_SNAPSHOT` (or client fetches `GET /api/v1/displays/{groupId}/snapshot`). Max frame 64 KB.
- **`INT-WS-006` (S):** Server-Sent Events (SSE) fallback for Visitor Tracking PWA on restricted corporate/mobile networks.

#### End-to-End Real-Time Sequence (Host REST + Transactional Outbox + WebSocket Display)

```mermaid
sequenceDiagram
    participant Host as Host App / Kiosk
    participant API as qms-core-api
    participant PG as PostgreSQL 18 (ACID + Outbox)
    participant Relay as Outbox Relay + Valkey
    participant WS as qms-realtime-gateway
    participant OPR as Operator Console
    participant TDU as Master Display + Audio

    Host->>API: POST /api/v1/sites/{id}/tokens (Idempotency-Key, lang="hi")
    API->>PG: TX: Atomic Counter + Journey + Stage + Outbox(TOKEN_ISSUED)
    PG-->>API: Commit OK (G-042)
    API-->>Host: 201 Created { tokenNumber: "G-042", etaSec: 240 }
    Relay->>PG: Poll/Listen Outbox
    Relay->>WS: Pub TOKEN_ISSUED
    WS-->>OPR: Queue Depth +1

    OPR->>API: POST /api/v1/service-points/{sp}/call-next
    API->>PG: TX: SELECT ... FOR UPDATE SKIP LOCKED + Stage=CALLED + Outbox(TOKEN_CALLED)
    PG-->>API: Commit OK (G-042 -> Room 204)
    API-->>OPR: 200 OK { tokenNumber: "G-042", stageId: "..." }
    Relay->>WS: Pub TOKEN_CALLED
    WS-->>TDU: WSS Frame (seq=18290) -> Flash "G-042 -> Room 204" + EN/HI Voice
    Relay-->>Host: Signed HMAC Webhook (event="token.called")
```

### 7.3 Outbound Webhooks (`INT-WH`)
- **`INT-WH-001` (M):** Tenant-configurable webhook subscriptions filtered by site, service, and event (`token.issued`, `token.called`, `token.started`, `token.completed`, `token.skipped`, `token.transferred`, `token.cancelled`, `appointment.checked_in`, `sla.breached`, `device.alert`, `config.numbering.changed`).
- **`INT-WH-002` (M):** Signed with per-subscription **HMAC-SHA256** (`X-QMS-Signature`, `X-QMS-Timestamp`, 5-minute replay tolerance) and unique `eventId` for consumer deduplication.
- **`INT-WH-003` (M):** Bounded exponential backoff retries up to 24 hours, followed by Dead-Letter Queue (DLQ) with delivery logs and manual/bulk replay in Admin Console.
- **`INT-WH-004` (M) — SSRF Protection:** Block private/link-local/loopback IP ranges by default; permit explicit tenant-level allow-listing for on-premise `DM-B` in-LAN host apps (e.g., local HMIS).

### 7.4 Hardware, Local Device Agent & Vendor-Neutral Reference Hardware (`INT-HW`)
- **`INT-HW-001` (M):** Local Device Agent (signed MSI/DEB installer) communicates with Kiosk browser strictly over `127.0.0.1` with origin allow-list and per-session token (never network-exposed).
- **`INT-HW-002` (M):** Standard IP networking only (Gigabit Ethernet / PoE / Wi-Fi, dedicated Device VLAN, NTP time sync); HDMI displays; 3.5mm/HDMI/USB audio; USB/Serial/Ethernet ESC/POS printers. Zero VGA/SVGA or proprietary 4-wire copper buses.
- **`INT-HW-003` (S):** Call Pads: USB HID or IP-connected 4x4 keypads with 3-digit display registered as scoped devices.
- **`INT-HW-004` (M*):** Optional RS-485/Serial/IP Legacy Gateway translating WebSocket `qms.v1` events to legacy 4" 3-digit 7-segment displays and buzzers.

| Hardware Item | Vendor-Neutral Minimum Reference Specification |
|---|---|
| **Touch Kiosk** | Floor-standing or desk, >= 21.5" PCAP or IR touch (replaces legacy SAW), anti-glare vandal-resistant glass; fanless x86-64 PC (4 cores, 8 GB RAM, 128 GB SSD); Windows 11 IoT Enterprise LTSC or Ubuntu LTS; Ethernet; accessible-height variant. |
| **Thermal Printer** | 58mm or 80mm ESC/POS, auto-cutter, 50m paper roll (>= 500 tickets), hardware sensors for `PAPER_LOW`, `PAPER_OUT`, `PAPER_JAM`, `COVER_OPEN`; USB or Ethernet; raster bitmap mode for Devanagari/regional scripts. |
| **Master Display** | Commercial 43"–65" continuous-duty Full HD/4K screen, HDMI; media player (Android TV box, Mini-PC, or Raspberry Pi class) running locked Chromium browser; integrated or external amplified speakers. |
| **Counter Display** | 7"–24" IP web screen/tablet OR legacy 4" 3-digit 7-segment LED unit with audible beeper via Device Agent gateway. |
| **Servers (`DM-B` RD-1)** | 2x App/WS nodes (4 vCPU, 16 GB RAM each) + PostgreSQL Primary & Standby (4 vCPU, 16 GB RAM, 200 GB NVMe SSD), UPS, separate encrypted backup target. |

### 7.5 User Experience & Radical Usability Standards (`INT-UI`)
- **`INT-UI-001` (M):** All Angular 22 apps (`console-web`, `kiosk-web`, `display-web`, `visitor-web`) share an accessible design system, are responsive, fully keyboard-operable, localized, conform to **WCAG 2.2 AA**, and **self-host 100% of JS/CSS bundles, icons, and Devanagari/Indic fonts** (zero external CDN or Google Fonts dependencies, guaranteeing closed-LAN `DM-B` operation).
- **`INT-UI-002` (M) — Kiosk Usability:** Touch targets >= 64px x 64px, **<= 4 taps** from welcome to printed ticket, inactivity auto-reset (configurable, default 30s), zero free-text entry unless service custom form requires it, dedicated wheelchair/accessible-height toggle + large-text/audio-guidance mode.
- **`INT-UI-003` (M) — Display Usability:** Legible at intended waiting-room viewing distance (distance verified in UAT), high contrast, color-blind-safe status palettes, zero scrolling for essential token numbers, pixel-shift burn-in protection, and **zero PII** on public screens.
- **`INT-UI-004` (S) — Operator Usability:** New operator productive within **30 minutes** of training; single-click *Complete & Call Next*, keyboard shortcuts, simplified *Doctor-Room Mode*, and in-app English/Hindi quick help.

---

## 8. Data Architecture, PostgreSQL 18 Persistence & 10-Year Retention

### 8.1 PostgreSQL 18 Persistence Rules (`DR`)
- **`DR-001` (M) — Hybrid Primary Key & External Public ID Standard:** Every database table SHALL use **`id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY`** (composite `PRIMARY KEY (id, issued_at)` / `(id, created_at)` on monthly partitioned tables) with 8-byte `BIGINT` foreign keys — NEVER 32-bit `SERIAL` (prevents 2.14B overflow over 10 years while delivering compact B-tree indexes and fast integer joins). Externally exposed entities (`tenants`, `sites`, `zones`, `services`, `service_points`, `token_journeys`, `token_stages`, `appointments`, `display_units`, `devices`, `api_clients`, `webhook_subscriptions`, `media_assets`, `signage_playlists`) SHALL additionally carry **`public_id UUID NOT NULL DEFAULT uuidv7() UNIQUE`** for REST APIs, WebSockets, QR codes, Per-Site Restore, and Hybrid Edge sync (preventing ID enumeration and cross-site collisions). Purely internal, join, and high-volume log/rollup tables (`service_point_services`, `display_unit_sections`, `numbering_counter`, `operator_sessions`, `operator_breaks`, `token_remarks`, `token_events`, `outbox_events`, `audit_logs`, `webhook_deliveries`, `rollup_*`, `idempotency_records`) use `id` only.
- **`DR-002` (M):** Every tenant-owned table SHALL contain `tenant_id`, PostgreSQL Row-Level Security (RLS) policy, `created_at` (UTC), `updated_at` (UTC), and optimistic lock `version`. Database foreign keys, unique constraints, and check constraints enforce invariants independently of application code.
- **`DR-003` (M) — 10-Year Partitioning & Archival:** `token_journeys`, `token_stages`, `token_events`, `audit_logs`, and `webhook_deliveries` SHALL be declaratively range-partitioned by month (`issued_at` / `occurred_at`). Automated scheduler pre-creates partitions 3 months ahead and detaches/exports expired partitions to S3/Parquet.
- **`DR-004` (M) — Privacy-by-Design Storage:** Core queue tables work with zero PII. Optional visitor contact fields (`name`, `phone`, `email`) SHALL be encrypted at field level (**AES-256-GCM** with key rotation). Clinical, financial, or academic content SHALL NEVER be stored; `custom_data` JSONB is validated against tenant-defined JSON Schema.
- **`DR-005` (M) — Default Retention (Tenant-Configurable):** Visitor contact PII = **30 days** post-close (auto-anonymized); `token_events` = **24 months** online then cold archive; `audit_logs` = **36 months**; security logs = **>= 180 days** minimum (aligned with India CERT-In directions).
- **`DR-006` (M) — OLTP/OLAP Isolation:** Reporting queries SHALL read from event-fed hourly/daily pre-aggregated rollup tables (or streaming read replica) so 10-year historical reports never impact live queue latency.
- **`DR-007` (M) — Flyway Expand-and-Contract:** All schema DDL is strictly version-controlled in Flyway (`db/migration/V{major}_{minor}__{desc}.sql`); manual production DDL is prohibited. Migrations follow **Expand-and-Contract** so rolling upgrades remain backward-compatible. CI validates clean install AND upgrade from previous supported release (`AC-22`).
- **`DR-008` (M) — Storage Portability (`BlobStoragePort`):** PostgreSQL SHALL store only logical relative object keys (e.g., `tenants/{tenantId}/audio/{hash}.mp3`, `tenants/{tenantId}/signage/{assetId}.mp4`)—never vendor URLs or hostnames. The S3 adapter SHALL use strictly standard S3 operations (`PutObject`, `GetObject`, `HeadObject`, `DeleteObject`, `ListObjectsV2`, presigned URLs) with zero proprietary extensions, guaranteeing zero-code migration between Local Volume, **SeaweedFS (`Apache 2.0`)**, **RustFS**, **Silo**, **licensed MinIO AIStor**, **Ceph**, or **AWS S3 / GCS / R2**.

---

## 9. Non-Functional Requirements (NFRs)

| Category | ID | Pri | Measurable Target Specification |
|---|---|---|---|
| **REST Latency** | `NFR-PRF-001` | M | Token issuance API (local & global): **p95 <= 250 ms**, p99 <= 500 ms at 100+ TPS/cluster (excluding host calls). |
| **Call-Next Latency** | `NFR-PRF-002` | M | Atomic `call-next` reservation: **p95 <= 200 ms** under peak concurrent load; zero double allocations. |
| **Real-Time Display** | `NFR-PRF-003` | M | Operator click to Master Display render + audio trigger: **p95 <= 500 ms (LAN)**, **<= 1,000 ms (WAN)**; p99 <= 2,000 ms. |
| **Kiosk & Reports** | `NFR-PRF-004` | M | Kiosk tap to print dispatch <= 3 s (p95, excluding printer mechanics); 1-month site report <= 5 s (p95); console TTI <= 3 s on 4 Mbps. |
| **Cluster Scale** | `NFR-CAP-001` | M | Single cluster supports **>= 100 concurrent sites**, **10,000+ concurrent WebSockets**, **500,000 tokens/day** (500 TPS burst), scaling horizontally. |
| **KCGMC Baseline** | `NFR-CAP-002` | M | Reference Deployment `RD-1` (5 kiosks, 14 registration counters, 82 consultant rooms, 2,000+ daily OPD tokens) SHALL pass load testing at **5x peak hour** meeting all latency targets. |
| **Availability** | `NFR-AVL-001` | M | **99.9% monthly uptime** (`DM-A`) excluding planned windows; HA-ready active-active app/WS nodes + DB standby for `DM-B`. Zero-downtime rolling/blue-green deployments. |
| **Backup & DR** | `NFR-AVL-002` | M | **RPO <= 5 minutes** (streaming replication + continuous WAL), **RTO <= 30 minutes**; daily encrypted full backups + per-site export/restore; automated monthly restore drills & semi-annual DR exercises. |
| **Graceful Degradation** | `NFR-AVL-003` | M | If Valkey fails -> DB-driven fan-out fallback; if Realtime Gateway fails -> consoles poll REST every 5s; if Keycloak is unreachable -> valid JWTs/device sessions continue until expiry (never bypass auth); if Cloud TTS fails -> fallback to cached/offline phrase clips; if WAN drops in `DM-C` -> Edge Node continues locally. |
| **Security Assurance** | `NFR-SEC-001` | M | Conform to **OWASP ASVS 5.0 Level 2**; complete STRIDE Threat Model before Release 1; independent penetration test before go-live and annually (zero open Critical/High findings). |
| **Transport Security** | `NFR-SEC-002` | M | **Production default: HTTPS + WSS (TLS 1.3 preferred, >= TLS 1.2)** with HSTS, CSP, secure headers, strict CORS allow-list, and trusted-proxy header rules. Plain HTTP/WS permitted **ONLY** in local dev, isolated test, or explicitly approved air-gapped LAN via startup profile; never silently downgrade; never send bearer tokens over untrusted HTTP. |
| **Encryption & Supply Chain** | `NFR-SEC-003` | M | Volume & backup encryption at rest; AES-256-GCM field encryption for optional PII; secrets in Secrets Manager (never Git/images); CycloneDX SBOM, SCA/container scanning (Trivy), signed non-root OCI images, zero Critical CVEs at release. |
| **Privacy & Compliance** | `NFR-PRV-001` | M | PII-free core; zero names/clinical info on public screens/logs; explicit consent/opt-out; alignment with **India DPDP Act 2023**, **CERT-In (180-day security logs)**, and **GDPR** (subject to legal sign-off). |
| **Accessibility** | `NFR-ACC-001` | M | **WCAG 2.2 AA** for all consoles & Visitor PWA; kiosk accessible-height, high-contrast & audio-guidance mode; audible call announcements. |
| **Maintainability & 10-Yr Longevity** | `NFR-MNT-001` | M | >= 80% domain unit test coverage; `Spring Modulith` + `ArchUnit` boundary enforcement; Hexagonal SPIs for external adapters; Architecture Decision Records (ADRs); LTS upgrade policy; OpenAPI/event contract tests. |
| **Observability** | `NFR-OBS-001` | M | Structured PII-free JSON logs with `traceId`/`correlationId`, RED + business metrics (queue depth, wait p95, active WS, outbox lag) via Micrometer/OpenTelemetry, Prometheus/Grafana dashboards, SLO burn alerts, `/health/live` & `/health/ready` probes. |
| **Compatibility** | `NFR-CMP-001` | M | Consoles: latest 2 versions of Chrome, Edge, Firefox, Safari + low-footprint thin-client browsers. Displays/Kiosks: Chromium-based browser (ES2022 + WebSocket). |

---

## 10. Exception Handling, Failure Modes & Recovery Matrix

| # | Failure / Edge Scenario | Mandatory System Behavior |
|---|---|---|
| **1** | Host app retries `POST /tokens` after network timeout | Same `Idempotency-Key` returns original `201`/`200` token payload; consumes zero extra numbers (`AC-02`). |
| **2** | Two operators click `Call Next` simultaneously | `FOR UPDATE SKIP LOCKED` reserves stage for exactly one operator; second gets next eligible stage or `204/empty` (`AC-04`). |
| **3** | DB commits token, then Outbox Relay or Valkey crashes | Outbox row persists durably in PostgreSQL; token is immediately queryable via REST; relay resumes and publishes on recovery. |
| **4** | Master Display loses LAN/Wi-Fi for 5 minutes | Retains last state with discreet *Reconnecting* badge; reconnects with jittered backoff; calls `RESYNC`/`STATE_SNAPSHOT`; heals automatically without manual reload (`AC-05`). |
| **5** | Global Token active in Area A while queued in Area B | If `allowParallelQueues=true`, scheduler automatically defers calling it in Area B until Area A stage completes or releases (`FR-GLB-006`). |
| **6** | Counter pauses/breaks while holding a `CALLED` token | Policy determines whether stage is auto-requeued to `WAITING` or held until call timeout; transition is audited. |
| **7** | Forward-Back target completes, but origin counter closed | Routes to another active counter mapped to the origin service (highest priority) or alerts Site Manager per site policy. |
| **8** | Admin updates service/counter mapping mid-day | New policy version applies to new stages and propagates live (`CONFIG_UPDATED`); active stages retain original policy unless explicitly migrated. |
| **9** | Cancel requested while stage is `SERVING` | Rejected (`409`) for standard callers; requires privileged Manager cancellation with mandatory reason; history is never deleted. |
| **10** | Keycloak becomes temporarily unreachable | Existing valid JWTs and paired device sessions continue until expiry; new logins/refreshes fail safely—**authentication is NEVER bypassed**. |
| **11** | Webhook receiver is down or returns 5xx | Bounded exponential backoff retries for up to 24h -> moves to DLQ -> visible in Admin Console for manual/bulk replay. |
| **12** | Kiosk thermal printer runs out of paper or jams | Device Agent detects ESC/POS sensor flag -> sends `PAPER_OUT`/`PAPER_JAM` telemetry -> Manager alerted <= 30s (`AC-20`); kiosk switches to backup printer or displays safe message + QR digital fallback. |
| **13** | Client/Server clock skew across sites | All server ordering uses PostgreSQL UTC clock; sites use NTP; `businessDate` computed strictly from site IANA timezone. |
| **14** | Admin toggles Global Token Mode OFF mid-day | New tokens revert to `SITE`/`SERVICE` numbering; already-issued Global Tokens remain valid across all participating areas until closed or EOD (`AC-18`). |

---

## 11. DevOps, CI/CD Quality Gates, Operations & Backup/DR

### 11.1 Source Structure & CI/CD Pipeline (`DEV`)
- **`DEV-001` (M) — Repositories & Branching:** Modular repositories (or governed monorepo): `qms-backend` (Gradle multi-module), `qms-frontend` (Angular 22 workspace: `console-web`, `display-web`, `kiosk-web`, `visitor-web`, shared UI lib), `qms-device-agent` (signed MSI/DEB), `qms-infra` (Docker Compose, offline air-gapped bundle, Helm chart, Keycloak realm-as-code, CI shared library). Trunk-based development, PR reviews, conventional commits, SemVer.
- **`DEV-002` (M) — Mandatory 9-Stage CI/CD Quality Gates** *(CI-agnostic specification; reference implementation: Declarative `Jenkinsfile`, portable to GitHub Actions / GitLab CI)*:
  1. **Checkout & Cached Restore** (Gradle Wrapper + pinned JDK 25 + dependency verification).
  2. **Backend Build & Architecture Tests:** Compile, unit tests (>= 80% domain coverage), `Spring Modulith` + `ArchUnit` boundary tests, **Build-Time Deny-by-Default Route Authorization Scan** (`AC-14`).
  3. **Integration & Concurrency Tests (Testcontainers):** Real PostgreSQL 18, Keycloak, Valkey, and SeaweedFS (S3) — Flyway clean + upgrade test, cross-tenant RLS isolation suite, 200-thread `call-next` race test, 50-kiosk numbering test.
  4. **Frontend Quality & Accessibility:** Lint, strict TypeScript check, unit tests, production build of all 4 Angular apps, automated `axe` WCAG 2.2 AA checks, Playwright E2E against composed stack.
  5. **Security & Supply Chain:** SAST (SonarQube quality gate), secret scan, SCA dependency vulnerability scan, open-source license compliance scan, **CycloneDX SBOM** generation.
  6. **API & Event Contract Gate:** Generate OpenAPI 3.1 spec and fail on breaking changes against last released contract.
  7. **Container Build & Signing:** Multi-stage, non-root, read-only-root-FS minimal JRE OCI images (`qms-core-api`, `qms-realtime-gateway`, `qms-web`); Trivy scan (zero Critical CVEs); sign and push by immutable digest.
  8. **Automated Promotion:** Deploy digest to Dev (smoke) -> QA -> Staging (production-like + k6 smoke load test) -> Manual Approval Gate for Production.
  9. **Production Rollout:** Rolling/blue-green deploy (Flyway init job), post-deploy health/synthetic checks, automatic rollback to previous digest on failure.
- **`DEV-003` (M) — Packaging & Zero-Internet Closed-LAN Air-Gapped Bundle:** One-command Docker Compose stack for `DM-B` (PostgreSQL 18, Keycloak with realm import, Valkey, Local Volume or SeaweedFS `Apache 2.0`, optional self-hosted Offline Neural TTS container, Nginx with 100% self-hosted fonts/assets, and observability) PLUS a signed **Offline Air-Gapped Installation Bundle** (container image tarballs + SHA-256 checksums + install/upgrade scripts) verified to install and operate with **zero internet access** (`AC-26`).
- **`DEV-004` (S):** Production Kubernetes Helm chart with HPA for `qms-core-api` and `qms-realtime-gateway`.

### 11.2 Operations, Backup/Restore & Service SLA (`SVC`)
- **Operational Runbooks:** Documented startup/recovery order (`PostgreSQL -> Keycloak -> Valkey -> Storage (Local/SeaweedFS) -> qms-core-api -> qms-realtime-gateway -> Reverse Proxy -> Device Clients`), encrypted PITR backup/restore verification (monthly automated restore test — backup job success alone is never acceptance evidence), and incident playbooks.
- **Commercial / Support Delivery Requirements (KCGMC-Aligned):**
  - **`SVC-001` (M):** 3-year comprehensive software/hardware maintenance (excluding consumables like thermal rolls) with optional on-site resident engineer during OPD hours where contracted.
  - **`SVC-002` (M):** Support SLAs: Sev 1 (queue/issuance outage) response <= 30 min, restore <= 4h; Sev 2 <= 2h response; Sev 3 next business day.
  - **`SVC-003` (M):** Deliverables: Installation Guide, Admin & Operator Manuals (English & Hindi), OpenAPI & Integration Guide, Ops Runbooks, and training sessions/videos.
  - **`SVC-004` (M):** Tenant-bound licenses, data, and credentials issued cleanly in the client's name (`DM-B`).
  - **`SVC-005` (M):** Technical scale qualification evidenced by passing `NFR-CAP-002` (5x KCGMC peak load test).

---

## 12. Testing Strategy & Formal Acceptance Criteria

### 12.1 9-Layer Test Strategy
1. **Unit & Domain:** Closed Journey/Stage state machine matrix, priority/aging math, numbering formatters, policy versioning.
2. **Integration (Testcontainers):** PostgreSQL 18 RLS/constraints, Flyway clean & upgrade, Keycloak JWT/PKCE/mTLS, REST & WebSocket.
3. **Concurrency & Race Stress:** 200 parallel `call-next` requests on 1 queue; 50 parallel kiosks issuing 10,000 local & global tokens; idempotent retries.
4. **Contract & SDK:** OpenAPI 3.1 backward compatibility, WebSocket `qms.v1` schema validation, HMAC webhook signature/replay verification, mock HMIS + Banking/Retail host tests.
5. **End-to-End (Playwright):** Full visitor journey (`Issue -> Queue -> Call -> Start -> Forward-Back -> Complete -> Next Area -> Display & Report`).
6. **Load & Soak (k6/Gatling):** 5x `RD-1` peak load test, 72-hour continuous soak test, 10,000-socket WebSocket reconnect storm.
7. **Chaos & Resilience:** Kill Valkey, fail over PostgreSQL primary, drop display LAN for 5 min, restart `qms-realtime-gateway`, test backup/PITR restore.
8. **Security & Adversarial:** Cross-tenant ID guessing, scope escalation, WebSocket topic guessing, webhook SSRF, SAST/DAST, independent Penetration Test.
9. **Accessibility & Hardware Lab:** Automated `axe` + manual screen-reader/keyboard WCAG 2.2 AA audit; physical test matrix of 58mm/80mm thermal printers (Devanagari raster print), Smart TVs, 4x4 call pads, and 7-segment bridges.

### 12.2 Formal Measurable Acceptance Criteria (`AC-01`–`AC-26`)

| ID | Category | Verifiable Acceptance Criterion |
|---|---|---|
| **AC-01** | Concurrency | 5+ kiosks issue 500 concurrent tokens: zero duplicates, strictly unique per scope, issuance p95 <= 250 ms. |
| **AC-02** | Idempotency | Retrying `POST /tokens` with identical `Idempotency-Key` returns original token and consumes zero extra numbers. |
| **AC-03** | Real-Time Display | Operator clicks `Call Next`: Master Display updates and plays visitor-language audio <= 500 ms (LAN) / <= 1 s (WAN). |
| **AC-04** | Call-Next Race | 200 concurrent `call-next` calls on one queue never reserve the same `stage_id` for two counters. |
| **AC-05** | Display Self-Heal | Disconnect Master Display network for 5 min during active calls: auto-reconnects, resyncs via `RESYNC`/`STATE_SNAPSHOT`, renders exact live state without manual reload. |
| **AC-06** | Multi-Stage Journey | 3-stage journey (`Registration -> Vitals -> Consultant`) auto-advances on each completion with independent stage timings and history. |
| **AC-07** | Skip & Forward-Back | Skipped token is retained, reported, and reinstated within policy window; Forward-Back returns token to sender queue at highest priority after destination completes. |
| **AC-08** | Counter Exclusion | Paused (on-break), closed, offline, or unmapped service point receives zero automatic allocations. |
| **AC-09** | Host Integration | Two heterogeneous mock hosts (HMIS appointments + Banking/Retail token push) integrate via OpenAPI 3.1 and receive signed HMAC webhooks on check-in/call/complete. |
| **AC-10** | Tenant Isolation | Tenant A credentials cannot read, mutate, or subscribe to any Tenant B API, WebSocket channel, cache entry, or report even when guessing valid UUIDs (`403`/`404`). |
| **AC-11** | Zero-Trust Auth | Forged JWT, wrong-realm JWT, or unregistered client is rejected with `401` on every REST endpoint and WebSocket handshake with zero data leaked. |
| **AC-12** | Scoped Authz | Client granted `token:issue` at Site A cannot read tokens or touch Site B (`403`). |
| **AC-13** | Fast Revocation | Revoking a client or device blocks its next API request and terminates all active WebSocket connections within **10 seconds**. |
| **AC-14** | Deny-by-Default | Build-time route scanner lists all endpoints; adding any route without an explicit authorization rule fails the CI pipeline. |
| **AC-15** | Security Audit & Replay | Every denied auth/authz attempt writes an audit log with client, resource, IP, and `traceId`; expired (>5 min) or tampered webhook signatures are rejected. |
| **AC-16** | Global Token Scale | With `GLOBAL` mode ON, 10 kiosks across 3 sites issue 10,000 concurrent tokens: zero duplicates tenant-wide, p95 <= 250 ms. |
| **AC-17** | Cross-Area Roaming | Roaming Global Token `G-042` completes Stage 1 (OPD), enters `ACTIVE_IDLE`, checks in at Lab & Pharmacy with the same number; only destination area displays call it; Cross-Area Concurrency Guard prevents simultaneous calls in two areas; report shows 1 unified visit. |
| **AC-18** | Runtime Toggle | Admin enables/disables Global Token Mode at 10:00 (with MFA step-up): pre-10:00 tokens keep original numbers; post-10:00 use new mode; toggling OFF/ON creates zero duplicates; `config.numbering.changed` webhook fires and audit records change. |
| **AC-19** | Global Scope Guard | Caller without `token:read:global` gets `403` on cross-site lookup; with scope, receives PII-free status/area only. `POST /tokens` with `numberScope=GLOBAL` returns `409` when disabled. |
| **AC-20** | Hardware Telemetry | Thermal printer paper-out triggers Manager Console alert <= 30 s and displays safe kiosk message; Hindi Devanagari ticket prints crisply via raster ESC/POS. |
| **AC-21** | SLA & Exports | Breaching wait/service benchmark triggers Manager pop-up + beeper and red highlighting in PDF/XLSX/CSV/DOCX exports. |
| **AC-22** | Transport & Migrations | Production enforces HTTPS/WSS with HSTS (no silent downgrade); Flyway creates clean DB and upgrades prior release without manual edits. |
| **AC-23** | Accessibility | Automated `axe` + manual audit passes WCAG 2.2 AA on consoles/PWA; kiosk achieves <= 4 taps with accessible mode. |
| **AC-24** | CI/CD & Scale | Pipeline builds, scans (zero Critical CVEs + SBOM + zero AGPLv3/proprietary license violations in default bundle), tests, and promotes immutable digest to Staging; `RD-1` passes 5x peak load test with zero correctness errors. |
| **AC-25** | Per-TDU Multilingual, Sync & Neural TTS | Four floor displays run independent language sets from the 6-language launch pack (EN/TA/HI/ML/TE/KN) simultaneously; display text and voice language remain strictly synchronized on every TDU; missing translation/audio gracefully falls back to English with zero errors; changing Floor 2 updates only Floor 2 in <= 2 s; Operator single-call voice override affects only that call; Operator Display Language Request alerts Manager and applies on 1-click approval; Mid-Day Global Token Guard blocks immediate toggle (`409`) when active tokens exist and schedules for next rollover; Neural TTS generates and caches clips with < 500 ms playback latency. |
| **AC-26** | Closed-LAN & Storage Portability | Full `DM-B` Offline Bundle installs and executes token issuance, Devanagari thermal printing, offline Neural TTS announcements, and live display updates inside an air-gapped LAN with **zero internet access** and zero external CDN calls; switching `BlobStoragePort` from SeaweedFS to another standard S3 endpoint (e.g., RustFS/Silo/licensed MinIO/AWS S3) via env vars works with zero code or DB changes. |

---

## 13. Phased Implementation Roadmap, Risks & Open Decisions Register

### 13.1 Security-First Implementation Roadmap (Indicative — Validate in Phase 0)

| Phase | Indicative Duration | Key Deliverables & Exit Gate |
|---|---|---|
| **Phase 0: Discovery & Foundations** | 4 weeks | Sign off Open Decisions (`DEC-01`–`DEC-16`); validate Java 25 / Spring Boot 4.2 / Angular 22 / PostgreSQL 18 / Flyway compatibility spike; STRIDE Threat Model; ADRs; OpenAPI 3.1 & WS `qms.v1` contracts; UX prototypes; Keycloak realm-as-code; CI/CD pipeline skeleton with route-auth scanner. |
| **Phase 1: Security Foundation (`P0`) + Core Engine (`P1`)** | 3–4 months | **Gate `P0`:** Application Registry + four-eyes approval, Keycloak OIDC/PKCE/mTLS/RFC 8628, PostgreSQL RLS, immutable audit, CI security gates (`AC-10`–`AC-15`). **Core `P1`:** Tenant/Site/Service/Counter config, two-level Journey/Stage engine, atomic numbering (`SERVICE`/`SITE`/`GLOBAL`), On-Demand Global Token + Cross-Area Roaming + concurrency guard, priority/aging scheduler, REST API v1, concurrency stress suite. |
| **Phase 2: Real-Time, Displays, Kiosk & Operator (`P2`)** | 2–3 months | Transactional Outbox + `qms-realtime-gateway` (`POST /ws/ticket`, `STATE_SNAPSHOT`/`RESYNC`), Selective Master Displays + multilingual audio/TTS, Touch Kiosk + Info Mode + Group Calling, signed Local Device Agent (58mm/80mm Devanagari raster printing, 4x4 call pad & 7-segment bridge), Operator Console + Doctor-Room Mode. |
| **Phase 3: Integrations, Supervision, Reports & Pilot (`P3`)** | 2–3 months | Appointment projection & check-in interleaving, HMAC-signed Webhooks + DLQ/replay, Manager Floor View + SLA escalation + Operator Chat, Central HQ wallboard, Digital Signage CMS + Emergency Broadcast, full MIS Reports + PDF/XLSX/CSV/DOCX exports, Offline Air-Gapped `DM-B` bundle, Pen-Test, **KCGMC (`RD-1`) Production Pilot**. |
| **Phase 4: Growth & Ecosystem (`P4`)** | 3 months | Virtual Queue & Visitor Tracking PWA (with SSE fallback), Multi-channel Notifications (SMS/WhatsApp/DLT), Dynamic ETA + ML forecasting, Post-Service Feedback (CSAT/NPS), Visual Journey Designer, Hybrid Edge Node (`DM-C`) with range leasing, Java/TS/Python SDKs & Developer Portal, BI Parquet export. |

### 13.2 Key Risks & Mitigations

| Risk | Severity | Mitigation |
|---|---|---|
| Bleeding-edge major versions (Java 25, Spring Boot 4.2, Angular 22, PG 18) library gaps | High | Mandatory Phase 0 compatibility spike; pin exact patch matrix & Gradle dependency verification before Sprint 1; keep Hexagonal SPIs clean. |
| Duplicate token numbers or double `call-next` under concurrency | Critical | PostgreSQL ACID atomic counters + unique DB constraints + `FOR UPDATE SKIP LOCKED` + 200-thread CI concurrency suite (`AC-01`, `AC-04`, `AC-16`). |
| Tenant isolation breach or leaked WebSocket credentials | Critical | PostgreSQL RLS (`SET LOCAL app.tenant_id`), one-time WS tickets (never JWT in URL), build-time route auth scanner, adversarial cross-tenant CI tests. |
| Display/Kiosk hardware heterogeneity & Devanagari printing failures | High | Chromium ES2022 display baseline, certified device lab, watchdog auto-reload, raster ESC/POS ticket rendering, native-reviewed Hindi audio clips. |
| Single point of failure at busy hospital OPD front door | High | HA active-active `DM-B` topology, graceful degradation (`NFR-AVL-003`), optional `DM-C` Edge Node, tablet PWA fallback for kiosks/call pads. |
| 10-year database bloat degrading queue latency | Medium | Day-1 monthly range partitioning + automated cold Parquet archival + pre-aggregated reporting rollups (`DR-003`, `DR-006`). |
| Scope creep from "any industry" vision | Medium | Strict domain-agnostic core; industry specifics via config, JSONB schemas, and SPIs—never hardcoded vertical branches. |

### 13.3 Locked Architectural & Business Decisions Register (`DEC-01`–`DEC-16` — All Confirmed)

| ID | Area | Status | Locked Decision |
|---|---|---|---|
| **DEC-01** | Deployment Topology | **LOCKED** | Single multi-tenant codebase & identical OCI images supporting both **On-Premise (`DM-B`, including zero-internet closed LAN)** and **Cloud (`DM-A` / `DM-D`)** purely by configuration. |
| **DEC-02** | Commercial Licensing | **LOCKED** | Service-Provider (`PLATFORM_ADMIN`) controlled Hybrid Tiered Subscription (`maxSites` + `maxActiveServicePoints` + feature entitlements + expiry grace banner), enforced via cryptographically signed offline Ed25519/RSA license file (`DM-B`) or SaaS plan (`DM-A`). |
| **DEC-03** | Host / HMIS Integration | **LOCKED** | Universal API-first **Host-Driven (Headless) + QMS-Native** contract: Host apps can both **issue** (`POST /tokens` returning token + formatted `printPayload`) and **call/operate** (`POST /call-next`, `recall`, `complete`, etc.) via REST API v1 + optional appointment check-in & signed HMAC webhooks; QMS drives displays, multilingual voice, SLA, and MIS. |
| **DEC-04** | Launch Languages & Sync Rule | **LOCKED** | **Release 1 Pack:** **English (`en`), Tamil (`ta`), Hindi (`hi`)** (mandatory core) + **Malayalam (`ml`), Telugu (`te`), Kannada (`kn`)** + unrestricted UTF-8/ICU extensibility for any language. **Mandatory Rule:** On every TDU, display text language and voice language MUST stay synchronized. **English (`en`)** is always the guaranteed zero-error fallback. |
| **DEC-05** | Global Token Scope & Guard | **LOCKED** | Default uniqueness boundary = `SITE` (`TENANT`-wide selectable). Configurable by `PLATFORM_ADMIN`, `TENANT_ADMIN`, and `SITE_MANAGER` (MFA step-up + audit). **Mid-Day Guard:** Immediate toggling blocked (`409 ACTIVE_TOKENS_PRESENT`) when active tokens exist and auto-scheduled for next business-day rollover (break-glass override for `PLATFORM_ADMIN`/`TENANT_ADMIN` only). |
| **DEC-06** | Business-Day Rollover | **LOCKED** | Configurable per Site (default `00:00` local IANA timezone; 24x7 sites can set e.g. `04:00`); `STRICT` sequential PostgreSQL counter by default (zero duplicates; rare rollback gaps acceptable). |
| **DEC-07** | Punctuality & No-Show | **LOCKED** | **100% configurable per Site/Service** (zero hardcoded rules), pre-seeded with advisable Balanced Defaults (`30m early / 15m late`, `2:1 interleave`, `3 recalls / 3m timeout`, `30m reinstatement`). |
| **DEC-08** | Forward-Back Fallback | **LOCKED** | Configurable per Site; default = auto-route with highest priority to another active counter mapped to the same Service, and alert Site Manager if none are active. |
| **DEC-09** | Non-PC & Custom Hardware | **LOCKED** | Primary = Browser/Tablet PWA (`Doctor-Room Mode`) + Raspberry Pi/SoC Browser Displays + direct **`qms.v1` JSON WebSocket** for custom embedded SoC LED displays; optional 4x4 Call Pad & 7-Segment Bridge plugin in Device Agent. |
| **DEC-10** | Audio Engine Strategy | **LOCKED** | **Hybrid via `AudioEnginePort` SPI:** Self-Hosted Offline Neural TTS container (Piper + AI4Bharat Indic-TTS for EN/TA/HI/ML/TE/KN) with permanent caching as default for `DM-B` + optional Cloud Neural TTS adapter (Google/Azure/Bhashini) for `DM-A` + pre-recorded English fallback. |
| **DEC-11** | Identity Federation | **LOCKED** | Local Keycloak user directory as default, with Keycloak's built-in AD/LDAP/SAML/OIDC federation configurable per tenant with zero custom code. |
| **DEC-12** | Closed-LAN Transport | **LOCKED** | **HTTPS/WSS (TLS 1.3)** default everywhere (with automated Internal CA cert script in `DM-B` bundle) + explicit opt-in startup flag for strictly isolated closed-LAN HTTP/WS where legacy/SoC devices require it (zero silent downgrade). |
| **DEC-13** | Privacy & Retention | **LOCKED** | Configurable per Tenant with DPDP 2023 / CERT-In defaults: PII-free core, 30d optional contact PII purge, 24m online events -> cold Parquet archive, 36m audit logs, >= 180d security logs, in-country/on-prem residency. |
| **DEC-14** | Notifications & DLT | **LOCKED** | Release 1 ships internal SMTP Email adapter for Manager/Admin operational alerts (SLA breach, printer paper-out) + `NotificationPort` SPI & consent/DLT schema hooks; visitor SMS/WhatsApp gateways activate in Phase 4 (client owns India DLT). |
| **DEC-15** | Hardware & Support Scope | **LOCKED** | Software-first product with vendor-neutral certified hardware specs, PLUS optional Turnkey Hardware / Custom SoC LED Display & 3-year CMC offered per contract. |
| **DEC-16** | Release 1 MVP Scope | **LOCKED** | **`P0` + `P1` + `P2` + `P3`** as Release 1 (complete, secure, production-ready QMS); **`P4`** (Virtual Queue PWA, SMS/WhatsApp Notifications, ML ETA, Feedback, Hybrid Edge `DM-C`, SDKs) in Growth phase. |

---

## 14. Complete Requirements Traceability Matrix (RTM)

| Source Reference | Requirement Summary | Unified SRS v3.0 Coverage |
|---|---|---|
| **KCGMC pp. 53–54** | OPD & 82 consultant rooms, 14 reg counters, 5 kiosks, 1,000–2,000 patients/day, HMIS appointment link | `FR-APT-001`–`005`, `FR-SVC-009`, `NFR-CAP-002`, Sec 3.2 |
| **KCGMC pp. 53, 55** | Patient categories (General, Ladies, Staff, Senior/Handicap) & priority override | `FR-CFG-003`, `FR-QE-002`, `FR-MGR-003` |
| **KCGMC pp. 54, 57, 59** | 2+ simultaneous token dispensers, 2+ selective Master LED displays, speakers | `FR-TKN-007`, `FR-DSP-001`–`005`, `NFR-CAP-002` |
| **KCGMC pp. 54, 55** | Bilingual English/Hindi GUI, language-aware printing & multilingual voice calls | `FR-I18N-001`–`003`, `FR-TKN-004`, `FR-DSP-005`–`006` |
| **KCGMC pp. 54, 55** | Single, multiple, nested services & multi-counter auto-advancing workflows | `FR-SVC-001`–`003`, Sec 5.2 |
| **KCGMC p. 54** | Unique daily alphanumeric tokens; admin-customizable ticket elements & idle messages | `FR-TKN-001`, `FR-TKN-008`, `FR-CFG-004`, Sec 5.3 |
| **KCGMC p. 55** | Dynamic counter definitions/timings, live display reflow, live algorithm tuning | `FR-CFG-002`, `FR-CFG-007`–`008`, `FR-DSP-004` |
| **KCGMC pp. 55–56** | Operator views, out-of-turn call, skip/retain, invoke idle counter, redirect/transfer, pause with break reason | `FR-OPR-001`–`006`, `FR-QE-003`–`007`, `FR-MGR-003` |
| **KCGMC p. 55** | Rush-hour group calling (2–4 tokens with subscripts), Info Kiosk, custom form collection | `FR-TKN-009`, `FR-TKN-013`, `FR-CFG-010` |
| **KCGMC pp. 55–56** | Operator-Manager chat, Floor View, token remarks chain, Internal Services (Type 1 & 2) | `FR-OPR-004`, `FR-OPR-010`, `FR-MGR-001`–`002`, `FR-SVC-006` |
| **KCGMC p. 56** | Single-click Complete & Call Next, Forward-Back with priority return, SLA benchmark delay alerts (pop-up + beeper + red highlight) | `FR-OPR-002`, `FR-QE-005`, `FR-MGR-004`, `FR-RPT-003` |
| **KCGMC pp. 56–57** | Central HQ (remote config, central signage/video/ticker, comparative/drill-down reports, backup/restore, live wallboard) | `FR-MGR-009`, `FR-DSP-007`–`008`, `FR-RPT-005`–`006`, `NFR-AVL-002` |
| **KCGMC pp. 56–59** | Browser/thin-client PCs, non-PC 4x4 call pads, 7-segment displays, 58mm thermal printer (50m/500 tickets) & fault alerts | `FR-OPR-001`, `FR-OPR-007`, `FR-DEV-002`, `FR-DEV-004`, `FR-DEV-008`, Sec 7.4 |
| **KCGMC p. 57** | Drill-down MIS reports, staffing optimization, exports to PDF/Excel/Word | `FR-RPT-001`–`008` |
| **KCGMC pp. 58–59** | 3-year maintenance, resident engineer, client-named licenses, hospital-scale proof | `SVC-001`–`005` |
| **All 4 Source SRS Docs** | On-Demand Global Token Generation & Cross-Area Roaming (runtime toggle, concurrency guard, `ACTIVE_IDLE`, effective-time rule, security scopes) | `FR-GLB-001`–`015`, Sec 5.2, Sec 7.1, `AC-16`–`AC-19` |
| **Doc 4 (Security-First)** | Zero-Trust Application Registry, four-eyes approval, one-time WS ticket, RFC 8628 pairing, MFA step-up, OWASP ASVS L2, DPDP/CERT-In, SBOM, Virtual Queue, Notifications, Feedback, Emergency Broadcast | `FR-SEC-001`–`018`, `FR-VQ`, `FR-NTF`, `FR-ETA`, `FR-FDB`, `FR-DSP-009`, `INT-WS-002`, `NFR-SEC`, `NFR-PRV` |
| **Doc 2 & Doc 3 (Core Eng)** | Two-Level Journey/Stage FSM, Transactional Outbox, Flyway Expand-and-Contract, Configurable HTTP/HTTPS, Java 25 / Spring Boot 4.2 / Angular 22 / PG 18 stack | Sec 4.3, Sec 5.2, `DR-001`–`007`, `NFR-SEC-002`, Sec 10 |
| **Unified v3.0/v3.1 (10-Yr)** | Hexagonal SPIs (`BlobStoragePort`, `AudioEnginePort`), 10-year permissive license hygiene (Valkey + Local Volume / SeaweedFS Apache 2.0, zero MinIO/AGPLv3), LTS upgrade cadence, Day-1 partitioning + Parquet archival, per-TDU independent languages + Operator request/approval workflow, offline/cloud Neural TTS, 100% closed-LAN `DM-B` bundle, CI-agnostic 9-stage gates | Sec 1.2, Sec 3.4, Sec 4.3–4.4, `FR-DSP-005`–`006`, `FR-OPR-011`, `FR-MGR-010`, `DR-003`, `DR-008`, `DEV-003`, `AC-25`–`AC-26` |

---

### Revision Log

| Version | Date | Summary of Changes |
|---|---|---|
| **3.0** | 2026-12-14 | Initial unified IEEE 29148:2018 SRS synthesizing all 4 source SRS PDFs and KCGMC 2015 baseline. |
| **3.1** | 2026-12-15 | Removed MinIO (license/archival risk) and introduced storage-agnostic `BlobStoragePort` (Local Volume default for closed-LAN `DM-B`, SeaweedFS `Apache 2.0` for HA S3, zero-code portability to RustFS/Silo/licensed MinIO/AWS S3); defaulted cache/Pub-Sub to **Valkey (`BSD-3-Clause`)**; added per-Display Unit (`TDU`) independent multi-language configuration + Operator single-call voice override & 1-click Manager approval workflow (`FR-OPR-011`, `FR-MGR-010`, `FR-DSP-005`); expanded Neural TTS SPI (`FR-DSP-006`) for offline self-hosted & cloud generation with pre-warming/caching; codified 100% zero-internet closed-LAN `DM-B` guarantee (`DEV-003`, `INT-UI-001`, `AC-25`, `AC-26`). |
| **3.2** | 2026-12-16 | **Locked all 16 Decisions (`DEC-01`–`DEC-16`):** Single multi-tenant codebase for `DM-A`/`DM-B`/`DM-D`; Service-Provider signed offline/SaaS licensing (`FR-CFG-011`); Host-Driven (Headless) + QMS-Native dual calling mode (`FR-APT-001`); 6-language launch pack (EN/TA/HI/ML/TE/KN) + Mandatory Voice-Display Language Sync + Zero-Error English Fallback (`FR-DSP-005`, `FR-I18N-001`); Global Token Mid-Day Change Guard (`FR-GLB-001`); 100% configurable punctuality/interleaving with advisable defaults (`FR-APT-003`); Forward-Back fallback (`FR-QE-005`); Custom Embedded SoC LED Display `qms.v1` JSON WebSocket (`FR-DSP-001`); Hybrid Offline/Cloud Neural TTS; Keycloak AD/LDAP/SAML federation; Closed-LAN TLS + opt-in HTTP; DPDP/CERT-In defaults; Release 1 SMTP operational alerts; `P0`–`P3` MVP scope. |

---

### Formal Sign-Off

| Role | Name | Approval / Decision | Date |
|---|---|---|---|
| **Product Owner** | | | |
| **Business Sponsor** | | | |
| **Solution Architect** | | | |
| **Security & Compliance Lead** | | | |
| **Engineering Lead** | | | |
| **QA & DevOps Lead** | | | |
