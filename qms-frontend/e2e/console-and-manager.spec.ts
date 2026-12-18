import { expect, test } from '@playwright/test';

/**
 * Release 1 Browser E2E Verification — Operations, Manager, Admin & MIS Console (P1–P3, AC-21, AC-23).
 */
test.describe('Operations, Manager, Admin & MIS Console E2E', () => {
  test('Console navigates across all 7 operational workspaces with accessible landmarks', async ({ page }) => {
    await page.goto('/console/');
    await expect(page.locator('nav[aria-label="Console Workspace Navigation"]')).toBeVisible();

    // 1. Operator Console (default)
    await expect(page.getByRole('button', { name: /Complete & Call Next/i })).toBeVisible();

    // 2. 1-Tap Desk (Doctor / Specialist Tablet Mode)
    await page.getByRole('button', { name: '1-Tap Desk' }).click();
    await expect(page.locator('section[aria-label="1-Tap Service Desk Tablet Mode"]')).toBeVisible();

    // 3. Manager Floor & Chat + Emergency Broadcast + Webhook DLQ Replay
    await page.getByRole('button', { name: 'Floor & Chat' }).click();
    await expect(page.locator('section[aria-label="Manager Real-Time Floor View"]')).toBeVisible();
    await expect(page.locator('section[aria-label="Operator-Manager Live Chat"]')).toBeVisible();
    await expect(page.locator('section[aria-label="Emergency Display Override"]')).toBeVisible().catch(async () => {
      await expect(page.locator('section[aria-label="Emergency Broadcast Control"]')).toBeVisible();
    });

    // 4. TDU & Signage Studio
    await page.getByRole('button', { name: 'TDU & Signage' }).click();
    await expect(page.locator('qms-tdu-layout-studio')).toBeVisible();

    // 5. Admin & Security (Sites, Services, Counters, Global Policy, License, App Registry)
    await page.getByRole('button', { name: 'Admin & Security' }).click();
    await expect(page.locator('section[aria-label="Admin and Security Configuration Console"]')).toBeVisible();
    await expect(page.getByText(/Application Registry/i)).toBeVisible();
    await expect(page.getByText(/Global Token Mode Toggle/i)).toBeVisible();

    // 6. Central HQ
    await page.getByRole('button', { name: 'Central HQ' }).click();
    await expect(page.locator('section[aria-label="Central Monitoring HQ Wallboard"]')).toBeVisible();

    // 7. MIS & SLA Dashboard
    await page.getByRole('button', { name: 'MIS & SLA' }).click();
    await expect(page.locator('section[aria-label="MIS Reporting Dashboard"]')).toBeVisible();
    await expect(page.getByRole('button', { name: /PDF \(Red SLA\)/i })).toBeVisible();
  });
});
