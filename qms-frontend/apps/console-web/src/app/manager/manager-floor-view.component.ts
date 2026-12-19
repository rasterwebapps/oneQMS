import { Component, computed, inject, signal } from '@angular/core';
import {
  FloorChatMessageDto,
  FloorCounterStatusDto,
  QmsApiService,
  WebhookDlqDeliveryDto,
} from '@oneqms/api-client';
import { StatusBadgeComponent } from '@oneqms/ui';

/**
 * Live Manager Real-Time Floor View, Operator–Manager Chat (FR-OPR-010),
 * Emergency Broadcast Panel (FR-DSP-009), and Webhook DLQ Replay Console (INT-WH-004).
 */
@Component({
  selector: 'qms-manager-floor-view',
  standalone: true,
  imports: [StatusBadgeComponent],
  template: `
    <section aria-label="Manager Real-Time Floor View" class="floor-grid">
      <header class="floor-toolbar">
        <div>
          <h2>Manager Live Floor View &amp; Operations Control</h2>
          <p class="meta">Real-time service point status, SLA alerts, Emergency Broadcast &amp; Webhook DLQ replay</p>
        </div>
        <button type="button" class="btn primary" (click)="refreshAll()">Refresh Floor</button>
      </header>

      @if (breachedCounters().length > 0) {
        <div role="alert" class="sla-alert-banner">
          <strong>SLA BREACH ALERT (AC-21):</strong>
          {{ breachedCounters().length }} counter(s) exceeded wait threshold!
          <button type="button" class="btn-beeper" (click)="playSlaBeeper()">Play Audible Beeper</button>
        </div>
      }

      @if (notice()) {
        <p role="status" class="status-note">{{ notice() }}</p>
      }

      <div class="counters-grid">
        @for (c of counters(); track c.servicePointPublicId) {
          <article class="counter-card" [class.breach]="c.slaBreached">
            <header class="card-top">
              <strong>{{ c.code }} — {{ c.displayName }}</strong>
              <qms-status-badge
                [label]="c.status"
                [severity]="c.slaBreached ? 'danger' : (c.status === 'ACTIVE' ? 'ok' : 'neutral')"
              />
            </header>
            <p class="meta">Current Token: <strong>{{ c.currentTokenNumber || '—' }}</strong></p>
            <p class="meta">Waiting: <strong>{{ c.waitingCount }}</strong> | Max Wait: <strong>{{ c.maxWaitSeconds }}s</strong> / SLA {{ c.slaWaitSeconds }}s</p>
            <div class="card-actions">
              <button type="button" class="btn" (click)="invokeIdleCounter(c.servicePointPublicId, c.code)">
                1-Click Activate
              </button>
              <button type="button" class="btn primary" (click)="notifyCounterSurge(c.code)">
                Send Surge Alert
              </button>
            </div>
          </article>
        } @empty {
          <p class="meta">No active counters found for this site. Sign in or refresh floor.</p>
        }
      </div>

      <div class="ops-split">
        <section class="panel" aria-label="Operator-Manager Live Chat">
          <h3>Operator–Manager Floor Chat (FR-OPR-010)</h3>
          <div class="chat-log">
            @for (msg of chatMessages(); track msg.id) {
              <div class="chat-item">
                <strong>{{ msg.senderId }}</strong> [{{ msg.senderRole }}]: {{ msg.body }}
              </div>
            } @empty {
              <p class="meta">No floor chat messages yet.</p>
            }
          </div>
          <div class="input-row">
            <input
              type="text"
              aria-label="Send message to floor operators"
              [value]="draftChat()"
              (input)="onDraftInput($event)"
              placeholder="Send instruction to counter operators..."
            />
            <button type="button" class="btn primary" (click)="sendChat()">Send</button>
          </div>
        </section>

        <section class="panel" aria-label="Emergency Broadcast Control">
          <h3>Emergency Display Override (&lt;2s, FR-DSP-009)</h3>
          <div class="input-row">
            <input
              type="text"
              aria-label="Emergency broadcast message"
              [value]="emergencyText()"
              (input)="onEmergencyInput($event)"
              placeholder="Enter urgent safety/evacuation announcement..."
            />
          </div>
          <div class="card-actions">
            <button type="button" class="btn danger" (click)="triggerEmergency()">Broadcast to All TDUs</button>
            @if (activeBroadcastId()) {
              <button type="button" class="btn" (click)="clearEmergency()">Clear Broadcast</button>
            }
          </div>

          <h3>Webhook Dead-Letter Queue Replay (INT-WH-004)</h3>
          <div class="dlq-list">
            @for (item of dlqItems(); track item.deliveryId) {
              <div class="dlq-row">
                <span>#{{ item.deliveryId }} · {{ item.eventType }} ({{ item.lastHttpStatus ?? 'ERR' }})</span>
                <button type="button" class="btn" (click)="replayDlq(item.deliveryId)">Replay</button>
              </div>
            } @empty {
              <p class="meta">Webhook DLQ is empty — all host notifications healthy.</p>
            }
          </div>
        </section>
      </div>
    </section>
  `,
  styles: `
    .floor-grid { display: grid; gap: 1.25rem; }
    .floor-toolbar { display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 1rem; }
    .sla-alert-banner {
      background: #fee2e2;
      border: 2px solid #dc2626;
      color: #991b1b;
      padding: 0.9rem 1.2rem;
      border-radius: 10px;
      display: flex;
      justify-content: space-between;
      align-items: center;
      flex-wrap: wrap;
      gap: 0.75rem;
    }
    .status-note { background: #eff6ff; border: 1px solid #2563eb; color: #1e3a8a; padding: 0.65rem 1rem; border-radius: 8px; font-weight: 700; margin: 0; }
    .btn-beeper { background: #991b1b; color: #ffffff; border: none; padding: 0.5rem 0.9rem; border-radius: 8px; font-weight: 700; cursor: pointer; }
    .counters-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(260px, 1fr)); gap: 1rem; }
    .counter-card { background: #ffffff; border: 2px solid #cbd5e1; border-radius: 12px; padding: 1rem; display: grid; gap: 0.5rem; }
    .counter-card.breach { border-color: #dc2626; background: #fef2f2; }
    .card-top { display: flex; justify-content: space-between; align-items: center; gap: 0.5rem; }
    .meta { margin: 0; color: #334155; font-size: 0.92rem; }
    .card-actions { display: flex; gap: 0.5rem; flex-wrap: wrap; margin-top: 0.35rem; }
    .btn { min-height: 40px; padding: 0.4rem 0.85rem; border-radius: 8px; border: 2px solid #0f172a; background: #ffffff; font-weight: 700; cursor: pointer; }
    .btn.primary { background: #1d4ed8; border-color: #1d4ed8; color: #ffffff; }
    .btn.danger { background: #b91c1c; border-color: #b91c1c; color: #ffffff; }
    .ops-split { display: grid; grid-template-columns: repeat(auto-fit, minmax(340px, 1fr)); gap: 1rem; }
    .panel { background: #ffffff; border: 1px solid #cbd5e1; border-radius: 12px; padding: 1.25rem; display: grid; gap: 0.75rem; align-content: start; }
    .chat-log, .dlq-list { display: grid; gap: 0.45rem; max-height: 200px; overflow-y: auto; }
    .dlq-row { display: flex; justify-content: space-between; align-items: center; gap: 0.5rem; background: #f8fafc; padding: 0.45rem 0.65rem; border-radius: 8px; }
    .input-row { display: flex; gap: 0.5rem; }
    .input-row input { flex: 1; min-height: 42px; padding: 0 0.75rem; border-radius: 8px; border: 1px solid #64748b; }
  `,
})
export class ManagerFloorViewComponent {
  private readonly api = inject(QmsApiService);

