import { Component, inject, signal } from '@angular/core';
import {
  ApiClientDto,
  LicenseStatusDto,
  QmsApiService,
  ServiceCatalogItem,
  ServicePointSummary,
  SiteSummary,
} from '@oneqms/api-client';
import { StatusBadgeComponent } from '@oneqms/ui';

/**
 * Release 1 Admin & Security Console (Sprint 1.5–1.6):
 * - License Entitlement & Cap Banner (DEC-02, GAP-05)
 * - Site / Service / Service Point CRUD (FR-CFG-001..008)
 * - On-Demand Global Token Policy Toggle with Mid-Day Guard notice (DEC-05, GAP-08)
 * - Application Registry Onboarding & 4-Eyes Approval/Revocation (FR-SEC-001..004)
 */
@Component({
  selector: 'qms-admin-setup',
  standalone: true,
  imports: [StatusBadgeComponent],
  template: `
    <section aria-label="Admin and Security Configuration Console" class="admin-grid">
      <header class="card header-bar">
        <div>
          <h2>Admin, Catalog &amp; Zero-Trust Registry Console</h2>
          <p class="sub">Manage Sites, Services, Counters, Global Token Policy, and Host API Clients</p>
        </div>
        <div class="license-pill">
          @if (license(); as lic) {
            <qms-status-badge
              [label]="'License: ' + lic.state"
              [severity]="lic.state === 'ACTIVE' ? 'ok' : (lic.state === 'GRACE_PERIOD_WARNING' ? 'warn' : 'danger')"
            />
            <span class="sub">
              Caps: {{ lic.enforced ? lic.maxSites + ' sites / ' + lic.maxActiveServicePoints + ' counters' : 'Dev Uncapped' }}
            </span>
          } @else {
            <qms-status-badge label="License: Connecting" severity="neutral" />
          }
          <button type="button" class="btn" (click)="refreshAll()">Refresh All</button>
        </div>
      </header>

      @if (statusMessage()) {
        <p role="status" class="status-banner">{{ statusMessage() }}</p>
      }

      <div class="two-col">
        <article class="card">
          <h3>Sites &amp; Global Token Mode (DEC-05 / GAP-08)</h3>
          <div class="form-row">
            <input type="text" aria-label="Site code" placeholder="Code (e.g. SITE-02)" [value]="newSiteCode()" (input)="setSignal(newSiteCode, $event)" />
            <input type="text" aria-label="Site name" placeholder="Site Name" [value]="newSiteName()" (input)="setSignal(newSiteName, $event)" />
            <button type="button" class="btn primary" (click)="createSite()">Add Site</button>
          </div>

          <label class="field-label">
            Active Site:
            <select aria-label="Select site" [value]="selectedSiteId()" (change)="onSelectSite($event)">
              @for (s of sites(); track s.publicId) {
                <option [value]="s.publicId">{{ s.code }} — {{ s.name }}</option>
              }
            </select>
          </label>

          <div class="policy-box">
            <strong>Global Token Mode Toggle (Mid-Day Guard Active)</strong>
            <div class="form-row">
              <select aria-label="Global uniqueness scope" [value]="globalScope()" (change)="onGlobalScope($event)">
                <option value="SITE">SITE Boundary (Default)</option>
                <option value="TENANT">TENANT Boundary (Roaming)</option>
              </select>
              <button type="button" class="btn primary" (click)="toggleGlobalMode(true)">Enable Global Tokens</button>
              <button type="button" class="btn" (click)="toggleGlobalMode(false)">Disable (OFF)</button>
            </div>
            @if (globalPolicyNotice()) {
              <p class="sub">{{ globalPolicyNotice() }}</p>
            }
          </div>
        </article>

        <article class="card">
          <h3>Services &amp; Service Points (Counters)</h3>
          <div class="form-row">
            <input type="text" aria-label="Service code" placeholder="Code (e.g. LAB)" [value]="newSvcCode()" (input)="setSignal(newSvcCode, $event)" />
            <input type="text" aria-label="Service name" placeholder="Service Label" [value]="newSvcName()" (input)="setSignal(newSvcName, $event)" />
            <input type="text" aria-label="Token prefix" placeholder="Prefix (L)" [value]="newSvcPrefix()" (input)="setSignal(newSvcPrefix, $event)" />
            <button type="button" class="btn primary" (click)="createService()">Add Service</button>
          </div>
          <ul class="item-list">
            @for (svc of services(); track svc.publicId) {
              <li><strong>{{ svc.code }}</strong> ({{ svc.tokenPrefix }}) — {{ svc.namesI18n['en'] || svc.code }} · SLA {{ svc.slaWaitSec }}s</li>
            } @empty {
              <li class="sub">No services loaded for selected site.</li>
            }
          </ul>

          <div class="form-row">
            <input type="text" aria-label="Counter code" placeholder="Counter Code (e.g. SP-3)" [value]="newSpCode()" (input)="setSignal(newSpCode, $event)" />
            <input type="text" aria-label="Counter name" placeholder="Counter Label" [value]="newSpName()" (input)="setSignal(newSpName, $event)" />
            <button type="button" class="btn primary" (click)="createCounter()">Add Counter</button>
          </div>
          <ul class="item-list">
            @for (sp of servicePoints(); track sp.publicId) {
              <li>
                <strong>{{ sp.code }}</strong> ({{ sp.hardwareType }})
                <qms-status-badge [label]="sp.status" [severity]="sp.status === 'ACTIVE' ? 'ok' : 'neutral'" />
              </li>
            } @empty {
              <li class="sub">No counters loaded for selected site.</li>
            }
          </ul>
        </article>
      </div>

      <article class="card">
        <h3>Application Registry &amp; Four-Eyes Approval (FR-SEC-001..004)</h3>
        <div class="form-row">
          <input type="text" aria-label="Host application name" placeholder="Host App Name (e.g. HMIS Prod)" [value]="newClientName()" (input)="setSignal(newClientName, $event)" />
          <input type="email" aria-label="Owner contact" placeholder="owner@org.example" [value]="newClientOwner()" (input)="setSignal(newClientOwner, $event)" />
          <select aria-label="Requested scope" [value]="newClientScope()" (change)="setSignal(newClientScope, $event)">
            <option value="token:issue">token:issue (Standard)</option>
            <option value="queue:operate:proxy">queue:operate:proxy (4-Eyes High Risk)</option>
            <option value="token:issue:global">token:issue:global (4-Eyes High Risk)</option>
            <option value="config:admin">config:admin (4-Eyes High Risk)</option>
          </select>
          <button type="button" class="btn primary" (click)="registerClient()">Register Client (PENDING)</button>
        </div>

        <table class="reg-table">
          <thead>
            <tr>
              <th>Client</th>
              <th>Owner</th>
              <th>Scopes</th>
              <th>Status</th>
              <th>Actions</th>
            </tr>
          </thead>
          <tbody>
            @for (c of apiClients(); track c.publicId) {
              <tr>
                <td><strong>{{ c.name }}</strong></td>
                <td>{{ c.ownerContact }}</td>
                <td>{{ c.requestedScopes.join(', ') }}</td>
                <td>
                  <qms-status-badge
                    [label]="c.status"
                    [severity]="c.status === 'ACTIVE' ? 'ok' : (c.status === 'PENDING' ? 'warn' : 'danger')"
                  />
                </td>
                <td class="action-cell">
                  @if (c.status === 'PENDING') {
                    <button type="button" class="btn primary" (click)="approveClient(c.publicId)">Approve</button>
                  }
                  @if (c.status !== 'REVOKED') {
                    <button type="button" class="btn danger" (click)="revokeClient(c.publicId)">Revoke (&le;10s)</button>
                  }
                </td>
              </tr>
            } @empty {
              <tr><td colspan="5" class="sub">No host API clients registered yet.</td></tr>
            }
          </tbody>
        </table>
      </article>
    </section>
  `,
  styles: `
    .admin-grid { display: grid; gap: 1.25rem; }
    .two-col { display: grid; grid-template-columns: repeat(auto-fit, minmax(360px, 1fr)); gap: 1.25rem; }
    .card { background: #ffffff; border: 1px solid #cbd5e1; border-radius: 12px; padding: 1.25rem; display: grid; gap: 0.85rem; align-content: start; }
    .header-bar { display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 1rem; }
    .license-pill { display: flex; align-items: center; gap: 0.75rem; flex-wrap: wrap; }
    .sub { margin: 0; color: #475569; font-size: 0.9rem; }
    .status-banner { background: #eff6ff; border: 1px solid #2563eb; color: #1e3a8a; padding: 0.75rem 1rem; border-radius: 8px; font-weight: 700; margin: 0; }
    .form-row { display: flex; gap: 0.5rem; flex-wrap: wrap; align-items: center; }
    .form-row input, .form-row select, .field-label select { min-height: 42px; padding: 0 0.65rem; border: 1px solid #64748b; border-radius: 8px; flex: 1; min-width: 130px; }
    .field-label { display: grid; gap: 0.35rem; font-weight: 700; }
    .policy-box { background: #f8fafc; border: 1px solid #cbd5e1; border-radius: 10px; padding: 0.9rem; display: grid; gap: 0.6rem; }
    .item-list { margin: 0; padding-left: 1.2rem; display: grid; gap: 0.35rem; }
    .btn { min-height: 42px; padding: 0.45rem 0.9rem; border-radius: 8px; border: 2px solid #0f172a; background: #ffffff; font-weight: 700; cursor: pointer; }
    .btn.primary { background: #1d4ed8; border-color: #1d4ed8; color: #ffffff; }
    .btn.danger { background: #b91c1c; border-color: #b91c1c; color: #ffffff; }
    .reg-table { width: 100%; border-collapse: collapse; }
    .reg-table th, .reg-table td { text-align: left; padding: 0.65rem; border-bottom: 1px solid #e2e8f0; }
    .action-cell { display: flex; gap: 0.4rem; }
  `,
})
export class AdminSetupComponent {
  private readonly api = inject(QmsApiService);

