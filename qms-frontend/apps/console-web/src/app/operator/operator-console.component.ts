import { Component, computed, inject, signal } from '@angular/core';
import { ActiveTokenSummary, QmsApiService } from '@oneqms/api-client';
import {
  LAUNCH_LOCALES,
  LOCALE_DISPLAY_NAMES,
  LaunchLocale,
  resolveLabel,
} from '@oneqms/i18n';
import { StatusBadgeComponent } from '@oneqms/ui';

@Component({
  selector: 'qms-operator-console',
  standalone: true,
  imports: [StatusBadgeComponent],
  template: `
    <section aria-label="Operator Counter Console" class="qms-panel">
      <header class="qms-panel-header">
        <div>
          <h2>Counter Operator Console</h2>
          <p class="subtitle">
            Service Point: <strong>{{ servicePointLabel() }}</strong> | Display Unit:
            <strong>{{ assignedDisplayId() }}</strong>
          </p>
        </div>
        <qms-status-badge
          [label]="currentToken() ? currentToken()!.status : 'IDLE'"
          [severity]="currentToken() ? 'ok' : 'neutral'"
        />
      </header>

      <div class="qms-current-card" aria-live="polite">
        @if (currentToken(); as tok) {
          <div class="token-big">{{ tok.tokenNumber }}</div>
          <div class="token-meta">
            <span>Service: {{ tok.serviceCode }}</span>
            <span>Priority: P{{ tok.priorityLevel }}</span>
            <span>Voice/Display Lang: {{ tok.calledLanguage || 'TDU Default' }}</span>
          </div>
        } @else {
          <p class="empty-msg">No active token at this counter. Press Call Next to summon the next visitor.</p>
        }
      </div>

      <div class="qms-override-row">
        <label for="singleCallLang">Single-Call Language Override (synchronized display + voice):</label>
        <select
          id="singleCallLang"
          [value]="singleCallOverride()"
          (change)="onOverrideChange($event)"
        >
          <option value="">Use TDU Default Language</option>
          @for (loc of locales; track loc) {
            <option [value]="loc">{{ localeNames[loc] }} ({{ loc.toUpperCase() }})</option>
          }
        </select>
      </div>

      <div class="qms-actions" role="toolbar" aria-label="Queue Controls">
        <button type="button" class="btn primary" (click)="callNext()">
          {{ t('operator.callNext') }}
        </button>
        <button type="button" class="btn" [disabled]="!currentToken()" (click)="transition('recall')">
          {{ t('operator.recall') }}
        </button>
        <button type="button" class="btn" [disabled]="!currentToken()" (click)="transition('serve')">
          Start Serving
        </button>
        <button type="button" class="btn" [disabled]="!currentToken()" (click)="transition('hold')">
          Hold
        </button>
        <button type="button" class="btn success" [disabled]="!currentToken()" (click)="transition('complete')">
          {{ t('operator.complete') }}
        </button>
        <button type="button" class="btn danger" [disabled]="!currentToken()" (click)="transition('no-show')">
          {{ t('operator.noShow') }}
        </button>
      </div>

      <section class="qms-lang-request" aria-label="Request Display Language Change">
        <h3>1-Click TDU Display Language Request (Requires Manager Approval)</h3>
        <div class="qms-inline-form">
          <select
            aria-label="Requested TDU language"
            [value]="requestedDisplayLang()"
            (change)="onRequestedLangChange($event)"
          >
            @for (loc of locales; track loc) {
              <option [value]="loc">{{ localeNames[loc] }}</option>
            }
          </select>
          <button type="button" class="btn secondary" (click)="submitLanguageChangeRequest()">
            {{ t('operator.requestLangChange') }}
          </button>
        </div>
        @if (statusMessage()) {
          <p class="status-note" role="status">{{ statusMessage() }}</p>
        }
      </section>
    </section>
  `,
  styles: `
    .qms-panel {
      background: #ffffff;
      border: 1px solid #cbd5e1;
      border-radius: 12px;
      padding: 1.5rem;
      display: grid;
      gap: 1.25rem;
    }
    .qms-panel-header {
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
    .qms-current-card {
      background: #f8fafc;
      border: 2px solid #0f172a;
      border-radius: 10px;
      padding: 1.5rem;
      text-align: center;
    }
    .token-big {
      font-size: 3.5rem;
      font-weight: 800;
      color: #0f172a;
      letter-spacing: 0.05em;
    }
    .token-meta {
      display: flex;
      justify-content: center;
      gap: 1.5rem;
      margin-top: 0.5rem;
      color: #334155;
      font-weight: 600;
    }
    .qms-override-row,
    .qms-inline-form {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 0.75rem;
    }
    .qms-actions {
      display: flex;
      flex-wrap: wrap;
      gap: 0.75rem;
    }
    .btn {
      min-height: 48px;
      padding: 0.65rem 1.25rem;
      border-radius: 8px;
      border: 2px solid #0f172a;
      background: #ffffff;
      color: #0f172a;
      font-weight: 700;
      cursor: pointer;
    }
    .btn:disabled {
      opacity: 0.45;
      cursor: not-allowed;
    }
    .btn.primary {
      background: #1d4ed8;
      border-color: #1d4ed8;
      color: #ffffff;
    }
    .btn.success {
      background: #15803d;
      border-color: #15803d;
      color: #ffffff;
    }
    .btn.danger {
      background: #b91c1c;
      border-color: #b91c1c;
      color: #ffffff;
    }
    .btn.secondary {
      background: #0f172a;
      color: #ffffff;
    }
    .status-note {
      color: #1e40af;
      font-weight: 600;
      margin: 0.5rem 0 0;
    }
  `,
})
export class OperatorConsoleComponent {
  private readonly api = inject(QmsApiService);

