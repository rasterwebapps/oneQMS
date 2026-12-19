import { Component, inject, signal } from '@angular/core';
import { QmsApiService, TokenIssueResponse } from '@oneqms/api-client';
import { LaunchLocale, resolveLabel } from '@oneqms/i18n';
import {
  LanguageSwitcherComponent,
  dispatchToLocalPrintBridge,
  renderTicketToMonochromeRaster,
} from '@oneqms/ui';

interface KioskServiceTile {
  readonly publicId: string;
  readonly code: string;
  readonly name: string;
}

@Component({
  selector: 'qms-kiosk-root',
  standalone: true,
  imports: [LanguageSwitcherComponent],
  template: `
    <div class="kiosk-shell" [class.wheelchair-mode]="wheelchairMode()" [attr.lang]="selectedLocale()">
      <header class="kiosk-header">
        <h1>{{ t('app.title') }}</h1>
        <div class="kiosk-controls">
          <button
            type="button"
            class="util-btn"
            [attr.aria-pressed]="wheelchairMode()"
            (click)="wheelchairMode.set(!wheelchairMode())"
          >
            {{ wheelchairMode() ? 'Standard Height' : '♿ Accessible Height' }}
          </button>
          <button
            type="button"
            class="util-btn"
            [attr.aria-pressed]="infoMode()"
            (click)="infoMode.set(!infoMode())"
          >
            {{ infoMode() ? 'Back to Tokens' : 'Directory / Info' }}
          </button>
        </div>
        <qms-language-switcher
          [activeLocale]="selectedLocale()"
          (localeSelected)="selectedLocale.set($event)"
        />
      </header>

      <main class="kiosk-main" aria-label="Self-Service Kiosk">
        @if (infoMode()) {
          <section class="info-directory" aria-label="Built-In Information Kiosk Directory">
            <h2>Facility Directory &amp; Wayfinding (FR-TKN-009)</h2>
            <ul class="info-list">
              <li><strong>Zone A (Level 1):</strong> Welcome Desk, Primary Service Points 1–6, Express Counters 1–4</li>
              <li><strong>Zone B (Level 2):</strong> Specialist Service Desks &amp; Document Verification</li>
              <li><strong>Ground Level:</strong> Collection Counter &amp; Accessibility Assistance Desk</li>
            </ul>
          </section>
        } @else if (issuedTicket(); as ticket) {
          <section class="ticket-confirm" aria-live="assertive">
            <p class="confirm-label">{{ t('kiosk.ticketIssued') }}</p>
            <div class="confirm-number">{{ ticket.tokenNumber }}</div>
            <p class="print-status">{{ printStatus() }}</p>
            <button type="button" class="touch-btn primary" (click)="resetKiosk()">
              Done / Next Visitor
            </button>
          </section>
        } @else {
          <h2>{{ t('kiosk.welcome') }}</h2>
          <div class="service-grid">
            @for (svc of services(); track svc.publicId) {
              <button
                type="button"
                class="touch-btn service-tile"
                [disabled]="busy()"
                (click)="issueAndPrint(svc)"
              >
                <span class="svc-code">{{ svc.code }}</span>
                <span class="svc-name">{{ svc.name }}</span>
              </button>
            }
          </div>

          <section class="appt-box" aria-label="Appointment Check-In">
            <h3>{{ t('kiosk.checkInAppointment') }}</h3>
            <div class="appt-row">
              <input
                type="text"
                class="appt-input"
                aria-label="Booking code"
                [value]="bookingCode()"
                (input)="onBookingInput($event)"
                placeholder="Enter Booking Code (e.g. APT-1042)"
              />
              <button
                type="button"
                class="touch-btn primary"
                [disabled]="busy() || !bookingCode()"
                (click)="checkInAppointment()"
              >
                {{ t('kiosk.printTicket') }}
              </button>
            </div>
          </section>
        }
      </main>
    </div>
  `,
  styles: `
    .kiosk-shell {
      min-height: 100vh;
      background: #f8fafc;
      color: #0f172a;
      padding: 1.5rem;
      display: grid;
      gap: 1.5rem;
      align-content: start;
    }
    .kiosk-shell.wheelchair-mode {
      align-content: end;
      padding-top: 28vh;
    }
    .kiosk-controls { display: flex; gap: 0.5rem; flex-wrap: wrap; }
    .util-btn {
      min-height: 48px;
      padding: 0.45rem 0.9rem;
      border-radius: 10px;
      border: 2px solid #0f172a;
      background: #e2e8f0;
      font-weight: 700;
      cursor: pointer;
    }
    .info-directory {
      background: #ffffff;
      border: 2px solid #0f172a;
      border-radius: 14px;
      padding: 1.5rem;
    }
    .info-list { display: grid; gap: 0.75rem; font-size: 1.2rem; }
    .kiosk-header {
      display: flex;
      justify-content: space-between;
      align-items: center;
      flex-wrap: wrap;
      gap: 1rem;
    }
    .service-grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(240px, 1fr));
      gap: 1rem;
    }
    .touch-btn {
      min-height: 76px;
      padding: 1rem 1.5rem;
      border-radius: 14px;
      border: 3px solid #0f172a;
      background: #ffffff;
      color: #0f172a;
      font-size: 1.25rem;
      font-weight: 800;
      cursor: pointer;
    }
    .touch-btn.primary {
      background: #1d4ed8;
      border-color: #1d4ed8;
      color: #ffffff;
    }
    .service-tile {
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      gap: 0.35rem;
    }
    .svc-code {
      font-size: 1.75rem;
      color: #1d4ed8;
    }
    .appt-box {
      margin-top: 1.5rem;
      background: #ffffff;
      border: 2px solid #cbd5e1;
      border-radius: 12px;
      padding: 1.25rem;
    }
    .appt-row {
      display: flex;
      gap: 0.75rem;
      flex-wrap: wrap;
    }
    .appt-input {
      min-height: 64px;
      flex: 1;
      min-width: 240px;
      font-size: 1.25rem;
      padding: 0 1rem;
      border-radius: 10px;
      border: 2px solid #334155;
    }
    .ticket-confirm {
      background: #ffffff;
      border: 3px solid #0f172a;
      border-radius: 16px;
      padding: 2rem;
      text-align: center;
      display: grid;
      gap: 1rem;
      justify-items: center;
    }
    .confirm-number {
      font-size: 5rem;
      font-weight: 900;
      color: #1d4ed8;
    }
    .print-status {
      font-weight: 700;
      color: #15803d;
    }
  `,
})
export class KioskAppComponent {
  private readonly api = inject(QmsApiService);
  private idleResetTimer: ReturnType<typeof setTimeout> | null = null;

