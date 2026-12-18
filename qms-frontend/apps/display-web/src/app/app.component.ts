import { Component, OnDestroy, computed, inject, signal } from '@angular/core';
import {
  ActiveTokenSummary,
  DisplaySectionConfig,
  DisplayUnitProfile,
  EmergencyBroadcastDto,
  QmsApiService,
  QmsWebSocketClient,
  SignagePlaylistItem,
  WsEnvelope,
} from '@oneqms/api-client';
import {
  LaunchLocale,
  normalizeLocale,
  resolveLabel,
  resolveSynchronizedDisplayAndVoice,
} from '@oneqms/i18n';
import { firstValueFrom } from 'rxjs';
import { DisplayAudioQueueService } from './audio-queue.service';

interface HighlightCallBanner {
  readonly tokenNumber: string;
  readonly servicePointLabel: string;
  readonly effectiveLocale: LaunchLocale;
  readonly voiceLocale: LaunchLocale;
  readonly isSingleCallOverride: boolean;
}

@Component({
  selector: 'qms-display-root',
  standalone: true,
  template: `
    <div class="tdu-screen" [attr.lang]="activeLanguage()">
      @if (emergency()?.active) {
        <div role="alert" class="emergency-banner">
          <strong>{{ labelFor(activeLanguage(), 'display.emergency') }}:</strong>
          {{ emergency()!.message }}
        </div>
      }

      <header class="tdu-header">
        <h1>{{ displayName() }}</h1>
        <span class="conn-pill">{{ wsClient.connectionState() }}</span>
      </header>

      @if (highlightCall(); as call) {
        <section
          aria-live="assertive"
          class="call-highlight"
          [attr.lang]="call.effectiveLocale"
        >
          <div class="call-title">{{ labelFor(call.effectiveLocale, 'display.nowCalling') }}</div>
          <div class="call-number">{{ call.tokenNumber }}</div>
          <div class="call-dest">
            {{ labelFor(call.effectiveLocale, 'display.pleaseProceed') }}
            <strong>{{ call.servicePointLabel }}</strong>
          </div>
          <div class="call-audio-note">
            {{ labelFor(call.effectiveLocale, 'display.promoMuted') }}
            ({{ call.voiceLocale.toUpperCase() }})
          </div>
        </section>
      }

      <main class="tdu-body" [class.with-video]="promoVideoVisible()">
        @if (promoVideoVisible() && activePromo(); as promo) {
          <aside class="promo-zone" aria-label="Promotional Signage">
            <div class="promo-frame">
              <video
                [src]="promo.streamUrl"
                autoplay
                loop
                [muted]="promoMuted()"
                playsinline
              ></video>
              <div class="promo-caption">{{ promo.title }}</div>
            </div>
          </aside>
        }

        <section class="sections-grid" aria-label="Live Token Sections">
          @for (section of sections(); track section.sectionKey) {
            <article class="section-card">
              <h2>{{ section.title }}</h2>
              <div class="token-rows">
                @for (tok of tokensForSection(section); track tok.stagePublicId) {
                  <div class="token-row">
                    <span class="tok-num">{{ tok.tokenNumber }}</span>
                    <span class="tok-arrow">&rarr;</span>
                    <span class="tok-counter">{{ tok.servicePointLabel }}</span>
                  </div>
                } @empty {
                  <div class="empty-row">{{ labelFor(activeLanguage(), 'display.waiting') }}</div>
                }
              </div>
            </article>
          }
        </section>
      </main>
    </div>
  `,
  styles: `
    .tdu-screen {
      min-height: 100vh;
      background: #020617;
      color: #f8fafc;
      display: flex;
      flex-direction: column;
      padding: 1rem 1.5rem;
      gap: 1rem;
    }
    .emergency-banner {
      background: #dc2626;
      color: #ffffff;
      padding: 1rem 1.25rem;
      border-radius: 10px;
      font-size: 1.5rem;
      font-weight: 800;
      text-align: center;
    }
    .tdu-header {
      display: flex;
      justify-content: space-between;
      align-items: center;
    }
    .tdu-header h1 {
      margin: 0;
      font-size: 2rem;
    }
    .conn-pill {
      padding: 0.35rem 0.8rem;
      border-radius: 999px;
      background: #1e293b;
      font-weight: 700;
    }
    .call-highlight {
      background: #facc15;
      color: #020617;
      border-radius: 14px;
      padding: 1.25rem;
      text-align: center;
    }
    .call-title {
      font-size: 1.4rem;
      font-weight: 800;
      text-transform: uppercase;
    }
    .call-number {
      font-size: 4.5rem;
      font-weight: 900;
      line-height: 1.05;
    }
    .call-dest {
      font-size: 1.8rem;
    }
    .call-audio-note {
      font-size: 0.95rem;
      font-weight: 700;
      margin-top: 0.35rem;
    }
    .tdu-body {
      display: grid;
      grid-template-columns: 1fr;
      gap: 1.25rem;
      flex: 1;
    }
    .tdu-body.with-video {
      grid-template-columns: 1fr 1.6fr;
    }
    .promo-frame {
      background: #0f172a;
      border-radius: 12px;
      overflow: hidden;
      height: 100%;
      display: flex;
      flex-direction: column;
    }
    .promo-frame video {
      width: 100%;
      flex: 1;
      object-fit: cover;
    }
    .promo-caption {
      padding: 0.65rem 1rem;
      font-weight: 600;
      background: #1e293b;
    }
    .sections-grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(320px, 1fr));
      gap: 1rem;
    }
    .section-card {
      background: #0f172a;
      border: 2px solid #334155;
      border-radius: 12px;
      padding: 1rem;
    }
    .section-card h2 {
      margin: 0 0 0.75rem;
      font-size: 1.4rem;
      color: #38bdf8;
    }
    .token-rows {
      display: grid;
      gap: 0.65rem;
    }
    .token-row {
      display: flex;
      justify-content: space-between;
      align-items: center;
      background: #1e293b;
      padding: 0.85rem 1.15rem;
      border-radius: 10px;
      font-size: 1.9rem;
      font-weight: 800;
    }
    .tok-num {
      color: #fde047;
    }
    .empty-row {
      color: #94a3b8;
      padding: 1rem 0;
    }
  `,
})
export class DisplayAppComponent implements OnDestroy {
  private readonly api = inject(QmsApiService);
  private readonly audioQueue = inject(DisplayAudioQueueService);
  readonly wsClient = inject(QmsWebSocketClient);
  private highlightTimer: ReturnType<typeof setTimeout> | null = null;

