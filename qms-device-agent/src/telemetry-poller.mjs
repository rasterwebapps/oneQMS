import { parsePrinterStatusRegister } from './escpos-encoder.mjs';

/**
 * Continuous 30-second Printer Hardware Telemetry Poller (AC-20, FR-DEV-008).
 * Reads ESC/POS DLE EOT status registers and pushes fault/heartbeat/OFFLINE telemetry to
 * POST /api/v1/devices/{devicePublicId}/telemetry within <= 30 seconds.
 */
export class PrinterTelemetryPoller {
  constructor({
    apiBaseUrl,
    devicePublicId,
    deviceBearerToken,
    readStatusBytes,
    fetchImpl = fetch,
    intervalMs = 30_000,
  }) {
    this.apiBaseUrl = apiBaseUrl.replace(/\/+$/, '');
    this.devicePublicId = devicePublicId;
    this.deviceBearerToken = deviceBearerToken;
    this.readStatusBytes = readStatusBytes;
    this.fetchImpl = fetchImpl;
    this.intervalMs = intervalMs;
    this.timer = null;
  }

  async pollOnce() {
    let eventCode;
    let severity;
    let details;

    try {
      const { paperStatusByte, offlineStatusByte } = await this.readStatusBytes();
      const status = parsePrinterStatusRegister(paperStatusByte, offlineStatusByte);
      eventCode = status.health === 'OK' ? 'HEARTBEAT' : status.health;
      severity =
        status.health === 'PAPER_OUT' || status.health === 'COVER_OPEN' || status.health === 'OFFLINE'
          ? 'CRITICAL'
          : status.health === 'PAPER_LOW'
            ? 'WARN'
            : 'INFO';
      details = {
        paperOut: status.paperOut,
        paperLow: status.paperLow,
        coverOpen: status.coverOpen,
      };
    } catch (hwErr) {
      // AC-20: Hardware disconnect/timeout pushes CRITICAL OFFLINE alert
      eventCode = 'OFFLINE';
      severity = 'CRITICAL';
      details = { reason: String(hwErr?.message || hwErr) };
    }

    const payload = { eventCode, severity, details };
    const url = `${this.apiBaseUrl}/api/v1/devices/${encodeURIComponent(this.devicePublicId)}/telemetry`;
    const response = await this.fetchImpl(url, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${this.deviceBearerToken}`,
      },
      body: JSON.stringify(payload),
    });

    return {
      ok: response.ok,
      httpStatus: response.status,
      eventCode,
      severity,
    };
  }

  start() {
    if (this.timer) return;
    void this.pollOnce().catch(() => undefined);
    this.timer = setInterval(() => {
      this.pollOnce().catch(() => {
        // Resilient to transient LAN blips — retries on next 30s tick
      });
    }, this.intervalMs);
  }

  stop() {
    if (this.timer) {
      clearInterval(this.timer);
      this.timer = null;
    }
  }
}