  readonly license = signal<LicenseStatusDto | null>(null);
  readonly sites = signal<SiteSummary[]>([]);
  readonly selectedSiteId = signal('00000000-0000-0000-0000-000000000001');
  readonly services = signal<ServiceCatalogItem[]>([]);
  readonly servicePoints = signal<ServicePointSummary[]>([]);
  readonly apiClients = signal<ApiClientDto[]>([]);

  readonly newSiteCode = signal('');
  readonly newSiteName = signal('');
  readonly newSvcCode = signal('');
  readonly newSvcName = signal('');
  readonly newSvcPrefix = signal('S');
  readonly newSpCode = signal('');
  readonly newSpName = signal('');
  readonly globalScope = signal<'SITE' | 'TENANT'>('SITE');
  readonly globalPolicyNotice = signal('');

  readonly newClientName = signal('');
  readonly newClientOwner = signal('');
  readonly newClientScope = signal('token:issue');
  readonly statusMessage = signal('');

  constructor() {
    this.refreshAll();
  }

  setSignal(target: ReturnType<typeof signal<string>>, event: Event): void {
    target.set((event.target as HTMLInputElement | HTMLSelectElement).value);
  }

  onGlobalScope(event: Event): void {
    this.globalScope.set((event.target as HTMLSelectElement).value as 'SITE' | 'TENANT');
  }

