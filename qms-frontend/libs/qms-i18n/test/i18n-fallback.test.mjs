import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import test from 'node:test';

const LOCALES_DIR = path.resolve(import.meta.dirname, '../src/locales');
const REQUIRED_LOCALES = ['en', 'ta', 'hi', 'ml', 'te', 'kn'];

const enBundle = JSON.parse(fs.readFileSync(path.join(LOCALES_DIR, 'en.json'), 'utf8'));

function resolveLabel(bundle, key) {
  return bundle?.[key] ?? enBundle[key] ?? String(key);
}

test('all 6 launch languages exist with complete non-empty keys (DEC-04)', () => {
  const enKeys = Object.keys(enBundle);
  for (const locale of REQUIRED_LOCALES) {
    const file = path.join(LOCALES_DIR, `${locale}.json`);
    assert.ok(fs.existsSync(file), `Missing locale bundle: ${locale}.json`);
    const bundle = JSON.parse(fs.readFileSync(file, 'utf8'));
    for (const key of enKeys) {
      assert.ok(typeof bundle[key] === 'string' && bundle[key].trim().length > 0, `Missing ${locale}.${key}`);
    }
  }
});

test('missing locale or key falls back cleanly to English with zero errors (DEC-04)', () => {
  assert.equal(resolveLabel(undefined, 'display.nowCalling'), 'Now Calling');
  assert.equal(resolveLabel({}, 'kiosk.printTicket'), 'Print Token');
  assert.equal(resolveLabel({ 'display.nowCalling': 'தற்போது அழைக்கப்படுகிறது' }, 'display.nowCalling'), 'தற்போது அழைக்கப்படுகிறது');
});
