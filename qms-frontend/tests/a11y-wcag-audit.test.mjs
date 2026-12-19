import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import test from 'node:test';

const FRONTEND_ROOT = path.resolve(import.meta.dirname, '..');

test('AC-23 WCAG 2.2 AA accessibility invariants across Console, Display, Kiosk, and Visitor apps', () => {
  const checks = [
    { file: 'apps/console-web/src/app/operator/operator-console.component.ts', required: ['aria-live="polite"', 'role="toolbar"', 'min-height: 48px'] },
    { file: 'apps/console-web/src/app/manager/manager-floor-view.component.ts', required: ['role="alert"', 'aria-label="Manager Real-Time Floor View"'] },
    { file: 'apps/display-web/src/app/app.component.ts', required: ['role="alert"', 'aria-live="assertive"', '[attr.lang]'] },
    { file: 'apps/kiosk-web/src/app/app.component.ts', required: ['min-height: 76px', 'wheelchair-mode', 'aria-live="assertive"'] },
    { file: 'apps/visitor-web/src/app/app.component.ts', required: ['aria-label="Live Virtual Token Tracker"', 'min-height: 48px'] },
    { file: 'libs/qms-ui/src/components/language-switcher.component.ts', required: ['role="group"', 'aria-pressed', 'focus-visible'] },
  ];

  for (const { file, required } of checks) {
    const content = fs.readFileSync(path.join(FRONTEND_ROOT, file), 'utf8');
    // Positive tabindex breaks keyboard navigation order (WCAG 2.4.3)
    assert.equal(/tabindex\s*=\s*["'][1-9]/i.test(content), false, `Forbidden positive tabindex in ${file}`);
    for (const token of required) {
      assert.ok(content.includes(token), `Missing WCAG token '${token}' in ${file}`);
    }
  }
});
