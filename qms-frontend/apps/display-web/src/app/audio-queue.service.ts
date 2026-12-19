import { Injectable, signal } from '@angular/core';

export interface QueuedAudioAnnouncement {
  readonly id: string;
  readonly locale: string;
  readonly audioUrl: string;
  readonly chimeFirst: boolean;
}

/**
 * Strict FIFO Audio Playback Queue for display-web (FR-DSP-006, GAP-03).
 * Guarantees zero overlapping voices, chime-before-voice, quiet-hours attenuation,
 * emergency interruption (`clear()`), and bounded queue size.
 */
@Injectable({ providedIn: 'root' })
export class DisplayAudioQueueService {
  private static readonly MAX_QUEUE_SIZE = 25;
  private readonly queue: QueuedAudioAnnouncement[] = [];
  private activeAudio: HTMLAudioElement | null = null;
  readonly isPlaying = signal(false);
  readonly currentAnnouncement = signal<QueuedAudioAnnouncement | null>(null);
  readonly volume = signal(1.0);

  enqueue(item: QueuedAudioAnnouncement): void {
    if (this.queue.length >= DisplayAudioQueueService.MAX_QUEUE_SIZE) {
      this.queue.shift();
    }
    this.queue.push(item);
    if (!this.isPlaying()) {
      void this.drainNext();
    }
  }

  clear(): void {
    this.queue.length = 0;
    if (this.activeAudio) {
      try {
        this.activeAudio.pause();
        this.activeAudio.currentTime = 0;
      } catch {
        // Ignore pause error
      }
      this.activeAudio = null;
    }
    this.isPlaying.set(false);
    this.currentAnnouncement.set(null);
  }

  pendingCount(): number {
    return this.queue.length;
  }

  setQuietHoursVolume(quietMode: boolean): void {
    this.volume.set(quietMode ? 0.35 : 1.0);
  }

  private async playChime(): Promise<void> {
    if (typeof AudioContext === 'undefined') {
      return;
    }
    const ctx = new AudioContext();
    try {
      const osc = ctx.createOscillator();
      const gain = ctx.createGain();
      osc.type = 'sine';
      osc.frequency.value = 660;
      gain.gain.value = 0.25 * this.volume();
      osc.connect(gain);
      gain.connect(ctx.destination);
      osc.start();
      await new Promise<void>((resolve) => setTimeout(resolve, 180));
      osc.stop();
    } catch {
      // Ignore autoplay restriction
    } finally {
      await ctx.close().catch(() => undefined);
    }
  }

  private async drainNext(): Promise<void> {
    const next = this.queue.shift();
    if (!next) {
      this.isPlaying.set(false);
      this.currentAnnouncement.set(null);
      return;
    }
    this.isPlaying.set(true);
    this.currentAnnouncement.set(next);

    if (next.chimeFirst) {
      await this.playChime();
    }

    if (typeof Audio !== 'undefined' && next.audioUrl) {
      await new Promise<void>((resolve) => {
        const audio = new Audio(next.audioUrl);
        this.activeAudio = audio;
        audio.volume = this.volume();
        audio.onended = () => {
          this.activeAudio = null;
          resolve();
        };
        audio.onerror = () => {
          this.activeAudio = null;
          resolve();
        };
        audio.play().catch(() => {
          this.activeAudio = null;
          resolve();
        });
      });
    }
    await this.drainNext();
  }
}
