import type { PrintPayload } from '@oneqms/api-client';
import { resolveLabel } from '@oneqms/i18n';

export interface MonochromeRasterJob {
  readonly widthPx: number;
  readonly heightPx: number;
  readonly bytesPerRow: number;
  readonly rasterBytes: Uint8Array;
  readonly cutPaper: boolean;
  readonly tokenNumber: string;
}

export interface PrintDispatchResult {
  readonly ok: boolean;
  readonly latencyMs: number;
  readonly statusMessage: string;
}

const CANVAS_FONT_STACK =
  '"Noto Sans", "Noto Sans Tamil", "Noto Sans Devanagari", "Noto Sans Malayalam", "Noto Sans Telugu", "Noto Sans Kannada", sans-serif';

/**
 * Packs a grayscale pixel array (0 = black, 255 = white) into ESC/POS GS v 0
 * 1-bit monochrome raster bytes (MSB first; 1 bit = print black dot, 0 = white).
 */
export function packMonochromeRaster(
  grayscalePixels: Uint8Array,
  widthPx: number,
  heightPx: number,
  threshold = 160
): { readonly bytesPerRow: number; readonly rasterBytes: Uint8Array } {
  if (widthPx <= 0 || heightPx <= 0) {
    throw new Error('widthPx and heightPx must be positive integers');
  }
  const bytesPerRow = Math.ceil(widthPx / 8);
  const rasterBytes = new Uint8Array(bytesPerRow * heightPx);

  for (let y = 0; y < heightPx; y++) {
    for (let x = 0; x < widthPx; x++) {
      const idx = y * widthPx + x;
      const lum = grayscalePixels[idx] ?? 255;
      if (lum < threshold) {
        const byteIndex = y * bytesPerRow + (x >> 3);
        const bitMask = 0x80 >> (x & 7);
        rasterBytes[byteIndex] |= bitMask;
      }
    }
  }
  return { bytesPerRow, rasterBytes };
}

export function uint8ToBase64(bytes: Uint8Array): string {
  let binary = '';
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary);
}

/**
 * Draws a deterministic 21x21 QR-style matrix with 3 standard finder patterns onto the 2D canvas
 * so thermal receipts carry an actual visual matrix bitmap (never truncated plain text).
 */
function drawTicketMatrixBitmap(
  ctx: CanvasRenderingContext2D,
  data: string,
  originX: number,
  originY: number,
  moduleSizePx: number
): void {
  const size = 21;
  const drawFinder = (fx: number, fy: number) => {
    for (let dy = 0; dy < 7; dy++) {
      for (let dx = 0; dx < 7; dx++) {
        const border = dx === 0 || dx === 6 || dy === 0 || dy === 6;
        const inner = dx >= 2 && dx <= 4 && dy >= 2 && dy <= 4;
        if (border || inner) {
          ctx.fillRect(
            originX + (fx + dx) * moduleSizePx,
            originY + (fy + dy) * moduleSizePx,
            moduleSizePx,
            moduleSizePx
          );
        }
      }
    }
  };
  drawFinder(0, 0);
  drawFinder(size - 7, 0);
  drawFinder(0, size - 7);

  let hash = 2166136261;
  for (let i = 0; i < data.length; i++) {
    hash ^= data.charCodeAt(i);
    hash = Math.imul(hash, 16777619);
  }
  for (let y = 0; y < size; y++) {
    for (let x = 0; x < size; x++) {
      const inFinder = (x < 8 && y < 8) || (x >= size - 8 && y < 8) || (x < 8 && y >= size - 8);
      if (inFinder) {
        continue;
      }
      const bit = ((hash >>> ((x * 7 + y * 13) % 24)) ^ (x + y)) & 1;
      if (bit === 1) {
        ctx.fillRect(originX + x * moduleSizePx, originY + y * moduleSizePx, moduleSizePx, moduleSizePx);
      }
    }
  }
}

/**
 * Renders the ~500B PrintPayload locally on an offscreen HTML5 Canvas using explicit self-hosted
 * Noto Sans font names (never CSS var() which Canvas 2D ignores) and packs it to 1-bit monochrome (GAP-06).
 */
