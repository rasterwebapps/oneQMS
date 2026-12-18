# oneQMS — Centralized Multi-Tenant Queue & Token Management Platform

> **Security-First · Domain-Agnostic · Multi-Tenant · 10-Year Longevity Architecture (2026–2036)**
> Single codebase serving **Cloud Multi-Tenant SaaS (`DM-A`)**, **Dedicated Cloud (`DM-D`)**, and **Zero-Internet Closed-LAN On-Premise (`DM-B`)**.

## Repository Structure

| Directory | Purpose | Stack |
|---|---|---|
| [`qms-backend/`](qms-backend/) | Core Modular Monolith API (`qms-core-api`), Real-Time WebSocket Gateway (`qms-realtime-gateway`), Architecture & Security Route Scanner (`qms-arch-tests`) | Java 25 LTS, Spring Boot 4.2.0 (`Spring Modulith`), PostgreSQL 18 + Flyway, Keycloak, Valkey, `BlobStoragePort` (Local / SeaweedFS S3) |
| [`qms-frontend/`](qms-frontend/) | Role-based Web Consoles (`console-web`), Master/Counter Displays (`display-web`), <=4-Tap Touch Kiosk (`kiosk-web`), Visitor PWA (`visitor-web` [P4]), Shared WCAG 2.2 AA UI & 6-Script i18n | Angular 22 (Standalone, Signals, Zoneless, Strict TS), 100% Self-Hosted Noto Sans (EN/TA/HI/ML/TE/KN) |
| [`qms-device-agent/`](qms-device-agent/) | Signed local MSI/DEB bridge (`127.0.0.1`), direct ESC/POS `GS v 0` thermal printing, printer telemetry, optional 4x4 call pad & 7-segment bridge | Native / Signed Desktop Service |
| [`qms-tts-sidecar/`](qms-tts-sidecar/) | Optional offline Neural TTS container (`DM-B` closed LAN) with `-16 LUFS` loudness normalization | Piper ONNX + AI4Bharat Indic-TTS |
| [`qms-infra/`](qms-infra/) | Docker Compose (`dev` & `DM-B`), Offline Air-Gapped Bundle + Internal CA TLS script, Kubernetes Helm chart, Keycloak realm-as-code, 9-stage CI/CD | Docker, Helm, Keycloak, Prometheus/Grafana |
| [`docs/`](docs/) | Authoritative Locked SRS v3.2, Gap & Impact Analysis, Phase-by-Phase Plan, ADRs, OpenAPI 3.1 & WebSocket `qms.v1` Contracts | Markdown, OpenAPI 3.1 |

## Authoritative Documentation
- **AI Agent & Engineering Guide:** [`AGENTS.md`](AGENTS.md)
- **Architecture Decision Records:** [`docs/adr/ADR-001-tech-stack-and-license-hygiene.md`](docs/adr/ADR-001-tech-stack-and-license-hygiene.md)
- **OpenAPI 3.1 Contract:** [`docs/contracts/openapi.yaml`](docs/contracts/openapi.yaml)
- **WebSocket `qms.v1` & `qms.v1.compact` Protocol:** [`docs/contracts/websocket-qms-v1.md`](docs/contracts/websocket-qms-v1.md)
- **STRIDE Threat Model:** [`docs/security/STRIDE-threat-model.md`](docs/security/STRIDE-threat-model.md)
- **Deployment & Operations Runbook:** [`docs/operations/DEPLOYMENT-AND-RUNBOOK.md`](docs/operations/DEPLOYMENT-AND-RUNBOOK.md)

## Quick Start (Local Development)
```bash
# 1. Start local backing services (PostgreSQL 18, Valkey, Keycloak, SeaweedFS)
docker compose -f qms-infra/docker-compose/compose.dev.yml up -d

# 2. Verify backend build, ArchUnit & Deny-by-Default Route Scanner
cd qms-backend && ./gradlew check

# 3. Verify frontend workspace
cd qms-frontend && npm install && npm run typecheck && npm run build
```
