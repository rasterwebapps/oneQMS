import { Component, inject, signal } from '@angular/core';
import { ActiveTokenSummary, QmsApiService } from '@oneqms/api-client';
import { LAUNCH_LOCALES, LOCALE_DISPLAY_NAMES, LaunchLocale } from '@oneqms/i18n';

/**
 * Streamlined 1-Tap Specialist / Consultant Desk Tablet Mode (FR-OPR-008).
 * Domain-agnostic controls wired directly to QmsApiService.
 */
@Component({
  selector: 'qms-doctor-room',
  standalone: true,
  template: `
    <section aria-label="1-Tap Service Desk Tablet Mode" class="doc-shell">
      <header class="doc-header">
        <h2>{{ servicePointLabel() }} — 1-Tap Quick Console</h2>
        <select
          aria-label="Single-call voice language"
          [value]="callLang()"
          (change)="onLangChange($event)"
        >
          @for (loc of locales; track loc) {
            <option [value]="loc">{{ localeNames[loc] }}</option>
          }
        </select>
      </header>

      <div class="doc-token-display" aria-live="polite">
        <span class="lbl">Current Token</span>
        <div class="big-num">{{ currentToken()?.tokenNumber || 'READY' }}</div>
      </div>

      <div class="doc-buttons">
        <button type="button" class="big-btn primary" (click)="completeAndCallNext()">
          Complete &amp; Call Next
        </button>
        <button type="button" class="big-btn" [disabled]="!currentToken()" (click)="recall()">
          Recall Token
        </button>
        <button type="button" class="big-btn warn" [disabled]="!currentToken()" (click)="hold()">
          Place On Hold
        </button>
      </div>
      @if (statusNote()) {
        <p role="status" class="note">{{ statusNote() }}</p>
      }
    </section>
  `,
  styles: `
    .doc-shell {
      background: #ffffff;
      border: 2px solid #0f172a;
      border-radius: 16px;
      padding: 1.5rem;
      display: grid;
      gap: 1.25rem;
      max-width: 680px;
      margin: 0 auto;
    }
    .doc-header { display: flex; justify-content: space-between; align-items: center; gap: 1rem; flex-wrap: wrap; }
    .doc-token-display {
      background: #0f172a;
      color: #fde047;
      border-radius: 12px;
      padding: 1.5rem;
      text-align: center;
    }
    .big-num { font-size: 4.25rem; font-weight: 900; }
    .doc-buttons { display: grid; gap: 0.85rem; }
    .big-btn {
      min-height: 68px;
      border-radius: 12px;
      border: 3px solid #0f172a;
      background: #ffffff;
      font-size: 1.35rem;
      font-weight: 800;
      cursor: pointer;
    }
    .big-btn.primary { background: #15803d; border-color: #15803d; color: #ffffff; }
    .big-btn.warn { background: #b45309; border-color: #b45309; color: #ffffff; }
    .note { text-align: center; font-weight: 700; color: #1d4ed8; margin: 0; }
  `,
})
export class DoctorRoomComponent {
  private readonly api = inject(QmsApiService);

  readonly locales = LAUNCH_LOCALES;
  readonly localeNames = LOCALE_DISPLAY_NAMES;
  readonly servicePointLabel = signal('Service Point Desk');
  readonly sitePublicId = signal('00000000-0000-0000-0000-000000000001');
  readonly servicePointPublicId = signal('00000000-0000-0000-0000-000000000010');
  readonly callLang = signal<LaunchLocale>('en');
  readonly currentToken = signal<ActiveTokenSummary | null>(null);
  readonly statusNote = signal('');

  onLangChange(event: Event): void {
    this.callLang.set((event.target as HTMLSelectElement).value as LaunchLocale);
  }

  completeAndCallNext(): void {
    this.api
      .callNext(
        {
          sitePublicId: this.sitePublicId(),
          servicePointPublicId: this.servicePointPublicId(),
          completeCurrent: this.currentToken() !== null,
          overrideLanguage: this.callLang(),
        },
        `quick-call-${Date.now()}`
      )
      .subscribe({
        next: (token) => {
          this.currentToken.set(token);
          this.statusNote.set(
            token
              ? `Called ${token.tokenNumber} in ${this.callLang().toUpperCase()} (display + voice synced).`
              : 'No waiting tokens currently in queue.'
          );
        },
        error: () => {
          this.statusNote.set('Unable to claim next token — check authentication and counter status.');
        },
      });
  }

  recall(): void {
    const active = this.currentToken();
    if (!active) {
      return;
    }
    this.api
      .transitionStage(active.stagePublicId ?? active.publicId ?? '', 'recall', `quick-recall-${Date.now()}`, this.callLang())
      .subscribe({
        next: () => this.statusNote.set(`Recalled ${active.tokenNumber} in ${this.callLang().toUpperCase()}.`),
        error: () => this.statusNote.set('Unable to recall token.'),
      });
  }

  hold(): void {
    const active = this.currentToken();
    if (!active) {
      return;
    }
    this.api
      .transitionStage(active.stagePublicId ?? active.publicId ?? '', 'hold', `quick-hold-${Date.now()}`)
      .subscribe({
        next: () => {
          this.statusNote.set(`Placed ${active.tokenNumber} ON_HOLD.`);
          this.currentToken.set(null);
        },
        error: () => this.statusNote.set('Unable to place token on hold.'),
      });
  }
}
