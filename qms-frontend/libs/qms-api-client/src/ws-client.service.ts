import { Injectable, signal } from '@angular/core';
import { WsEnvelope } from './models';

export type WsConnectionState = 'DISCONNECTED' | 'CONNECTING' | 'CONNECTED' | 'RESYNCING';

/**
 * Pure sequence tracker for qms.v1 WebSocket self-healing projection (AC-05).
 * Detects sequence gaps and triggers RESYNC(lastSeq) cleanly.
 */
export class WsSequenceTracker {
  private lastSeq = 0;

  get currentSeq(): number {
    return this.lastSeq;
  }

  reset(): void {
    this.lastSeq = 0;
  }

  accept(envelope: Pick<WsEnvelope, 'seq' | 'eventType'>): 'APPLY' | 'DUPLICATE' | 'RESYNC_NEEDED' {
    if (envelope.eventType === 'RESYNC_REQUIRED') {
      return 'RESYNC_NEEDED';
    }
    if (envelope.eventType === 'STATE_SNAPSHOT') {
      this.lastSeq = envelope.seq;
      return 'APPLY';
    }
    if (envelope.seq <= this.lastSeq) {
      return 'DUPLICATE';
    }
    if (this.lastSeq > 0 && envelope.seq > this.lastSeq + 1) {
      return 'RESYNC_NEEDED';
    }
    this.lastSeq = envelope.seq;
    return 'APPLY';
  }
}

export function resolveWsAbsoluteUrl(wsEndpoint: string, channel?: string): string {
  let base = wsEndpoint;
  if (base.startsWith('/') && typeof window !== 'undefined') {
    const scheme = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
    base = `${scheme}//${window.location.host}${base}`;
  }
  if (!channel) {
    return base;
  }
  const sep = base.includes('?') ? '&' : '?';
  return `${base}${sep}channel=${encodeURIComponent(channel)}`;
}

@Injectable({ providedIn: 'root' })
export class QmsWebSocketClient {
  private socket: WebSocket | null = null;
  private heartbeatTimer: ReturnType<typeof setInterval> | null = null;
  private reconnectTimer: ReturnType<typeof setTimeout> | null = null;
  private reconnectAttempt = 0;
  private manualDisconnect = false;
  private activeChannel = '';
  private readonly tracker = new WsSequenceTracker();

  readonly connectionState = signal<WsConnectionState>('DISCONNECTED');
  readonly lastEvent = signal<WsEnvelope | null>(null);

  /**
   * Connects using a single-use 30s ticket obtained via POST /api/v1/ws/ticket (INT-WS-002).
   * Supports automatic jittered exponential backoff reconnect when ticketFetcher is provided.
   * Bearer JWT is NEVER placed in query strings or WebSocket URLs.
   */
  connectWithTicket(
    wsEndpointOrUrl: string,
    ticket: string,
    onEvent: (event: WsEnvelope) => void,
    options?: {
      readonly channel?: string;
      readonly ticketFetcher?: () => Promise<{ readonly wsEndpoint: string; readonly ticket: string }>;
    }
  ): void {
    this.clearTimers();
    if (this.socket) {
      this.manualDisconnect = true;
      this.socket.close();
      this.socket = null;
    }
    this.manualDisconnect = false;

    const channel = options?.channel ?? '';
    if (channel !== this.activeChannel) {
      this.tracker.reset();
      this.activeChannel = channel;
    }

    this.connectionState.set('CONNECTING');
    const targetBase = resolveWsAbsoluteUrl(wsEndpointOrUrl, channel || undefined);
    const separator = targetBase.includes('?') ? '&' : '?';
    const socket = new WebSocket(`${targetBase}${separator}ticket=${encodeURIComponent(ticket)}`, [
      'qms.v1',
    ]);
    this.socket = socket;

    socket.onopen = () => {
      this.reconnectAttempt = 0;
      this.connectionState.set('CONNECTED');
      if (this.tracker.currentSeq > 0) {
        this.requestResync();
      }
      this.heartbeatTimer = setInterval(() => {
        if (this.socket && this.socket.readyState === WebSocket.OPEN) {
          this.socket.send(JSON.stringify({ type: 'PING' }));
        }
      }, 20_000);
    };

    socket.onmessage = (msg) => {
      try {
        const raw = JSON.parse(String(msg.data)) as Record<string, unknown>;
        if (raw['type'] === 'PONG') {
          return;
        }
        const normalizedType = String(raw['eventType'] ?? raw['type'] ?? 'TOKEN_UPDATED') as WsEnvelope['eventType'];
        const envelope: WsEnvelope = {
          protocol: 'qms.v1',
          seq: Number(raw['seq'] ?? 0),
          eventType: normalizedType,
          timestampUtc: String(raw['timestampUtc'] ?? raw['ts'] ?? new Date().toISOString()),
          payload: raw['payload'],
        };

        const decision = this.tracker.accept(envelope);
        if (decision === 'RESYNC_NEEDED') {
          this.connectionState.set('RESYNCING');
          this.requestResync();
          return;
        }
        if (decision === 'APPLY') {
          this.connectionState.set('CONNECTED');
          this.lastEvent.set(envelope);
          onEvent(envelope);
        }
      } catch {
        this.requestResync();
      }
    };

    socket.onerror = () => {
      this.connectionState.set('DISCONNECTED');
    };

    socket.onclose = () => {
      this.clearTimers();
      this.connectionState.set('DISCONNECTED');
      if (!this.manualDisconnect && options?.ticketFetcher) {
        const delayMs = Math.min(30_000, 1000 * Math.pow(2, this.reconnectAttempt)) + Math.floor(Math.random() * 500);
        this.reconnectAttempt++;
        this.reconnectTimer = setTimeout(() => {
          void options.ticketFetcher!()
            .then((fresh) => this.connectWithTicket(fresh.wsEndpoint, fresh.ticket, onEvent, options))
            .catch(() => {
              // Retry on next cycle
              this.connectionState.set('DISCONNECTED');
            });
        }, delayMs);
      }
    };
  }

  requestResync(): void {
    if (this.socket && this.socket.readyState === WebSocket.OPEN) {
      this.socket.send(
        JSON.stringify({
          type: 'RESYNC',
          lastSeq: this.tracker.currentSeq,
        })
      );
    }
  }

  disconnect(): void {
    this.manualDisconnect = true;
    this.clearTimers();
    if (this.socket) {
      this.socket.close();
      this.socket = null;
    }
    this.connectionState.set('DISCONNECTED');
  }

  private clearTimers(): void {
    if (this.heartbeatTimer) {
      clearInterval(this.heartbeatTimer);
      this.heartbeatTimer = null;
    }
    if (this.reconnectTimer) {
      clearTimeout(this.reconnectTimer);
      this.reconnectTimer = null;
    }
  }
}