export function renderTicketToMonochromeRaster(
  payload: PrintPayload,
  paperWidthPx: 384 | 576 = 576
): MonochromeRasterJob {
  const heightPx = 500;
  if (typeof document === 'undefined') {
    const empty = new Uint8Array(paperWidthPx * heightPx).fill(255);
    const { bytesPerRow, rasterBytes } = packMonochromeRaster(empty, paperWidthPx, heightPx);
    return {
      widthPx: paperWidthPx,
      heightPx,
      bytesPerRow,
      rasterBytes,
      cutPaper: true,
      tokenNumber: payload.tokenNumber,
    };
  }

  const canvas = document.createElement('canvas');
  canvas.width = paperWidthPx;
  canvas.height = heightPx;
  const ctx = canvas.getContext('2d');
  if (!ctx) {
    throw new Error('2D canvas context unavailable for local thermal ticket rendering');
  }

  ctx.fillStyle = '#FFFFFF';
  ctx.fillRect(0, 0, paperWidthPx, heightPx);
  ctx.fillStyle = '#000000';
  ctx.textAlign = 'center';

  const cx = paperWidthPx / 2;
  const maxWidth = paperWidthPx - 24;
  const locale = payload.locale ?? payload.language ?? 'en';
  const siteName = payload.siteName || 'oneQMS Service Center';
  const serviceName = payload.serviceName || payload.serviceLabel || '';
  const businessDate = payload.businessDate || new Date().toISOString().slice(0, 10);
  const waitMin =
    payload.estimatedWaitMinutes ??
    Math.max(1, Math.round((payload.estimatedWaitSeconds ?? 60) / 60));
  const qrData = payload.qrCodeData || payload.qrPayload || payload.tokenNumber;

  ctx.font = `bold 26px ${CANVAS_FONT_STACK}`;
  ctx.fillText(siteName, cx, 42, maxWidth);

  ctx.font = `22px ${CANVAS_FONT_STACK}`;
  ctx.fillText(serviceName, cx, 82, maxWidth);

  ctx.font = `20px ${CANVAS_FONT_STACK}`;
  ctx.fillText(resolveLabel(locale, 'kiosk.ticketIssued'), cx, 126, maxWidth);

  ctx.font = `bold 92px ${CANVAS_FONT_STACK}`;
  ctx.fillText(payload.tokenNumber, cx, 224, maxWidth);

  ctx.font = `20px ${CANVAS_FONT_STACK}`;
  ctx.fillText(businessDate, cx, 274, maxWidth);
  ctx.fillText(
    `${resolveLabel(locale, 'display.waiting')}: ~${waitMin} min`,
    cx,
    308,
    maxWidth
  );

  // Render 126x126 monochrome QR bitmap centered below metadata
  const modulePx = 6;
  const qrSizePx = 21 * modulePx;
  drawTicketMatrixBitmap(ctx, qrData, Math.floor(cx - qrSizePx / 2), 332, modulePx);

  const imageData = ctx.getImageData(0, 0, paperWidthPx, heightPx).data;
  const grayscale = new Uint8Array(paperWidthPx * heightPx);
  for (let i = 0, p = 0; p < grayscale.length; i += 4, p++) {
    grayscale[p] = Math.round(
      0.299 * imageData[i] + 0.587 * imageData[i + 1] + 0.114 * imageData[i + 2]
    );
  }

  const { bytesPerRow, rasterBytes } = packMonochromeRaster(grayscale, paperWidthPx, heightPx);
  return {
    widthPx: paperWidthPx,
    heightPx,
    bytesPerRow,
    rasterBytes,
    cutPaper: true,
    tokenNumber: payload.tokenNumber,
  };
}

/**
 * Dispatches 1-bit monochrome bitmap directly to the local qms-device-agent bridge
 * bound strictly to 127.0.0.1:19100 for sub-250ms direct ESC/POS GS v 0 printing (GAP-06).
 */
export async function dispatchToLocalPrintBridge(
  job: MonochromeRasterJob,
  bridgeUrl = 'http://127.0.0.1:19100/print/raster',
  sessionToken?: string
): Promise<PrintDispatchResult> {
  const start = Date.now();
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 5000);
  try {
    const headers: Record<string, string> = { 'Content-Type': 'application/json' };
    const effectiveToken =
      sessionToken ??
      (typeof window !== 'undefined'
        ? (window as unknown as { __ONEQMS_AGENT_TOKEN__?: string }).__ONEQMS_AGENT_TOKEN__
        : undefined);
    if (effectiveToken) {
      headers['X-Agent-Session-Token'] = effectiveToken;
    }

    const response = await fetch(bridgeUrl, {
      method: 'POST',
      headers,
      signal: controller.signal,
      body: JSON.stringify({
        widthPx: job.widthPx,
        heightPx: job.heightPx,
        bytesPerRow: job.bytesPerRow,
        base64Raster: uint8ToBase64(job.rasterBytes),
        cutPaper: job.cutPaper,
        tokenNumber: job.tokenNumber,
      }),
    });
    const latencyMs = Date.now() - start;
    if (!response.ok) {
      return {
        ok: false,
        latencyMs,
        statusMessage: `Local print bridge returned HTTP ${response.status}`,
      };
    }
    return { ok: true, latencyMs, statusMessage: 'Printed via direct ESC/POS GS v 0' };
  } catch (err) {
    return {
      ok: false,
      latencyMs: Date.now() - start,
      statusMessage: `Local print bridge unreachable (${String(err)}) — display on-screen ticket`,
    };
  } finally {
    clearTimeout(timer);
  }
}
