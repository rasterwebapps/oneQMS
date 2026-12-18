import { Component, computed, signal } from '@angular/core';
import { StatusBadgeComponent } from '@oneqms/ui';

interface FloorCounterTile {
  readonly code: string;
  readonly operatorName: string;
  readonly status: 'ACTIVE' | 'IDLE' | 'PAUSED';
  readonly currentToken: string | null;
  readonly waitingCount: number;
  readonly maxWaitSeconds: number;
  readonly slaWaitSeconds: number;
}

interface FloorChatMessage {
  readonly id: string;
  readonly sender: string;
  readonly text: string;
  readonly time: string;
}

@Component({
  selector: 'qms-manager-floor-view',
  standalone: true,
  imports: [StatusBadgeComponent],
  template: `
    <section aria-label="Manager Real-Time Floor View" class="floor-grid">
      @if (breachedCounters().length > 0) {
        <div role="alert" class="sla-alert-banner">
          <strong>SLA BREACH ALERT (AC-21):</strong>
          {{ breachedCounters().length }} counter(s) exceeded wait threshold!
          <button type="button" class="btn-beeper" (click)="playSlaBeeper()">Test Audible Beeper</button>
        </div>
      }

      <div class="counters-grid">
        @for (c of counters(); track c.code) {
          <article class="counter-card" [class.breach]="c.maxWaitSeconds > c.slaWaitSeconds">
            <header class="card-top">
              <strong>{{ c.code }}</strong>
              <qms-status-badge
                [label]="c.status"
                [severity]="c.maxWaitSeconds > c.slaWaitSeconds ? 'danger' : (c.status === 'ACTIVE' ? 'ok' : 'neutral')"
              />
            </header>
            <p class="meta">Operator: {{ c.operatorName }} | Current: {{ c.currentToken || '—' }}</p>
            <p class="meta">Waiting: <strong>{{ c.waitingCount }}</strong> | Max Wait: <strong>{{ c.maxWaitSeconds }}s</strong></p>
            <div class="card-actions">
              <button type="button" class="btn" (click)="invokeIdleCounter(c.code)">1-Click Invoke</button>
              <button type="button" class="btn primary" (click)="boostPriority(c.code)">Priority Boost</button>
            </div>
          </article>
        }
      </div>

      <section class="chat-panel" aria-label="Operator-Manager Live Chat">
        <h3>Operator–Manager Floor Chat (FR-OPR-010)</h3>
        <div class="chat-log">
          @for (msg of chatMessages(); track msg.id) {
            <div class="chat-item">
              <strong>{{ msg.sender }}</strong> ({{ msg.time }}): {{ msg.text }}
            </div>
          }
        </div>
        <div class="chat-input-row">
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
    </section>
  `,
  styles: `
    .floor-grid { display: grid; gap: 1.25rem; }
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
    .btn-beeper {
      background: #991b1b;
      color: #ffffff;
      border: none;
      padding: 0.5rem 0.9rem;
      border-radius: 8px;
      font-weight: 700;
      cursor: pointer;
    }
    .counters-grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(260px, 1fr));
      gap: 1rem;
    }
    .counter-card {
      background: #ffffff;
      border: 2px solid #cbd5e1;
      border-radius: 12px;
      padding: 1rem;
      display: grid;
      gap: 0.5rem;
    }
    .counter-card.breach {
      border-color: #dc2626;
      background: #fef2f2;
    }
    .card-top { display: flex; justify-content: space-between; align-items: center; }
    .meta { margin: 0; color: #334155; }
    .card-actions { display: flex; gap: 0.5rem; margin-top: 0.35rem; }
    .btn {
      min-height: 40px;
      padding: 0.4rem 0.8rem;
      border-radius: 8px;
      border: 2px solid #0f172a;
      background: #ffffff;
      font-weight: 700;
      cursor: pointer;
    }
    .btn.primary { background: #1d4ed8; border-color: #1d4ed8; color: #ffffff; }
    .chat-panel {
      background: #ffffff;
      border: 1px solid #cbd5e1;
      border-radius: 12px;
      padding: 1.25rem;
      display: grid;
      gap: 0.75rem;
    }
    .chat-log { display: grid; gap: 0.4rem; max-height: 180px; overflow-y: auto; }
    .chat-input-row { display: flex; gap: 0.5rem; }
    .chat-input-row input { flex: 1; min-height: 42px; padding: 0 0.75rem; border-radius: 8px; border: 1px solid #64748b; }
  `,
})
export class ManagerFloorViewComponent {
  readonly counters = signal<FloorCounterTile[]>([
    { code: 'SP-1', operatorName: 'Operator 1', status: 'ACTIVE', currentToken: 'G-041', waitingCount: 4, maxWaitSeconds: 420, slaWaitSeconds: 600 },
    { code: 'CNT-1', operatorName: 'Counter 1', status: 'ACTIVE', currentToken: 'C-019', waitingCount: 9, maxWaitSeconds: 820, slaWaitSeconds: 600 },
    { code: 'CNT-2', operatorName: 'Counter 2', status: 'IDLE', currentToken: null, waitingCount: 0, maxWaitSeconds: 0, slaWaitSeconds: 600 },
  ]);

  readonly breachedCounters = computed(() =>
    this.counters().filter((c) => c.maxWaitSeconds > c.slaWaitSeconds)
  );

  readonly chatMessages = signal<FloorChatMessage[]>([
    { id: '1', sender: 'Site Manager', text: 'Counter 2 please open for surge overflow.', time: '10:15' },
  ]);
  readonly draftChat = signal('');

  invokeIdleCounter(code: string): void {
    this.counters.update((list) =>
      list.map((c) => (c.code === code ? { ...c, status: 'ACTIVE' } : c))
    );
  }

  boostPriority(code: string): void {
    this.chatMessages.update((msgs) => [
      ...msgs,
      { id: String(Date.now()), sender: 'System', text: `Priority boost applied for ${code} queue.`, time: 'now' },
    ]);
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

  sendChat(): void {
    const text = this.draftChat().trim();
    if (!text) return;
    this.chatMessages.update((msgs) => [
      ...msgs,
      { id: String(Date.now()), sender: 'Site Manager', text, time: new Date().toTimeString().slice(0, 5) },
    ]);
    this.draftChat.set('');
  }
}