  onSelectSite(event: Event): void {
    const id = (event.target as HTMLSelectElement).value;
    this.selectedSiteId.set(id);
    this.loadSiteResources(id);
  }

  refreshAll(): void {
    this.api.getLicenseStatus().subscribe({ next: (lic) => this.license.set(lic), error: () => undefined });
    this.api.listSites().subscribe({
      next: (list) => {
        this.sites.set(list);
        if (list.length > 0 && !list.some((s) => s.publicId === this.selectedSiteId())) {
          this.selectedSiteId.set(list[0].publicId);
        }
        this.loadSiteResources(this.selectedSiteId());
      },
      error: () => undefined,
    });
    this.api.listApiClients().subscribe({ next: (c) => this.apiClients.set(c), error: () => undefined });
  }

  private loadSiteResources(siteId: string): void {
    this.api.listServices(siteId).subscribe({ next: (s) => this.services.set(s), error: () => undefined });
    this.api.listServicePoints(siteId).subscribe({ next: (sp) => this.servicePoints.set(sp), error: () => undefined });
  }

  createSite(): void {
    if (!this.newSiteCode().trim() || !this.newSiteName().trim()) return;
    this.api
      .createSite({
        code: this.newSiteCode().trim().toUpperCase(),
        name: this.newSiteName().trim(),
        ianaTimezone: 'Asia/Kolkata',
      })
      .subscribe({
        next: (site) => {
          this.sites.update((l) => [...l, site]);
          this.newSiteCode.set('');
          this.newSiteName.set('');
          this.statusMessage.set(`Created site ${site.code}.`);
        },
        error: (err) => this.statusMessage.set(err?.error?.detail ?? 'Failed to create site (check role/license cap).'),
      });
  }

