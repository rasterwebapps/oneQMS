import { Component, inject, signal } from '@angular/core';
import {
  DisplayUnitProfile,
  GlobalTokenModeState,
  LanguageChangeRequestDto,
  LayoutPreset,
  QmsApiService,
} from '@oneqms/api-client';
import { LAUNCH_LOCALES, LOCALE_DISPLAY_NAMES } from '@oneqms/i18n';

@Component({
  selector: 'qms-tdu-layout-studio',
  standalone: true,
  template: `
    <section aria-label="Admin TDU Layout and Signage Studio" class="studio-grid">
      <article class="card">
        <h2>Per-TDU Layout, Counter Sections &amp; Language Governance</h2>
        <p class="hint">
          Editable exclusively by TENANT_ADMIN and SITE_MANAGER. Operators submit 1-click approval requests.
        </p>

        <div class="field-row">
          <label for="layoutPreset">Layout Preset</label>
          <select id="layoutPreset" [value]="profile().layoutPreset" (change)="onPresetChange($event)">
            @for (preset of presets; track preset) {
              <option [value]="preset">{{ preset }}</option>
            }
          </select>

          <label for="defaultLang">Default Display + Voice Language</label>
          <select id="defaultLang" [value]="profile().defaultLanguage" (change)="onDefaultLangChange($event)">
            @for (loc of locales; track loc) {
              <option [value]="loc">{{ localeNames[loc] }} ({{ loc.toUpperCase() }})</option>
            }
          </select>
        </div>

        <div class="sections-list">
          @for (sec of profile().sections; track sec.sectionKey) {
            <div class="section-pill">
              <strong>{{ sec.title }}</strong> — Counters: {{ sec.servicePointCodes.join(', ') }}
              (Max visible: {{ sec.maxVisibleTokens }})
            </div>
          }
        </div>

        <button type="button" class="btn primary" (click)="saveProfile()">
          Save TDU Layout (If-Match ETag)
        </button>
      </article>

      <article class="card">
        <h2>Pending Operator Language Requests</h2>
        @for (req of pendingRequests(); track req.publicId) {
          <div class="approval-row">
            <span>
              <strong>{{ req.displayPublicId }}</strong> &rarr; {{ req.requestedLanguage.toUpperCase() }}
              (by {{ req.requestedBy }})
            </span>
            <div class="btn-group">
              <button type="button" class="btn success" (click)="decide(req.publicId, true)">Approve</button>
              <button type="button" class="btn danger" (click)="decide(req.publicId, false)">Reject</button>
            </div>
          </div>
        } @empty {
          <p>No pending display language change requests.</p>
        }
      </article>

      <article class="card">
        <h2>Global Token Mode Guard (DEC-05 / GAP-08)</h2>
        <p>
          Current Mode: <strong>{{ globalToken().enabled ? 'ON' : 'OFF' }}</strong>
          ({{ globalToken().scope }}) | Active Tokens: <strong>{{ globalToken().activeTokenCount }}</strong>
        </p>
        @if (globalToken().scheduledForNextRollover) {
          <p class="warn">
            Mid-day toggle blocked (409 ACTIVE_TOKENS_PRESENT). Automatically scheduled for NEXT_ROLLOVER.
          </p>
        }
        <button type="button" class="btn primary" (click)="toggleGlobalMode()">
          Toggle Global Token Mode
        </button>
      </article>

      <article class="card">
        <h2>Emergency Broadcast Takeover (&lt;2s Pauses Promo Videos)</h2>
        <div class="field-row">
          <input
            type="text"
            aria-label="Emergency message"
            [value]="emergencyMessage()"
            (input)="onEmergencyInput($event)"
            placeholder="Enter urgent site-wide announcement..."
          />
          <button type="button" class="btn danger" (click)="broadcastEmergency(true)">
            Publish Broadcast
          </button>
          <button type="button" class="btn" (click)="broadcastEmergency(false)">
            Clear
          </button>
        </div>
        @if (notice()) {
          <p class="notice" role="status">{{ notice() }}</p>
        }
      </article>
    </section>
  `,
  styles: `
    .studio-grid {
      display: grid;
      gap: 1.25rem;
    }
    .card {
      background: #ffffff;
      border: 1px solid #cbd5e1;
      border-radius: 12px;
      padding: 1.25rem;
      display: grid;
      gap: 0.85rem;
    }
    .hint {
      margin: 0;
      color: #475569;
    }
    .field-row {
      display: flex;
      flex-wrap: wrap;
      gap: 0.75rem;
      align-items: center;
    }
    .sections-list {
      display: grid;
      gap: 0.5rem;
    }
    .section-pill {
      background: #f1f5f9;
      padding: 0.6rem 0.9rem;
      border-radius: 8px;
    }
    .approval-row {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 1rem;
      padding: 0.6rem;
      border: 1px solid #e2e8f0;
      border-radius: 8px;
    }
    .btn-group {
      display: flex;
      gap: 0.5rem;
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
    .warn {
      color: #9a3412;
      background: #ffedd5;
      padding: 0.6rem;
      border-radius: 8px;
      font-weight: 600;
    }
    .notice {
      color: #1e40af;
      font-weight: 600;
      margin: 0;
    }
  `,
})
export class TduLayoutStudioComponent {
  private readonly api = inject(QmsApiService);

