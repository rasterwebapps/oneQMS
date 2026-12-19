/**
 * Direct ESC/POS GS v 0 binary encoder & DLE EOT hardware status parser (GAP-06).
 * Bypasses OS print spoolers for sub-second thermal ticket output.
 */

export const ESC_INIT = Uint8Array.from([0x1b, 0x40]);
export const FEED_4_LINES = Uint8Array.from([0x1b, 0x64, 0x04]);
export const GS_CUT_PARTIAL = Uint8Array.from([0x1d, 0x56, 0x42, 0x00]);

/**
 * Encodes a 1-bit monochrome raster bitmap into an ESC/POS GS v 0 print job.
 * Format: ESC @ | GS v 0 m xL xH yL yH [raster] | ESC d 4 | [GS V 66 0]
 */
export function buildGsV0RasterFrame({
  bytesPerRow,
  heightPx,
  rasterBytes,
  cutPaper = true,
}) {
  if (!Number.isInteger(bytesPerRow) || bytesPerRow <= 0 || bytesPerRow > 128) {
    throw new Error(`Invalid bytesPerRow: ${bytesPerRow}`);
  }
  if (!Number.isInteger(heightPx) || heightPx <= 0 || heightPx > 4096) {
    throw new Error(`Invalid heightPx: ${heightPx}`);
  }
  const expectedLen = bytesPerRow * heightPx;
  if (!(rasterBytes instanceof Uint8Array) || rasterBytes.length !== expectedLen) {
    throw new Error(
      `Raster byte length mismatch: expected ${expectedLen}, got ${rasterBytes?.length}`
    );
  }

  const header = Uint8Array.from([
    0x1d, // GS
    0x76, // v
    0x30, // 0
    0x00, // normal mode (m=0)
    bytesPerRow & 0xff,
    (bytesPerRow >> 8) & 0xff,
    heightPx & 0xff,
    (heightPx >> 8) & 0xff,
  ]);

  const cutBytes = cutPaper ? GS_CUT_PARTIAL : new Uint8Array(0);
  const totalLen =
    ESC_INIT.length + header.length + rasterBytes.length + FEED_4_LINES.length + cutBytes.length;

  const frame = new Uint8Array(totalLen);
  let offset = 0;
  frame.set(ESC_INIT, offset);
  offset += ESC_INIT.length;
  frame.set(header, offset);
  offset += header.length;
  frame.set(rasterBytes, offset);
  offset += rasterBytes.length;
  frame.set(FEED_4_LINES, offset);
  offset += FEED_4_LINES.length;
  frame.set(cutBytes, offset);
  return frame;
}

/**
 * Parses ESC/POS DLE EOT 4 (paper roll sensor) & DLE EOT 2 (cover/offline) status bits
 * for 30-second Device Fleet telemetry reporting (AC-20).
 */
export function parsePrinterStatusRegister(paperStatusByte, offlineStatusByte = 0x12) {
  const coverOpen = (offlineStatusByte & 0x04) !== 0;
  const paperOut = (paperStatusByte & 0x60) === 0x60;
  const paperLow = !paperOut && (paperStatusByte & 0x0c) === 0x0c;

  let health = 'OK';
  if (coverOpen) health = 'COVER_OPEN';
  else if (paperOut) health = 'PAPER_OUT';
  else if (paperLow) health = 'PAPER_LOW';

  return {
    health,
    coverOpen,
    paperOut,
    paperLow,
  };
}
