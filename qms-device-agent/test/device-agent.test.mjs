import assert from 'node:assert/strict';
import test from 'node:test';
import { buildGsV0RasterFrame, parsePrinterStatusRegister } from '../src/escpos-encoder.mjs';
import { encodeSevenSegmentFrame, mapKeypadCodeToAction } from '../src/legacy-bridge.mjs';
import { FailoverPrinterDispatcher, createDeviceAgentServer } from '../src/server.mjs';
import { PrinterTelemetryPoller } from '../src/telemetry-poller.mjs';

test('GAP-06 buildGsV0RasterFrame emits valid ESC @ + GS v 0 header + raster + auto-cut', () => {
  const raster = new Uint8Array([0xaa, 0x55, 0xff, 0x00]); // 2 bytes/row x 2 rows
  const frame = buildGsV0RasterFrame({
    bytesPerRow: 2,
    heightPx: 2,
    rasterBytes: raster,
    cutPaper: true,
  });

  // ESC @
  assert.deepEqual([...frame.slice(0, 2)], [0x1b, 0x40]);
  // GS v 0 m=0 xL=2 xH=0 yL=2 yH=0
  assert.deepEqual([...frame.slice(2, 10)], [0x1d, 0x76, 0x30, 0x00, 2, 0, 2, 0]);
  // Raster payload
  assert.deepEqual([...frame.slice(10, 14)], [0xaa, 0x55, 0xff, 0x00]);
  // Feed 4 lines + GS V 66 0 cut
  assert.deepEqual([...frame.slice(14)], [0x1b, 0x64, 0x04, 0x1d, 0x56, 0x42, 0x00]);
});

test('AC-20 DLE EOT printer hardware telemetry parser classifies PAPER_LOW, PAPER_OUT, COVER_OPEN', () => {
  assert.equal(parsePrinterStatusRegister(0x12, 0x12).health, 'OK');
  assert.equal(parsePrinterStatusRegister(0x1e, 0x12).health, 'PAPER_LOW');
  assert.equal(parsePrinterStatusRegister(0x72, 0x12).health, 'PAPER_OUT');
  assert.equal(parsePrinterStatusRegister(0x12, 0x16).health, 'COVER_OPEN');
});

test('backup printer failover triggers automatically when primary printer errors', async () => {
  const received = [];
  const dispatcher = new FailoverPrinterDispatcher(
    {
      async send() {
        throw new Error('USB_DISCONNECTED');
      },
    },
    {
      async send(frame) {
        received.push(frame);
        return { bytesWritten: frame.length, target: 'backup-tcp:9100' };
      },
    }
  );

  const frame = buildGsV0RasterFrame({
    bytesPerRow: 1,
    heightPx: 1,
    rasterBytes: new Uint8Array([0xff]),
  });
  const result = await dispatcher.print(frame);
  assert.equal(result.usedBackup, true);
  assert.equal(result.target, 'backup-tcp:9100');
  assert.equal(received.length, 1);
});

test('DEC-09 legacy RS-485 7-segment encoder computes valid XOR checksum and keypad mapping', () => {
  const frame = encodeSevenSegmentFrame('C-04', 'G042');
  assert.equal(frame[0], 0x02); // STX
  assert.equal(frame[frame.length - 1], 0x03); // ETX
  assert.equal(Buffer.from(frame.slice(1, 7)).toString('ascii'), '04G042');
  let expectedXor = 0;
  for (const b of frame.slice(1, 7)) expectedXor ^= b;
  assert.equal(frame[7], expectedXor);

  assert.equal(mapKeypadCodeToAction('K1'), 'CALL_NEXT');
  assert.equal(mapKeypadCodeToAction('K2'), 'RECALL');
});

test('localhost bridge rejects non-loopback origin and serves /print/raster on 127.0.0.1', async () => {
  const server = createDeviceAgentServer({ sessionToken: 'local-secret-123' });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const { port } = server.address();

  try {
    // Reject external origin
    const blocked = await fetch(`http://127.0.0.1:${port}/health`, {
      headers: { Origin: 'https://evil.example.com' },
    });
    assert.equal(blocked.status, 403);

    // Reject missing session token
    const unauth = await fetch(`http://127.0.0.1:${port}/health`, {
      headers: { Origin: 'http://localhost:4202' },
    });
    assert.equal(unauth.status, 401);

    // Accept valid print job from localhost kiosk
    const rasterBase64 = Buffer.from([0xaa, 0xff]).toString('base64');
    const printed = await fetch(`http://127.0.0.1:${port}/print/raster`, {
      method: 'POST',
      headers: {
        Origin: 'http://localhost:4202',
        'Content-Type': 'application/json',
        'X-Agent-Session-Token': 'local-secret-123',
      },
      body: JSON.stringify({
        bytesPerRow: 1,
        heightPx: 2,
        base64Raster: rasterBase64,
        cutPaper: true,
        tokenNumber: 'G-042',
      }),
    });
    assert.equal(printed.status, 200);
    const json = await printed.json();
    assert.equal(json.printed, true);
    assert.equal(json.tokenNumber, 'G-042');
    assert.equal(json.escPosBytes, 19);
  } finally {
    server.close();
  }
});

test('AC-20 PrinterTelemetryPoller posts CRITICAL PAPER_OUT alert to device telemetry endpoint', async () => {
  const captured = [];
  const poller = new PrinterTelemetryPoller({
    apiBaseUrl: 'https://qms.local',
    devicePublicId: 'dev-kiosk-01',
    deviceBearerToken: 'device-jwt-token',
    readStatusBytes: async () => ({ paperStatusByte: 0x72, offlineStatusByte: 0x12 }),
    fetchImpl: async (url, init) => {
      captured.push({ url, init });
      return { ok: true, status: 202 };
    },
  });

  const res = await poller.pollOnce();
  assert.equal(res.ok, true);
  assert.equal(res.eventCode, 'PAPER_OUT');
  assert.equal(res.severity, 'CRITICAL');
  assert.equal(captured[0].url, 'https://qms.local/api/v1/devices/dev-kiosk-01/telemetry');
  assert.equal(captured[0].init.headers.Authorization, 'Bearer device-jwt-token');
});
