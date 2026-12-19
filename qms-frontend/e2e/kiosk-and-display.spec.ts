import { expect, test } from '@playwright/test';

/**
 * Release 1 Browser E2E Verification — Kiosk & Master Display (AC-03, AC-23, AC-25, AC-26).
 * Runs against nginx-served production builds (console/display/kiosk/visitor).
 */
test.describe('Kiosk & Master Display E2E (P2)', () => {
  test('Kiosk renders 4-tap service tiles, wheelchair height mode, Info directory, and 6-language switcher', async ({ page }) => {
    await page.goto('/kiosk/');
    await expect(page.locator('main[aria-label="Self-Service Kiosk"]')).toBeVisible();
    await expect(page.locator('.service-tile')).toHaveCount(4);

    // WCAG 2.2 AA Accessible Height (wheelchair) toggle
    const accessBtn = page.getByRole('button', { name: /Accessible Height/i });
    await accessBtn.click();
    await expect(page.locator('.kiosk-shell.wheelchair-mode')).toBeVisible();

    // Built-in Information Kiosk Directory (FR-TKN-009)
    await page.getByRole('button', { name: /Directory \/ Info/i }).click();
    await expect(page.locator('section[aria-label="Built-In Information Kiosk Directory"]')).toBeVisible();
    await page.getByRole('button', { name: /Back to Tokens/i }).click();

    // 6-language launch pack switcher (EN, TA, HI, ML, TE, KN)
    await expect(page.locator('qms-language-switcher button')).toHaveCount(6);
    await page.locator('qms-language-switcher button', { hasText: 'தமிழ்' }).click();
    await expect(page.locator('.kiosk-shell')).toHaveAttribute('lang', 'ta');
  });

  test('Master Display renders multi-section token grid with zero visitor PII', async ({ page }) => {
    await page.goto('/display/');
    await expect(page.locator('.tdu-screen')).toBeVisible();
    await expect(page.locator('section[aria-label="Live Token Sections"] .section-card')).toHaveCount(2);

    const bodyText = await page.locator('body').innerText();
    expect(bodyText).not.toMatch(/patientName|phoneNumber|emailAddress|nationalId/i);
  });
});
