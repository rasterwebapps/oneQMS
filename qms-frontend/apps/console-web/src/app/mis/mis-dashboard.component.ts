import { Component, inject, signal } from '@angular/core';
import { MisServiceRollup, QmsApiService } from '@oneqms/api-client';
import { StatusBadgeComponent } from '@oneqms/ui';

@Component({
  selector: 'qms-mis-dashboard',
  standalone: true,
  imports: [StatusBadgeComponent],
  template: `
    <section aria-label="MIS Reporting Dashboard" class="mis-panel">
      <header class="mis-header">
        <div>
          <h2>MIS Rollup Analytics &amp; SLA Monitoring</h2>
          <p class="subtitle">Served strictly from pre-aggregated rollup tables (OLTP isolated).</p>
        </div>
        <div class="actions">
          <button type="button" class="btn primary" (click)="refresh()">Refresh Rollups</button>
          <button type="button" class="btn" (click)="exportFormat('pdf')">PDF (Red SLA)</button>
          <button type="button" class="btn" (click)="exportFormat('xlsx')">XLSX</button>
          <button type="button" class="btn" (click)="exportFormat('docx')">DOCX</button>
          <button type="button" class="btn" (click)="exportCsv()">CSV</button>
        </div>
      </header>

      <table class="mis-table">
        <thead>
          <tr>
            <th>Service</th>
            <th>Issued</th>
            <th>Completed</th>
            <th>No-Show</th>
            <th>Avg Wait (s)</th>
            <th>SLA Target (s)</th>
            <th>SLA Status</th>
          </tr>
        </thead>
        <tbody>
          @for (row of rollups(); track row.serviceCode) {
            <tr [class.sla-breach-row]="row.slaBreached">
              <td>{{ row.serviceName }} ({{ row.serviceCode }})</td>
              <td>{{ row.issuedCount }}</td>
              <td>{{ row.completedCount }}</td>
              <td>{{ row.noShowCount }}</td>
              <td>{{ row.avgWaitSeconds }}</td>
              <td>{{ row.slaTargetWaitSeconds }}</td>
              <td>
                <qms-status-badge
                  [label]="row.slaBreached ? 'SLA BREACH' : 'WITHIN SLA'"
                  [severity]="row.slaBreached ? 'danger' : 'ok'"
                />
              </td>
            </tr>
          }
        </tbody>
      </table>

      @if (exportMessage()) {
        <p role="status" class="note">{{ exportMessage() }}</p>
      }
    </section>
  `,
  styles: `
    .mis-panel {
      background: #ffffff;
      border: 1px solid #cbd5e1;
      border-radius: 12px;
      padding: 1.5rem;
      display: grid;
      gap: 1rem;
    }
    .mis-header {
      display: flex;
      justify-content: space-between;
      align-items: center;
      flex-wrap: wrap;
      gap: 1rem;
    }
    .subtitle {
      margin: 0.25rem 0 0;
      color: #475569;
    }
    .actions {
      display: flex;
      gap: 0.75rem;
    }
    .btn {
      min-height: 44px;
      padding: 0.5rem 1rem;
      border-radius: 8px;
      border: 2px solid #0f172a;
      background: #ffffff;
      font-weight: 700;
      cursor: pointer;
    }
    .btn.primary {
      background: #1d4ed8;
      border-color: #1d4ed8;
      color: #ffffff;
    }
    .mis-table {
      width: 100%;
      border-collapse: collapse;
    }
    .mis-table th,
    .mis-table td {
      text-align: left;
      padding: 0.75rem;
      border-bottom: 1px solid #e2e8f0;
    }
    .sla-breach-row {
      background: #fef2f2;
      color: #7f1d1d;
      font-weight: 700;
    }
    .note {
      color: #1e40af;
      font-weight: 600;
    }
  `,
})
export class MisDashboardComponent {
  private readonly api = inject(QmsApiService);

  readonly sitePublicId = signal('00000000-0000-0000-0000-000000000001');
  readonly rollups = signal<MisServiceRollup[]>([]);
  readonly exportMessage = signal('');

  constructor() {
    this.refresh();
  }

  refresh(): void {
    const today = new Date().toISOString().slice(0, 10);
    this.api.getMisSummary(this.sitePublicId(), today).subscribe({
      next: (rows) => this.rollups.set(rows),
      error: () => this.exportMessage.set('Connect to authenticated QMS backend to load live SLA rollups.'),
    });
  }

  exportFormat(format: 'pdf' | 'xlsx' | 'docx'): void {
    const metrics = this.rollups().map((r) => ({
      serviceCode: r.serviceCode,
      tokensIssued: r.tokensIssued ?? r.issuedCount,
      tokensCompleted: r.tokensCompleted ?? r.completedCount,
      tokensSkipped: r.tokensSkipped ?? r.noShowCount,
      avgWaitSec: r.avgWaitSec ?? r.avgWaitSeconds,
      maxWaitSec: r.maxWaitSec ?? r.avgWaitSeconds,
      benchmarkWaitSec: r.benchmarkWaitSec ?? r.slaTargetWaitSeconds,
      avgServiceSec: r.avgServiceSec ?? r.avgServiceSeconds,
      maxServiceSec: r.maxServiceSec ?? r.avgServiceSeconds,
      benchmarkServiceSec: 600,
    }));
    this.api.exportMisReport(format, 'oneQMS SLA Report', metrics).subscribe({
      next: (blob) => {
        if (typeof window !== 'undefined' && typeof URL !== 'undefined') {
          const url = URL.createObjectURL(blob);
          const a = document.createElement('a');
          a.href = url;
          a.download = `oneqms-sla-report.${format}`;
          a.click();
          URL.revokeObjectURL(url);
        }
        this.exportMessage.set(`Downloaded ${format.toUpperCase()} SLA report (${blob.size} bytes).`);
      },
      error: () => this.exportMessage.set(`Failed to export ${format.toUpperCase()} report from backend.`),
    });
  }

  exportCsv(): void {
    const today = new Date().toISOString().slice(0, 10);
    this.api.downloadMisCsv(this.sitePublicId(), today).subscribe({
      next: (csv) => {
        if (typeof window !== 'undefined' && typeof URL !== 'undefined') {
          const blob = new Blob([csv], { type: 'text/csv;charset=utf-8' });
          const url = URL.createObjectURL(blob);
          const a = document.createElement('a');
          a.href = url;
          a.download = `oneqms-site-sla-${today}.csv`;
          a.click();
          URL.revokeObjectURL(url);
        }
        this.exportMessage.set(`Downloaded formula-safe MIS CSV (${csv.length} bytes).`);
      },
      error: () => this.exportMessage.set('Connect to backend API to download live CSV.'),
    });
  }
}
