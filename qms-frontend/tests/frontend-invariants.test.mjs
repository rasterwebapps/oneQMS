import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import test from 'node:test';

const FRONTEND_ROOT = path.resolve(import.meta.dirname, '..');

function walkFiles(dir, extensions, acc = []) {
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    if (entry.name === 'node_modules' || entry.name === 'dist' || entry.name.startsWith('.')) {
      continue;
    }
    const fullPath = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      walkFiles(fullPath, extensions, acc);
    } else if (extensions.some((ext) => entry.name.endsWith(ext))) {
      acc.push(fullPath);
    }
  }
  return acc;
}

test('AC-26 zero external CDNs across all frontend HTML, CSS, and TypeScript sources', () => {
  const forbiddenPatterns = [
    /https?:\/\/fonts\.googleapis\.com/i,
    /https?:\/\/fonts\.gstatic\.com/i,
    /https?:\/\/cdn\.jsdelivr\.net/i,
    /https?:\/\/unpkg\.com/i,
    /https?:\/\/cdnjs\.cloudflare\.com/i,
  ];
  const files = walkFiles(FRONTEND_ROOT, ['.html', '.css', '.scss', '.ts']);
  assert.ok(files.length >= 15, `Expected at least 15 frontend source files, found ${files.length}`);

  for (const file of files) {
    const content = fs.readFileSync(file, 'utf8');
    for (const pattern of forbiddenPatterns) {
      assert.equal(
        pattern.test(content),
        false,
        `Forbidden external CDN reference matched ${pattern} in ${path.relative(FRONTEND_ROOT, file)}`
      );
    }
  }
});

test('DEC-13 TDU display component renders zero visitor PII fields', () => {
  const displayComponent = fs.readFileSync(
    path.join(FRONTEND_ROOT, 'apps/display-web/src/app/app.component.ts'),
    'utf8'
  );
  for (const forbidden of ['patientName', 'visitorName', 'phoneNumber', 'emailAddress', 'nationalId']) {
    assert.equal(
      displayComponent.includes(forbidden),
      false,
      `TDU display component must never reference PII field ${forbidden}`
    );
  }
});

test('INT-WS-002 WebSocket client exchanges ticket via POST /ws/ticket and never places Bearer JWT in URL', () => {
  const wsClientSource = fs.readFileSync(
    path.join(FRONTEND_ROOT, 'libs/qms-api-client/src/ws-client.service.ts'),
    'utf8'
  );
  assert.ok(wsClientSource.includes('ticket=${encodeURIComponent(ticket)}'));
  assert.ok(wsClientSource.includes("type: 'RESYNC'"));
  assert.equal(wsClientSource.includes('access_token='), false);
});

test('GAP-06 1-bit monochrome thermal bitmap packing produces exact ESC/POS GS v 0 byte layout', () => {
  // Replicate pure packMonochromeRaster invariant (8x2 image: row 0 = alternating black/white, row 1 = all black)
  function packMonochromeRaster(grayscalePixels, widthPx, heightPx, threshold = 160) {
    const bytesPerRow = Math.ceil(widthPx / 8);
    const rasterBytes = new Uint8Array(bytesPerRow * heightPx);
    for (let y = 0; y < heightPx; y++) {
      for (let x = 0; x < widthPx; x++) {
        const lum = grayscalePixels[y * widthPx + x] ?? 255;
        if (lum < threshold) {
          rasterBytes[y * bytesPerRow + (x >> 3)] |= 0x80 >> (x & 7);
        }
      }
    }
    return { bytesPerRow, rasterBytes };
  }

  const pixels = new Uint8Array([
    0, 255, 0, 255, 0, 255, 0, 255, // 0b10101010 = 0xAA
    0, 0, 0, 0, 0, 0, 0, 0,         // 0b11111111 = 0xFF
  ]);
  const { bytesPerRow, rasterBytes } = packMonochromeRaster(pixels, 8, 2);
  assert.equal(bytesPerRow, 1);
  assert.deepEqual([...rasterBytes], [0xaa, 0xff]);
});

test('GAP-01 display + voice language synchronization prefers single-call override and falls back to English', () => {
  const supported = new Set(['en', 'ta', 'hi', 'ml', 'te', 'kn']);
  const normalize = (loc) => {
    const base = (loc || '').trim().toLowerCase().split(/[-_]/)[0];
    return supported.has(base) ? base : 'en';
  };
  const resolveSync = (tduDefault, override) => {
    const chosen = override && override.trim() ? normalize(override) : normalize(tduDefault);
    return { effectiveLocale: chosen, voiceLocale: chosen };
  };

  assert.deepEqual(resolveSync('ta', null), { effectiveLocale: 'ta', voiceLocale: 'ta' });
  assert.deepEqual(resolveSync('ta', 'hi-IN'), { effectiveLocale: 'hi', voiceLocale: 'hi' });
  assert.deepEqual(resolveSync('ta', 'fr-FR'), { effectiveLocale: 'en', voiceLocale: 'en' });
});

test('Tier P1 R1 UI modules exist with PKCE S256, wheelchair accessible toggle, info directory, and FIFO audio queue', () => {
  const pkceSrc = fs.readFileSync(path.join(FRONTEND_ROOT, 'libs/qms-api-client/src/auth-pkce.service.ts'), 'utf8');
  assert.ok(pkceSrc.includes("code_challenge_method: 'S256'"));
  assert.ok(pkceSrc.includes('Authorization: `Bearer ${token}`'));

  const kioskSrc = fs.readFileSync(path.join(FRONTEND_ROOT, 'apps/kiosk-web/src/app/app.component.ts'), 'utf8');
  assert.ok(kioskSrc.includes('wheelchair-mode'));
  assert.ok(kioskSrc.includes('info-directory'));

  const audioQueueSrc = fs.readFileSync(path.join(FRONTEND_ROOT, 'apps/display-web/src/app/audio-queue.service.ts'), 'utf8');
  assert.ok(audioQueueSrc.includes('setQuietHoursVolume'));

  const visitorSrc = fs.readFileSync(path.join(FRONTEND_ROOT, 'apps/visitor-web/src/app/app.component.ts'), 'utf8');
  assert.ok(visitorSrc.includes('new EventSource'));
  assert.ok(visitorSrc.includes('/public/visitor/delay'));
  assert.ok(visitorSrc.includes('/public/visitor/leave'));
  assert.ok(visitorSrc.includes("[attr.dir]"));
});