  readonly displayName = signal('Main Floor Token Display');
  readonly defaultLanguage = signal<LaunchLocale>('en');
  readonly activeLanguage = computed(() => this.highlightCall()?.effectiveLocale ?? this.defaultLanguage());

  readonly sections = signal<DisplaySectionConfig[]>([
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
  ]);

  readonly activeTokens = signal<ActiveTokenSummary[]>([]);
  readonly highlightCall = signal<HighlightCallBanner | null>(null);
  readonly activePromo = signal<SignagePlaylistItem | null>(null);
  readonly emergency = signal<EmergencyBroadcastDto | null>(null);

  /** FR-DSP-007: Promo video pauses during emergency broadcast and mutes/auto-ducks during calls. */
  readonly promoVideoVisible = computed(() => !this.emergency()?.active && !!this.activePromo());
  readonly promoMuted = computed(
    () => (this.activePromo()?.mutedByDefault ?? true) || this.highlightCall() !== null
  );

  constructor() {
    const channel =
      typeof window !== 'undefined'
        ? new URLSearchParams(window.location.search).get('channel') ?? 'tenant:1:site:1:display'
        : 'tenant:1:site:1:display';
    this.connectDisplayStream(channel);
  }

  labelFor(locale: LaunchLocale, key: Parameters<typeof resolveLabel>[1]): string {
    return resolveLabel(locale, key);
  }

