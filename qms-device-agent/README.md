# qms-device-agent (Signed Local Edge Bridge — MSI / DEB)

## Responsibilities (`FR-DEV-004`, `FR-DEV-008`, `GAP-06`)
1. **`localhost-server/`:** Listens strictly on `127.0.0.1` with origin allow-list and per-session token (never network-exposed).
2. **`escpos-printer/`:** Receives pre-shaped 1-bit monochrome bitmaps (~8 KB) from `kiosk-web` and streams direct ESC/POS `GS v 0` + auto-cut to USB/Serial/Ethernet 58mm/80mm thermal printers (bypassing OS print spoolers for ~1s total print speed), with backup-printer failover and local retry queue.
3. **`telemetry-poller/`:** Continuously polls printer hardware status registers (`PAPER_LOW`, `PAPER_OUT`, `PAPER_JAM`, `COVER_OPEN`, `OFFLINE`) and pushes alerts to `POST /api/v1/devices/{id}/telemetry` within 30s (`AC-20`).
4. **`legacy-bridge-plugin/`:** Optional adapter translating `qms.v1` WebSocket events to RS-485/USB/IP for 4x4 physical call pads and 4" 3-digit 7-segment displays (`DEC-09`).
