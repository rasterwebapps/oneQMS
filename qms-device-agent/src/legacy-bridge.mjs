/**
 * Optional Legacy Hardware Bridge Plugin (DEC-09):
 * Translates qms.v1.compact frames to RS-485 7-segment display packets
 * and maps 4x4 physical operator call-pad key codes to REST actions.
 */

const KEYPAD_ACTION_MAP = {
  'K1': 'CALL_NEXT',
  'K2': 'RECALL',
  'K3': 'START_SERVING',
  'K4': 'COMPLETE',
  'K5': 'HOLD',
  'K6': 'SKIP',
  'K7': 'NO_SHOW',
};

/**
 * Encodes a 7-segment RS-485 display frame:
 * [STX=0x02] [counterId:2 ASCII] [token4:4 ASCII] [XOR checksum] [ETX=0x03]
 */
export function encodeSevenSegmentFrame(counterCode, tokenNumber) {
  const counterDigits = String(counterCode).replace(/\D/g, '').padStart(2, '0').slice(-2);
  const tokenClean = String(tokenNumber).replace(/[^A-Z0-9]/gi, '').toUpperCase().padStart(4, ' ').slice(-4);
  const payload = Buffer.from(`${counterDigits}${tokenClean}`, 'ascii');

  let checksum = 0;
  for (const byte of payload) {
    checksum ^= byte;
  }

  return Uint8Array.from([0x02, ...payload, checksum, 0x03]);
}

export function mapKeypadCodeToAction(keyCode) {
  return KEYPAD_ACTION_MAP[String(keyCode).toUpperCase()] ?? null;
}