  readonly sitePublicId = signal('00000000-0000-0000-0000-000000000001');
  readonly counters = signal<FloorCounterStatusDto[]>([]);
  readonly breachedCounters = computed(() => this.counters().filter((c) => c.slaBreached));
  readonly chatMessages = signal<FloorChatMessageDto[]>([]);
  readonly dlqItems = signal<WebhookDlqDeliveryDto[]>([]);
  readonly draftChat = signal('');
  readonly emergencyText = signal('');
  readonly activeBroadcastId = signal<string | null>(null);
  readonly notice = signal('');

  constructor() {
    this.api.listSites().subscribe({
      next: (sites) => {
        if (sites.length > 0) {
          this.sitePublicId.set(sites[0].publicId);
        }
        this.refreshAll();
      },
      error: () => this.refreshAll(),
    });
  }

  refreshAll(): void {
    const siteId = this.sitePublicId();
    this.api.getSiteFloorStatus(siteId).subscribe({ next: (rows) => this.counters.set(rows), error: () => undefined });
    this.api.listFloorChat(siteId).subscribe({ next: (msgs) => this.chatMessages.set(msgs), error: () => undefined });
    this.api.listWebhookDlq().subscribe({ next: (rows) => this.dlqItems.set(rows), error: () => undefined });
  }