  tokensForSection(section: DisplaySectionConfig): ActiveTokenSummary[] {
    return this.activeTokens()
      .filter(
        (t) =>
          section.servicePointCodes.includes(t.servicePointCode ?? t.servicePointLabel) ||
          section.servicePointCodes.includes(t.servicePointLabel)
      )
      .slice(0, section.maxVisibleTokens);
  }

  /**
   * Synchronizes display highlight text and spoken voice language (GAP-01),
   * queues FIFO audio playback, and handles full WS event lifecycle.
   */
  handleIncomingEvent(event: WsEnvelope): void {
    if (event.eventType === 'TOKEN_CALLED') {
      const token = event.payload as ActiveTokenSummary;
      const syncLang = resolveSynchronizedDisplayAndVoice(
        this.defaultLanguage(),
        token.overrideLanguage ?? token.calledLanguage
      );
      this.highlightCall.set({
        tokenNumber: token.tokenNumber,
        servicePointLabel: token.servicePointLabel ?? token.servicePointCode ?? '',
        effectiveLocale: syncLang.effectiveLocale,
        voiceLocale: syncLang.voiceLocale,
        isSingleCallOverride: syncLang.isSingleCallOverride,
      });
      if (this.highlightTimer) {
        clearTimeout(this.highlightTimer);
      }
      this.highlightTimer = setTimeout(() => this.highlightCall.set(null), 12_000);

      this.activeTokens.update((list) => [
        token,
        ...list.filter((existing) => existing.stagePublicId !== token.stagePublicId),
      ]);

      if (token.audioUrl) {
        this.audioQueue.enqueue({
          id: `${token.stagePublicId ?? token.tokenNumber}-${Date.now()}`,
          locale: syncLang.voiceLocale,
          audioUrl: token.audioUrl,
          chimeFirst: true,
        });
      }
    } else if (event.eventType === 'TOKEN_UPDATED') {
      const updated = event.payload as ActiveTokenSummary;
      const terminal = ['COMPLETED', 'NO_SHOW', 'CANCELLED', 'EXPIRED'].includes(updated.status);
      this.activeTokens.update((list) => {
        const filtered = list.filter(
          (t) => t.stagePublicId !== updated.stagePublicId && t.tokenNumber !== updated.tokenNumber
        );
        return terminal ? filtered : [updated, ...filtered];
      });
    } else if (event.eventType === 'STATE_SNAPSHOT') {
      const snap = event.payload as { activeTokens?: ActiveTokenSummary[] } | null;
      if (snap?.activeTokens) {
        this.activeTokens.set(snap.activeTokens);
      }
    } else if (event.eventType === 'DISPLAY_CONFIG_UPDATED') {
      const cfg = event.payload as Partial<DisplayUnitProfile> | null;
      if (cfg?.defaultLanguage) {
        this.defaultLanguage.set(normalizeLocale(cfg.defaultLanguage));
      }
      if (cfg?.sections && cfg.sections.length > 0) {
        this.sections.set([...cfg.sections]);
      }
    } else if (event.eventType === 'EMERGENCY_BROADCAST') {
      const em = event.payload as EmergencyBroadcastDto;
      this.emergency.set(em);
      if (em?.active) {
        this.audioQueue.clear();
      }
    }
  }

  private connectDisplayStream(channel: string): void {
    const fetchTicket = async () => {
      const resp = await firstValueFrom(this.api.requestWsTicket(channel));
      return {
        wsEndpoint: resp.wsEndpoint ?? resp.wsUrl ?? '/ws/v1',
        ticket: resp.ticket,
      };
    };
    void fetchTicket()
      .then((fresh) => {
        this.wsClient.connectWithTicket(
          fresh.wsEndpoint,
          fresh.ticket,
          (ev) => this.handleIncomingEvent(ev),
          { channel, ticketFetcher: fetchTicket }
        );
      })
      .catch(() => {
        // Offline / preview mode — display remains responsive
      });
  }

  ngOnDestroy(): void {
    if (this.highlightTimer) {
      clearTimeout(this.highlightTimer);
    }
    this.audioQueue.clear();
    this.wsClient.disconnect();
  }
}