  createService(): void {
    if (!this.newSvcCode().trim() || !this.newSvcName().trim()) return;
    this.api
      .createService(this.selectedSiteId(), {
        code: this.newSvcCode().trim().toUpperCase(),
        namesI18n: { en: this.newSvcName().trim() },
        tokenPrefix: this.newSvcPrefix().trim().toUpperCase() || 'S',
        slaWaitSec: 600,
        slaServiceSec: 300,
      })
      .subscribe({
        next: (svc) => {
          this.services.update((l) => [...l, svc]);
          this.newSvcCode.set('');
          this.newSvcName.set('');
          this.statusMessage.set(`Created service ${svc.code}.`);
        },
        error: () => this.statusMessage.set('Failed to create service.'),
      });
  }

  createCounter(): void {
    if (!this.newSpCode().trim() || !this.newSpName().trim()) return;
    const svcIds = this.services().map((s) => s.id);
    this.api
      .createServicePoint(this.selectedSiteId(), {
        code: this.newSpCode().trim().toUpperCase(),
        displayNameI18n: { en: this.newSpName().trim() },
        hardwareType: 'PC_BROWSER',
        mappedServiceIds: svcIds,
      })
      .subscribe({
        next: (sp) => {
          this.servicePoints.update((l) => [...l, sp]);
          this.newSpCode.set('');
          this.newSpName.set('');
          this.statusMessage.set(`Created counter ${sp.code}.`);
        },
        error: (err) => this.statusMessage.set(err?.error?.detail ?? 'Failed to create counter (check license cap).'),
      });
  }

  toggleGlobalMode(enabled: boolean): void {
    this.api.toggleGlobalTokenMode(this.selectedSiteId(), enabled, this.globalScope()).subscribe({
      next: (res) => {
        this.globalPolicyNotice.set(
          res.scheduledForNextRollover
            ? `Mid-Day Guard active: scheduled for NEXT_ROLLOVER (${res.decision ?? 'SCHEDULED'}).`
            : `Global Token Mode updated -> ${enabled ? 'ENABLED' : 'OFF'} (${res.decision ?? 'APPLIED'}).`
        );
      },
      error: (err) =>
        this.globalPolicyNotice.set(
          err?.error?.detail ?? 'Global Token Mode toggle requires MFA step-up and Admin/Manager role.'
        ),
    });
  }

  registerClient(): void {
    if (!this.newClientName().trim() || !this.newClientOwner().trim()) return;
    this.api
      .registerApiClient({
        name: this.newClientName().trim(),
        ownerContact: this.newClientOwner().trim(),
        environment: 'PRODUCTION',
        requestedScopes: [this.newClientScope()],
      })
      .subscribe({
        next: (client) => {
          this.apiClients.update((l) => [client, ...l]);
          this.newClientName.set('');
          this.newClientOwner.set('');
          this.statusMessage.set(`Registered client ${client.name} in PENDING state (awaiting approval).`);
        },
        error: () => this.statusMessage.set('Failed to register host application client.'),
      });
  }

  approveClient(publicId: string): void {
    this.api.approveApiClient(publicId).subscribe({
      next: (updated) => {
        this.apiClients.update((l) => l.map((c) => (c.publicId === publicId ? updated : c)));
        this.statusMessage.set(`Approved client ${updated.name} -> ${updated.status}.`);
      },
      error: (err) => this.statusMessage.set(err?.error?.detail ?? 'Approval rejected (four-eyes policy enforced).'),
    });
  }

  revokeClient(publicId: string): void {
    this.api.revokeApiClient(publicId, 'Revoked via Admin Security Console').subscribe({
      next: (updated) => {
        this.apiClients.update((l) => l.map((c) => (c.publicId === publicId ? updated : c)));
        this.statusMessage.set(`Revoked client ${updated.name} (WS sessions torn down <=10s).`);
      },
      error: () => this.statusMessage.set('Failed to revoke client.'),
    });
  }
}
