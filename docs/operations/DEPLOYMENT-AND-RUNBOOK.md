# `oneQMS` Deployment, Closed-LAN `DM-B`, Embedded SoC & Operations Runbook (`SVC-003`)

---

## 1. Single-Codebase Deployment Topologies (`DEC-01`)

| Mode | Topology | Storage (`BlobStoragePort`) | TTS (`AudioEnginePort`) | Deploy Command |
|---|---|---|---|---|
| **`DM-A` / `DM-D`** | Cloud Multi-Tenant / Dedicated Kubernetes | `S3_COMPATIBLE` (AWS S3 / GCS / SeaweedFS) | Pre-warmed Neural / Cloud TTS | `helm upgrade --install oneqms qms-infra/helm/oneqms --atomic` |
| **`DM-B` Standard** | Closed-LAN On-Premise (Zero Internet) | `LOCAL_VOLUME` (Default) | `qms-tts-sidecar` (`--profile offline-tts`) | `bash deploy-dm-b.sh` (from air-gapped bundle) |
| **`DM-B` HA** | Closed-LAN On-Premise Multi-Node | `S3_COMPATIBLE` (`--profile ha-s3` SeaweedFS Apache 2.0) | `qms-tts-sidecar` | `docker compose -f compose.dm-b.yml --profile ha-s3 --profile offline-tts up -d` |

---

## 2. Building & Installing the Air-Gapped Closed-LAN `DM-B` Bundle (`AC-26`)

### Step A — On a Connected Build Server:
```bash
bash qms-infra/offline-bundle/pack-airgapped-bundle.sh 1.0.0 ./dist/oneqms-dm-b-1.0.0
```
Transfer `./dist/oneqms-dm-b-1.0.0` via USB / offline media to the closed-LAN hospital or bank server.

### Step B — On the Air-Gapped Target Server (Zero Internet):
```bash
export QMS_DB_USER=oneqms
export QMS_DB_PASSWORD='<strong-password>'
export KC_ADMIN_USER=admin
export KC_ADMIN_PASSWORD='<strong-password>'
export QMS_LAN_HOST=qms.hospital.local
bash deploy-dm-b.sh
```
The script verifies SHA-256 checksums, `docker load`s all OCI images offline, generates an Internal Root CA + TLS 1.3 LAN certificate (`generate-internal-ca.sh`), and starts the stack.

---

## 3. Docker Server Verification Suite
Run the full automated verification kit on any Linux/macOS Docker server:
```bash
bash qms-infra/scripts/verify-server-stack.sh
cd qms-backend && ./gradlew :qms-core-api:integrationTest --no-daemon
```

---

## 4. Embedded SoC `qms.v1.compact` Protocol Guide (`GAP-04`)
Custom LED/SoC displays with limited RAM negotiate subprotocol `qms.v1.compact` on `wss://{host}/ws/v1?ticket={singleUseTicket}&channel=tenant:{tid}:site:{sid}:display`.
Every pushed frame is strictly **< 512 bytes**:
```json
{"v":1,"t":"G-042","c":"DOC-2","s":"TOKEN_CALLED","l":"ta","seq":104}
```
On reconnect, send `{"type":"RESYNC","lastSeq":104}` to recover missed events automatically (`AC-05`).

---

## 5. Operator & Admin Quick Guide (English / हिन्दी)

- **Call Next / अगला बुलाएं:** Click **Call Next** (`Operator` tab or 1-tap `Doctor Room` tab). Optionally choose a **Single-Call Language Override** so both TV highlight card and spoken announcement switch together for that visitor (`GAP-01`).
- **Display Language Request / डिस्प्ले भाषा परिवर्तन अनुरोध:** Operators click **Request Display Language Change**; Site Managers approve in 1 click inside **TDU & Signage Studio** (`FR-OPR-011`).
- **Global Token Mode Mid-Day Guard:** Toggling Global Token Mode while active tokens > 0 safely returns `409 ACTIVE_TOKENS_PRESENT` and schedules activation automatically for `NEXT_ROLLOVER` (`GAP-08`).
- **Printer Paper-Out / पेपर समाप्त:** `qms-device-agent` detects paper-out via `DLE EOT` within 30s (`AC-20`), alerts the Manager Floor View, and switches to backup printer automatically if configured.

---

## 6. Two-Tier Backup, PITR DR & 10-Year Maintenance Cadence (`GAP-09`)
- **Cluster DR (RPO <= 5m, RTO <= 30m):** Run `bash qms-infra/scripts/backup-pg-pitr.sh /var/backups/oneqms/pg-pitr` on cron + continuous WAL archiving.
- **Per-Site Logical Backup:** `POST /api/v1/sites/{siteId}/backup` exports portable tenant/site configuration JSON safely for both `DM-A` and `DM-B`.
- **Storage Portability (`AC-26`):** Run `bash qms-infra/scripts/verify-s3-portability.sh` to validate zero-code S3 endpoint migration.
- **10-Year LTS Cadence (2026–2036):** Monthly backup restore & Trivy CVE rebuilds · Quarterly API client recertification (90-day inactivity check) · Semi-annual DR drill & LTS upgrades (Java 25 -> 29 -> 33, PostgreSQL 18 -> 20 -> 22) · Annual OWASP ASVS L2 pen-test.
