import { HttpClient } from '@angular/common/http';
import { Component, OnDestroy, inject, signal } from '@angular/core';
import { QMS_API_BASE_PATH } from '@oneqms/api-client';
import { LaunchLocale, resolveLabel } from '@oneqms/i18n';
import { LanguageSwitcherComponent } from '@oneqms/ui';

interface VisitorLiveStatus {
  readonly tokenNumber: string;
  readonly serviceName: string;
  readonly queueAhead: number;
  readonly estimatedWaitMinutes: number;
  readonly confidenceBandMinutes: number;
  readonly feedbackSubmitted: boolean;
}

@Component({
  selector: 'qms-visitor-root',
  standalone: true,
  imports: [LanguageSwitcherComponent],
  template: `
    <div class="visitor-shell" [attr.lang]="locale()" [attr.dir]="rtlMode() ? 'rtl' : 'ltr'">
      <header class="visitor-header">
        <div class="header-row">
          <h1>{{ t('app.title') }}</h1>
          <button type="button" class="rtl-btn" (click)="rtlMode.set(!rtlMode())">
            {{ rtlMode() ? 'LTR' : 'RTL' }}
          </button>
        </div>
        <qms-language-switcher [activeLocale]="locale()" (localeSelected)="locale.set($event)" />
      </header>

      <main class="visitor-card" aria-label="Live Virtual Token Tracker">
        <div class="token-pill">{{ t('display.token') }} ({{ streamState() }})</div>
        <div class="token-value">{{ status().tokenNumber }}</div>
        <p class="svc-name">{{ status().serviceName }}</p>

        <div class="eta-grid">
          <div class="eta-box">
            <span class="eta-label">Ahead in Queue</span>
            <strong>{{ status().queueAhead }}</strong>
          </div>
          <div class="eta-box">
            <span class="eta-label">Estimated Wait</span>
            <strong>~{{ status().estimatedWaitMinutes }} min (±{{ status().confidenceBandMinutes }})</strong>
          </div>
        </div>

        <div class="visitor-actions">
          <button type="button" class="btn primary" (click)="refreshStatus()">Refresh Live Position</button>
          <button type="button" class="btn" [disabled]="delayUsed() || leftQueue()" (click)="delayOnce()">
            Need More Time (Delay Once)
          </button>
          <button type="button" class="btn danger" [disabled]="leftQueue()" (click)="leaveQueue()">
            Leave Queue
          </button>
        </div>

        @if (!status().feedbackSubmitted) {
          <section class="feedback-box" aria-label="Service Rating">
            <h2>Rate Your Experience</h2>
            <div class="stars" role="group" aria-label="1 to 5 star rating">
              @for (star of [1, 2, 3, 4, 5]; track star) {
                <button
                  type="button"
                  class="star-btn"
                  [class.selected]="selectedRating() >= star"
                  (click)="selectedRating.set(star)"
                >
                  ★ {{ star }}
                </button>
              }
            </div>
            <button
              type="button"
              class="btn"
              [disabled]="selectedRating() === 0"
              (click)="submitFeedback()"
            >
              Submit Feedback
            </button>
          </section>
        } @else {
          <p class="thanks" role="status">Thank you for your feedback!</p>
        }

        @if (message()) {
          <p class="note" role="status">{{ message() }}</p>
        }
      </main>
    </div>
  `,
  styles: `
    .visitor-shell {
      min-height: 100vh;
      background: #f8fafc;
      color: #0f172a;
      padding: 1rem;
      display: grid;
      gap: 1rem;
      align-content: start;
      max-width: 520px;
      margin: 0 auto;
    }
    .visitor-header { display: grid; gap: 0.75rem; }
    .header-row { display: flex; justify-content: space-between; align-items: center; }
    .rtl-btn { min-height: 36px; padding: 0.25rem 0.65rem; border-radius: 6px; border: 1px solid #334155; background: #fff; font-weight: 700; cursor: pointer; }
    .visitor-card {
      background: #ffffff;
      border: 2px solid #0f172a;
      border-radius: 16px;
      padding: 1.5rem;
      text-align: center;
      display: grid;
      gap: 1rem;
    }
    .token-value { font-size: 4rem; font-weight: 900; color: #1d4ed8; }
    .eta-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 0.75rem; }
    .eta-box { background: #f1f5f9; border-radius: 10px; padding: 0.85rem; display: grid; gap: 0.25rem; }
    .visitor-actions { display: grid; gap: 0.5rem; }
    .stars { display: flex; justify-content: center; gap: 0.4rem; flex-wrap: wrap; }
    .star-btn { min-height: 44px; padding: 0.4rem 0.75rem; border-radius: 8px; border: 2px solid #334155; background: #ffffff; font-weight: 700; cursor: pointer; }
    .star-btn.selected { background: #facc15; border-color: #ca8a04; }
    .btn { min-height: 48px; border-radius: 10px; border: 2px solid #0f172a; background: #ffffff; font-weight: 800; cursor: pointer; }
    .btn.primary { background: #1d4ed8; border-color: #1d4ed8; color: #ffffff; }
    .btn.danger { background: #b91c1c; border-color: #b91c1c; color: #ffffff; }
    .btn:disabled { opacity: 0.45; cursor: not-allowed; }
    .thanks { color: #15803d; font-weight: 800; }
  `,
})
export class VisitorAppComponent implements OnDestroy {
  private readonly http = inject(HttpClient);
  private sseSource: EventSource | null = null;