  readonly locales = LAUNCH_LOCALES;
  readonly localeNames = LOCALE_DISPLAY_NAMES;
  readonly presets: readonly LayoutPreset[] = [
    'SPLIT_LEFT_TOKENS_RIGHT_VIDEO',
    'FULL_TOKEN_GRID',
    'SPLIT_TOP_NOW_CALLING_BOTTOM_GRID',
    'PORTRAIT_VERTICAL',
  ];

  readonly sitePublicId = signal('00000000-0000-0000-0000-000000000001');
  readonly profile = signal<DisplayUnitProfile>({
    publicId: '00000000-0000-0000-0000-000000000020',
    displayCode: 'TDU-F1',
    name: 'Main Lobby Token Display',
    layoutPreset: 'SPLIT_LEFT_TOKENS_RIGHT_VIDEO',
    defaultLanguage: 'en',
    audioEnabled: true,
    sections: [
      {
        sectionKey: 'SEC-A',
        title: 'Primary Service Points 1–6',
        servicePointCodes: ['SP-1', 'SP-2', 'SP-3', 'SP-4', 'SP-5', 'SP-6'],
        maxVisibleTokens: 6,
      },
      {
        sectionKey: 'SEC-B',
        title: 'Express & Settlement Counters 1–4',
        servicePointCodes: ['CNT-1', 'CNT-2', 'CNT-3', 'CNT-4'],
        maxVisibleTokens: 4,
      },
    ],
  });

  readonly pendingRequests = signal<LanguageChangeRequestDto[]>([]);
  readonly globalToken = signal<GlobalTokenModeState>({
    enabled: false,
    scope: 'SITE',
    scheduledForNextRollover: false,
    activeTokenCount: 0,
  });
  readonly emergencyMessage = signal('');
  readonly activeBroadcastId = signal<string | null>(null);
  readonly notice = signal('');

  constructor() {
    this.api.listPendingLanguageRequests().subscribe({
      next: (reqs) => this.pendingRequests.set(reqs),
      error: () => undefined,
    });
  }

  onPresetChange(event: Event): void {
    const layoutPreset = (event.target as HTMLSelectElement).value as LayoutPreset;
    this.profile.update((p) => ({ ...p, layoutPreset }));
  }

  onDefaultLangChange(event: Event): void {
    const defaultLanguage = (event.target as HTMLSelectElement).value;
    this.profile.update((p) => ({ ...p, defaultLanguage }));
  }

  onEmergencyInput(event: Event): void {
    this.emergencyMessage.set((event.target as HTMLInputElement).value);
  }

  saveProfile(): void {
    const p = this.profile();
    this.api.updateDisplayProfile(p.publicId, p, 'W/"1"').subscribe({
      next: (saved) => {
        this.profile.set(saved);
        this.notice.set(`Saved TDU profile (${saved.layoutPreset}, ${saved.defaultLanguage.toUpperCase()}).`);
      },
      error: () => this.notice.set('Profile updated locally (connect API to persist).'),
    });
  }

  decide(requestPublicId: string, approved: boolean): void {
    this.api.decideDisplayLanguageRequest(requestPublicId, approved).subscribe({
      next: () => {
        this.pendingRequests.update((list) => list.filter((r) => r.publicId !== requestPublicId));
        this.notice.set(approved ? 'Language request approved.' : 'Language request rejected.');
      },
      error: () => this.notice.set('Could not process approval decision.'),
    });
  }

  toggleGlobalMode(): void {
    const current = this.globalToken();
    this.api.toggleGlobalTokenMode(this.sitePublicId(), !current.enabled, current.scope).subscribe({
      next: (nextState) => {
        this.globalToken.set(nextState);
        this.notice.set('Global Token Mode updated.');
      },
      error: (err) => {
        if (err?.status === 409) {
          this.globalToken.update((s) => ({ ...s, scheduledForNextRollover: true }));
          this.notice.set('Active tokens present (409) — scheduled for NEXT_ROLLOVER.');
        } else {
          this.notice.set('Unable to toggle Global Token Mode (verify MFA step-up & entitlement).');
        }
      },
    });
  }

  broadcastEmergency(active: boolean): void {
    if (!active && this.activeBroadcastId()) {
      this.api.clearEmergencyBroadcast(this.activeBroadcastId()!).subscribe({
        next: () => {
          this.activeBroadcastId.set(null);
          this.notice.set('Emergency broadcast cleared.');
        },
        error: () => this.notice.set('Failed to clear emergency broadcast.'),
      });
      return;
    }
    this.api
      .publishEmergencyBroadcast(this.sitePublicId(), {
        active,
        message: active ? this.emergencyMessage() : '',
        severity: 'CRITICAL',
      })
      .subscribe({
        next: (resp) => {
          if (resp.publicId) {
            this.activeBroadcastId.set(resp.publicId);
          }
          this.notice.set(
            active ? 'Emergency broadcast published (<2s promo pause).' : 'Emergency broadcast cleared.'
          );
        },
        error: () => this.notice.set('Failed to reach signage emergency endpoint.'),
      });
  }
}