  readonly sitePublicId = signal(
    typeof window !== 'undefined'
      ? new URLSearchParams(window.location.search).get('siteId') ?? '00000000-0000-0000-0000-000000000001'
      : '00000000-0000-0000-0000-000000000001'
  );
  readonly selectedLocale = signal<LaunchLocale>('en');
  readonly wheelchairMode = signal(false);
  readonly infoMode = signal(false);
  readonly busy = signal(false);
  readonly bookingCode = signal('');
  readonly issuedTicket = signal<TokenIssueResponse | null>(null);
  readonly printStatus = signal('');

  readonly services = signal<KioskServiceTile[]>([
    { publicId: '00000000-0000-0000-0000-000000000101', code: 'GEN', name: 'General Service' },
    { publicId: '00000000-0000-0000-0000-000000000102', code: 'EXP', name: 'Express Counter' },
    { publicId: '00000000-0000-0000-0000-000000000103', code: 'PRI', name: 'Priority / Accessibility' },
    { publicId: '00000000-0000-0000-0000-000000000104', code: 'SPC', name: 'Specialist Service' },
  ]);

  constructor() {
    this.api.listServices(this.sitePublicId()).subscribe({
      next: (items) => {
        if (items.length > 0) {
          this.services.set(
            items
              .filter((s) => s.active)
              .map((s) => ({
                publicId: s.publicId,
                code: s.code,
                name: s.namesI18n[this.selectedLocale()] ?? s.namesI18n['en'] ?? s.code,
              }))
          );
        }
      },
      error: () => undefined,
    });
  }

  t(key: Parameters<typeof resolveLabel>[1]): string {
    return resolveLabel(this.selectedLocale(), key);
  }

  onBookingInput(event: Event): void {
    this.bookingCode.set((event.target as HTMLInputElement).value.trim());
  }

  issueAndPrint(service: KioskServiceTile): void {
    this.busy.set(true);
    this.printStatus.set(this.t('kiosk.printing'));

    this.api
      .issueToken(
        {
          sitePublicId: this.sitePublicId(),
          servicePublicId: service.publicId,
          preferredLanguage: this.selectedLocale(),
        },
        crypto.randomUUID()
      )
      .subscribe({
        next: (response) => void this.handleIssuedTicket(response),
        error: () => {
          this.busy.set(false);
          this.printStatus.set('Unable to reach QMS server. Please retry.');
        },
      });
  }

  checkInAppointment(): void {
    this.busy.set(true);
    this.printStatus.set(this.t('kiosk.printing'));
    this.api
      .checkInAppointment(this.sitePublicId(), this.bookingCode(), crypto.randomUUID())
      .subscribe({
        next: (response) => void this.handleIssuedTicket(response),
        error: () => {
          this.busy.set(false);
          this.printStatus.set('Booking code not found or already checked in.');
        },
      });
  }

  private async handleIssuedTicket(response: TokenIssueResponse): Promise<void> {
    this.issuedTicket.set(response);
    const rasterJob = renderTicketToMonochromeRaster(response.printPayload, 576);
    const result = await dispatchToLocalPrintBridge(rasterJob);
    this.printStatus.set(`${result.statusMessage} (${result.latencyMs}ms)`);
    this.busy.set(false);
    if (this.idleResetTimer) {
      clearTimeout(this.idleResetTimer);
    }
    this.idleResetTimer = setTimeout(() => this.resetKiosk(), 15_000);
  }

  resetKiosk(): void {
    if (this.idleResetTimer) {
      clearTimeout(this.idleResetTimer);
      this.idleResetTimer = null;
    }
    this.issuedTicket.set(null);
    this.bookingCode.set('');
    this.printStatus.set('');
  }
}