  readonly locale = signal<LaunchLocale>('en');
  readonly rtlMode = signal(false);
  readonly streamState = signal<'SSE_LIVE' | 'POLLING'>('POLLING');
  readonly delayUsed = signal(false);
  readonly leftQueue = signal(false);
  readonly signedPass = signal<string>(
    typeof window !== 'undefined'
      ? new URLSearchParams(window.location.search).get('pass') || ''
      : ''
  );
  readonly selectedRating = signal(0);
  readonly message = signal('');
  readonly status = signal<VisitorLiveStatus>({
    tokenNumber: '---',
    serviceName: 'Scan ticket QR to track live queue',
    queueAhead: 0,
    estimatedWaitMinutes: 0,
    confidenceBandMinutes: 0,
    feedbackSubmitted: false,
  });

  private pollTimer: ReturnType<typeof setInterval> | null = null;

  constructor() {
    if (this.signedPass()) {
      this.refreshStatus();
      this.connectSseStream();
    } else {
      this.message.set('Scan your ticket QR code to load your signed live pass.');
    }
  }

  t(key: Parameters<typeof resolveLabel>[1]): string {
    return resolveLabel(this.locale(), key);
  }

  /** INT-WS-006: SSE live stream with automatic polling fallback for mobile visitor PWA */
  private connectSseStream(): void {
    const pass = this.signedPass();
    if (!pass || typeof EventSource === 'undefined') {
      this.startPollingFallback();
      return;
    }
    this.sseSource = new EventSource(
      `${QMS_API_BASE_PATH}/public/visitor/stream?pass=${encodeURIComponent(pass)}`
    );
    this.sseSource.addEventListener('status', (ev: MessageEvent) => {
      try {
        this.status.set(JSON.parse(String(ev.data)) as VisitorLiveStatus);
        this.streamState.set('SSE_LIVE');
      } catch {
        this.startPollingFallback();
      }
    });
    this.sseSource.onerror = () => {
      this.sseSource?.close();
      this.sseSource = null;
      this.streamState.set('POLLING');
      this.startPollingFallback();
    };
  }

  private startPollingFallback(): void {
    if (this.pollTimer || !this.signedPass()) {
      return;
    }
    this.pollTimer = setInterval(() => this.refreshStatus(), 15_000);
  }

  refreshStatus(): void {
    if (!this.signedPass()) {
      this.message.set('Scan your ticket QR code to load your signed live pass.');
      return;
    }
    this.http
      .get<VisitorLiveStatus>(`${QMS_API_BASE_PATH}/public/visitor/status`, {
        params: { pass: this.signedPass() },
      })
      .subscribe({
        next: (live) => {
          this.status.set(live);
          this.message.set('Updated live queue position.');
        },
        error: () => this.message.set('Unable to refresh right now — retrying shortly.'),
      });
  }

  delayOnce(): void {
    if (!this.signedPass()) {
      this.delayUsed.set(true);
      this.status.update((s) => ({ ...s, queueAhead: s.queueAhead + 3 }));
      this.message.set('One-time delay applied (+3 queue positions).');
      return;
    }
    this.http
      .post<VisitorLiveStatus>(`${QMS_API_BASE_PATH}/public/visitor/delay`, {
        pass: this.signedPass(),
        extraSlots: 3,
      })
      .subscribe({
        next: (updated) => {
          this.delayUsed.set(true);
          this.status.set(updated);
          this.message.set('One-time delay applied.');
        },
        error: () => this.message.set('One-time delay already used or pass expired.'),
      });
  }

  leaveQueue(): void {
    if (!this.signedPass()) {
      this.leftQueue.set(true);
      this.message.set('You have left the queue.');
      return;
    }
    this.http
      .post(`${QMS_API_BASE_PATH}/public/visitor/leave`, { pass: this.signedPass() })
      .subscribe({
        next: () => {
          this.leftQueue.set(true);
          this.message.set('You have left the queue — thank you for letting us know.');
        },
        error: () => this.message.set('Could not leave queue.'),
      });
  }

  submitFeedback(): void {
    if (!this.signedPass()) {
      this.status.update((s) => ({ ...s, feedbackSubmitted: true }));
      return;
    }
    this.http
      .post(`${QMS_API_BASE_PATH}/public/visitor/feedback`, {
        pass: this.signedPass(),
        rating: this.selectedRating(),
        comment: '',
        locale: this.locale(),
      })
      .subscribe({
        next: () => this.status.update((s) => ({ ...s, feedbackSubmitted: true })),
        error: () => this.message.set('Could not submit feedback (already submitted or expired pass).'),
      });
  }

  ngOnDestroy(): void {
    this.sseSource?.close();
    if (this.pollTimer) {
      clearInterval(this.pollTimer);
    }
  }
}