  readonly locales = LAUNCH_LOCALES;
  readonly localeNames = LOCALE_DISPLAY_NAMES;
  readonly uiLocale = signal<LaunchLocale>('en');

  readonly sitePublicId = signal('00000000-0000-0000-0000-000000000001');
  readonly servicePointPublicId = signal('00000000-0000-0000-0000-000000000010');
  readonly servicePointLabel = signal('Counter 1');
  readonly assignedDisplayId = signal('00000000-0000-0000-0000-000000000020');

  readonly currentToken = signal<ActiveTokenSummary | null>(null);
  readonly singleCallOverride = signal<string>('');
  readonly requestedDisplayLang = signal<LaunchLocale>('ta');
  readonly statusMessage = signal<string>('');

  readonly hasOverride = computed(() => this.singleCallOverride().length > 0);

  constructor() {
    this.api.listSites().subscribe({
      next: (sites) => {
        if (sites.length > 0) {
          this.sitePublicId.set(sites[0].publicId);
          this.api.listServicePoints(sites[0].publicId).subscribe({
            next: (sps) => {
              if (sps.length > 0) {
                this.servicePointPublicId.set(sps[0].publicId);
                this.servicePointLabel.set(sps[0].displayNameI18n?.['en'] ?? sps[0].code);
              }
            },
            error: () => undefined,
          });
        }
      },
      error: () => undefined,
    });
  }

  t(key: Parameters<typeof resolveLabel>[1]): string {
    return resolveLabel(this.uiLocale(), key);
  }

  onOverrideChange(event: Event): void {
    this.singleCallOverride.set((event.target as HTMLSelectElement).value);
  }

  onRequestedLangChange(event: Event): void {
    this.requestedDisplayLang.set((event.target as HTMLSelectElement).value as LaunchLocale);
  }

  callNext(): void {
    const idempotencyKey = crypto.randomUUID();
    this.api
      .callNext(
        {
          sitePublicId: this.sitePublicId(),
          servicePointPublicId: this.servicePointPublicId(),
          overrideLanguage: this.singleCallOverride() || undefined,
        },
        idempotencyKey
      )
      .subscribe({
        next: (token) => {
          this.currentToken.set(token);
          this.statusMessage.set(token ? `Called ${token.tokenNumber}` : 'No waiting tokens in queue.');
        },
        error: () => {
          this.statusMessage.set('Queue empty or backend unreachable.');
        },
      });
  }

  transition(action: 'recall' | 'serve' | 'hold' | 'skip' | 'complete' | 'no-show'): void {
    const token = this.currentToken();
    if (!token) return;
    this.api
      .transitionStage(
        token.stagePublicId,
        action,
        crypto.randomUUID(),
        action === 'recall' ? this.singleCallOverride() || undefined : undefined
      )
      .subscribe({
        next: (updated) => {
          this.currentToken.set(
            action === 'complete' || action === 'no-show' ? null : updated
          );
          this.statusMessage.set(`Stage ${updated.tokenNumber || token.tokenNumber} -> ${updated.status}`);
        },
        error: () => {
          this.statusMessage.set(`Could not execute ${action}.`);
        },
      });
  }

  submitLanguageChangeRequest(): void {
    this.api
      .requestDisplayLanguageChange(
        this.assignedDisplayId(),
        this.requestedDisplayLang(),
        'Operator counter request'
      )
      .subscribe({
        next: (req) => {
          const lang = (req.requestedLanguages?.[0] ?? req.requestedLanguage ?? 'en').toUpperCase();
          this.statusMessage.set(`Submitted language request (${lang}) — status: ${req.status}`);
        },
        error: () => {
          this.statusMessage.set('Failed to submit language request — verify authentication and display ID.');
        },
      });
  }
}
