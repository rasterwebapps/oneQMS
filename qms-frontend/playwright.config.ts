// Playwright E2E + axe WCAG 2.2 AA configuration for staging/CI browser runs (AC-23)
const env = (globalThis as { process?: { env?: Record<string, string | undefined> } }).process?.env;

export default {
  testDir: './e2e',
  timeout: 30_000,
  retries: 1,
  use: {
    baseURL: env?.['QMS_WEB_URL'] || 'http://localhost:8080',
    trace: 'on-first-retry',
    screenshot: 'only-on-failure',
  },
};
