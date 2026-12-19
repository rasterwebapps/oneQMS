# oneQMS Real-Time WebSocket Protocol (`qms.v1` & `qms.v1.compact`)

## 1. Connection & Ticket Authentication (`INT-WS-002`)
1. Client exchanges its Bearer JWT or Device credential via `POST /api/v1/ws/ticket`.
2. Backend issues a single-use, 30-second opaque ticket.
3. Client connects to `wss://{host}/ws/v1?ticket=<one-time-ticket>` negotiating sub-protocol:
   - `qms.v1` — Full JSON protocol for Browser Displays (`display-web`), Consoles, and Raspberry Pi displays.
   - `qms.v1.compact` — Lightweight (< 512 bytes/frame) JSON protocol for custom embedded SoC LED displays (`GAP-04`).
4. Long-lived JWTs or API keys in query strings are **strictly forbidden**. Revoking a client/device closes active sockets within **10 seconds** (`AC-13`).

## 2. Standard `qms.v1` Envelope
```json
{
  "v": 1,
  "eventId": "0194f2a8-7c10-7b3e-9a12-4c8d1e2f3a4b",
  "type": "TOKEN_CALLED",
  "channel": "tenant:1:site:1:display:10",
  "seq": 18290,
  "ts": "2026-12-16T09:15:30Z",
  "traceId": "4bf92f3577b34da6a3ce929d0e0e4736",
  "payload": {
    "tokenNumber": "G-042",
    "counterCode": "DR-03",
    "counterLabel": { "en": "Doctor Room 3", "ta": "மருத்துவர் அறை 3" },
    "overrideLanguage": null,
    "audioClips": ["tenants/1/audio/ta/clause1_G-042.mp3", "tenants/1/audio/ta/clause2_DR-03.mp3"]
  }
}
```

## 3. Compact `qms.v1.compact` Frame (< 512 Bytes — Custom Embedded SoCs)
```json
{"v":1,"t":"G-042","c":"DR-03","s":"CALLED","l":"ta","seq":18290}
```

## 4. Resilience & Recovery (`INT-WS-005`)
- Heartbeat every 20s (`PING`/`PONG`). Reconnect with jittered exponential backoff (`1s -> 2s -> 4s -> max 30s`).
- On reconnect, client sends `{"type":"RESYNC","channel":"...","lastSeq":18290}`; server replays missed events or sends `STATE_SNAPSHOT`.
