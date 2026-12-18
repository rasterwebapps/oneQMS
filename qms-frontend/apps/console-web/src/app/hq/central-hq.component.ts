import { Component, inject, signal } from '@angular/core';
import { QmsApiService, SiteSummary } from '@oneqms/api-client';
import { StatusBadgeComponent } from '@oneqms/ui';

/**
 * Central Monitoring HQ Multi-Site Wallboard & Per-Site Logical Backup Export (FR-MGR-009, FR-CFG-009, GAP-09).
 */
@Component({
  selector: 'qms-central-hq',
  standalone: true,
  imports: [StatusBadgeComponent],
  template: `
    <section aria-label="Central Monitoring HQ Wallboard" class="hq-panel">
      <header class="hq-header">
        <div>
          <h2>Central Monitoring HQ — Multi-Site Live Wallboard</h2>
          <p class="sub">Comparative cross-site status &amp; 1-click logical site backup export</p>
        </div>
        <div class="hq-actions">
          <button type="button" class="btn" (click)="loadSites()">Refresh Sites</button>
          <button type="button" class="btn primary" (click)="exportSiteCloneJson()">
            Export Site Backup JSON (GAP-09)
          </button>
        </div>
      </header>

      <div class="site-grid">
        @for (s of sites(); track s.publicId) {
          <article class="site-card">
            <header class="site-top">
              <strong>{{ s.name }} ({{ s.code }})</strong>
              <qms-status-badge [label]="s.active ? 'ACTIVE' : 'INACTIVE'" [severity]="s.active ? 'ok' : 'warn'" />
            </header>
            <p>Timezone: <strong>{{ s.ianaTimezone }}</strong></p>
            <p>Rollover: <strong>{{ s.businessDayRolloverTime }}</strong></p>
          </article>
        } @empty {
          <p class="sub">No sites loaded yet. Sign in and click Refresh Sites to load tenant sites.</p>
        }
      </div>

      @if (exportPreview()) {
        <pre class="json-box">{{ exportPreview() }}</pre>
      }
    </section>
  `,
  styles: `
    .hq-panel { background: #ffffff; border: 1px solid #cbd5e1; border-radius: 12px; padding: 1.5rem; display: grid; gap: 1rem; }
    .hq-header { display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 1rem; }
    .hq-actions { display: flex; gap: 0.5rem; flex-wrap: wrap; }
    .sub { margin: 0.25rem 0 0; color: #475569; }
    .site-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(260px, 1fr)); gap: 1rem; }
    .site-card { background: #f8fafc; border: 1px solid #cbd5e1; border-radius: 10px; padding: 1rem; }
    .site-top { display: flex; justify-content: space-between; align-items: center; margin-bottom: 0.5rem; }
    .btn { min-height: 44px; padding: 0.5rem 1rem; border-radius: 8px; border: 1px solid #94a3b8; background: #ffffff; font-weight: 700; cursor: pointer; }
    .btn.primary { border: none; background: #1d4ed8; color: #ffffff; }
    .json-box { background: #0f172a; color: #e2e8f0; padding: 1rem; border-radius: 8px; overflow-x: auto; font-size: 0.85rem; }
  `,
})
export class CentralHqComponent {
  private readonly api = inject(QmsApiService);
  readonly sites = signal<SiteSummary[]>([]);
  readonly exportPreview = signal('');

  constructor() {
    this.loadSites();
  }

  loadSites(): void {
    this.api.listSites().subscribe({
      next: (list) => this.sites.set(list),
      error: () => {
        // Keep current list when unauthenticated
      },
    });
  }

  exportSiteCloneJson(): void {
    const first = this.sites()[0];
    if (!first) {
      this.exportPreview.set(JSON.stringify({ message: 'No active site selected for export.' }, null, 2));
      return;
    }
    this.api.exportSiteLogicalBackup(first.publicId).subscribe({
      next: (backup) => this.exportPreview.set(JSON.stringify(backup, null, 2)),
      error: () => this.exportPreview.set(JSON.stringify({ error: 'Failed to export site backup.' }, null, 2)),
    });
  }
}