  invokeIdleCounter(servicePointPublicId: string, code: string): void {
    this.api.updateServicePointStatus(servicePointPublicId, 'ACTIVE').subscribe({
      next: () => {
        this.notice.set(`Activated service point ${code}.`);
        this.refreshAll();
      },
      error: () => this.notice.set(`Unable to activate ${code} — check authentication and license cap.`),
    });
  }

  notifyCounterSurge(code: string): void {
    this.api.postFloorChat(this.sitePublicId(), `Surge alert: priority attention requested at ${code}.`).subscribe({
      next: (msg) => {
        this.chatMessages.update((list) => [...list, msg]);
        this.notice.set(`Surge alert posted for ${code}.`);
      },
      error: () => this.notice.set('Unable to post surge alert.'),
    });
  }

  playSlaBeeper(): void {
    if (typeof window === 'undefined' || !('AudioContext' in window)) return;
    const ctx = new AudioContext();
    const osc = ctx.createOscillator();
    osc.frequency.value = 880;
    osc.connect(ctx.destination);
    osc.start();
    osc.stop(ctx.currentTime + 0.18);
    osc.onended = () => void ctx.close().catch(() => undefined);
  }

  onDraftInput(event: Event): void {
    this.draftChat.set((event.target as HTMLInputElement).value);
  }

  onEmergencyInput(event: Event): void {
    this.emergencyText.set((event.target as HTMLInputElement).value);
  }

  sendChat(): void {
    const text = this.draftChat().trim();
    if (!text) return;
    this.api.postFloorChat(this.sitePublicId(), text).subscribe({
      next: (msg) => {
        this.chatMessages.update((msgs) => [...msgs, msg]);
        this.draftChat.set('');
      },
      error: () => this.notice.set('Failed to send floor chat message.'),
    });
  }

  triggerEmergency(): void {
    const msg = this.emergencyText().trim();
    if (!msg) return;
    this.api
      .publishEmergencyBroadcast(this.sitePublicId(), {
        active: true,
        message: msg,
        severity: 'CRITICAL',
      })
      .subscribe({
        next: (res) => {
          this.activeBroadcastId.set(res.publicId ?? 'active');
          this.notice.set('Emergency Broadcast active across all site TDUs.');
        },
        error: () => this.notice.set('Failed to trigger Emergency Broadcast.'),
      });
  }

  clearEmergency(): void {
    const id = this.activeBroadcastId();
    if (!id) return;
    this.api.clearEmergencyBroadcast(id).subscribe({
      next: () => {
        this.activeBroadcastId.set(null);
        this.emergencyText.set('');
        this.notice.set('Emergency Broadcast cleared — displays resumed normal mode.');
      },
      error: () => this.notice.set('Failed to clear Emergency Broadcast.'),
    });
  }

  replayDlq(deliveryId: number): void {
    this.api.replayWebhookDlq(deliveryId).subscribe({
      next: () => {
        this.dlqItems.update((l) => l.filter((d) => d.deliveryId !== deliveryId));
        this.notice.set(`Re-queued webhook delivery #${deliveryId} for immediate retry.`);
      },
      error: () => this.notice.set(`Failed to replay delivery #${deliveryId}.`),
    });
  }
}
