# Embedded SoC WebSocket Protocol Guide — `qms.v1.compact` (`GAP-04`)

> **Target Hardware:** Low-RAM Wi-Fi/Ethernet SoCs (ESP32, STM32, Cortex-M, LED Token Boards, 7-Segment Controllers) with `< 64 KB` RAM budgets and zero external internet access (`DM-B`).

---

## 1. Pre-Provisioned Device Authentication
1. Register the SoC in `oneQMS` via `POST /api/v1/devices` with `provisioningMode: "PRE_PROVISIONED_SOC"` and `deviceType: "SOC_LED"`.
2. Provision the device's OAuth2 client certificate (mTLS) or `private_key_jwt` credentials in Keycloak (`oneqms` realm).
3. Exchange the short-lived Device Bearer JWT for a single-use 30-second WebSocket ticket (zero JWTs in URLs — `INT-WS-002`):
   ```http
   POST /api/v1/ws/ticket HTTP/1.1
   Authorization: Bearer <device-jwt>
   ```
   Response:
   ```json
   {
     "ticket": "<opaque-single-use-ticket>",
     "expiresInSeconds": 30,
     "wsEndpoint": "/ws/v1",
     "supportedSubProtocols": ["qms.v1", "qms.v1.compact"]
   }
   ```

---

## 2. Sub-Protocol Negotiation & Compact Frame Contract (`< 512 Bytes`)
Connect with RFC 6455 header `Sec-WebSocket-Protocol: qms.v1.compact`:
```text
wss://<qms-host>/ws/v1?ticket=<opaque-ticket>
```

Subscribe to the site display channel:
```json
{"op":"SUB","ch":"tenant:1:site:1:display"}
```

Server emits compact frames strictly **under 512 bytes** (enforced by `CompactWsFrame.java`):
```json
{"v":1,"s":42,"t":"CALL","k":"A-014","c":"SP-1","l":"en","e":0}
```

| Field | Meaning | Example |
|---|---|---|
| `v` | Protocol version | `1` |
| `s` | Monotonic per-channel sequence (`seq`) | `42` |
| `t` | Event code (`CALL`, `UPD`, `SNAP`, `EMRG`, `CLR`) | `"CALL"` |
| `k` | Token number (zero PII — `DEC-13`) | `"A-014"` |
| `c` | Service point / counter code | `"SP-1"` |
| `l` | Synchronized display+voice ISO-639-1 code (`GAP-01`) | `"ta"` |
| `e` | Emergency override flag (`0` = normal, `1` = emergency) | `0` |

---

## 3. Reconnect, Sequence Gap Recovery & Revocation
- Track the last processed `s` (`lastSeq`). On reconnect, request missed events:
  ```json
  {"op":"RESYNC","ch":"tenant:1:site:1:display","lastSeq":42}
  ```
- If `lastSeq` is outside the gateway ring buffer, the server replies with `STATE_SNAPSHOT`.
- If the device is revoked (`POST /api/v1/devices/{id}/revoke`), `qms-realtime-gateway` terminates the WebSocket with close code `4003` within **10 seconds** (`AC-13`).
- For legacy RS-485 7-segment displays or 4x4 call pads, use `qms-device-agent/src/legacy-bridge.mjs` (`DEC-09`) with XOR-checksum framing (`STX + PAYLOAD + XOR + ETX`).
