import crypto from 'node:crypto';
import http from 'node:http';
import net from 'node:net';
import path from 'node:path';
import { pathToFileURL } from 'node:url';
import { buildGsV0RasterFrame, parsePrinterStatusRegister } from './escpos-encoder.mjs';
import { encodeSevenSegmentFrame } from './legacy-bridge.mjs';
import { PrinterTelemetryPoller } from './telemetry-poller.mjs';

const DEFAULT_ALLOWED_ORIGIN_PATTERNS = [
  /^https?:\/\/localhost(:\d+)?$/i,
  /^https?:\/\/127\.0\.0\.1(:\d+)?$/i,
];

function parseExtraAllowedOrigins(csv = process.env.QMS_ALLOWED_ORIGINS || '') {
  return csv
    .split(',')
    .map((s) => s.trim().toLowerCase())
    .filter(Boolean);
}

export class TcpRawPrinterTransport {
  constructor(host, port = 9100, timeoutMs = 2000) {
    this.host = host;
    this.port = port;
    this.timeoutMs = timeoutMs;
  }

  send(bytes) {
    return new Promise((resolve, reject) => {
      let settled = false;
      const done = (fn, val) => {
        if (!settled) {
          settled = true;
          fn(val);
        }
      };

      const socket = net.createConnection({ host: this.host, port: this.port });
      socket.setTimeout(this.timeoutMs);
      socket.on('connect', () => {
        socket.end(bytes);
      });
      socket.on('finish', () => {
        done(resolve, { bytesWritten: bytes.length, target: `${this.host}:${this.port}` });
      });
      socket.on('timeout', () => {
        socket.destroy();
        done(reject, new Error(`Printer TCP timeout (${this.host}:${this.port})`));
      });
      socket.on('error', (err) => {
        socket.destroy();
        done(reject, err);
      });
    });
  }
}

export class FailoverPrinterDispatcher {
  constructor(primaryTransport, backupTransport = null, maxRetries = 2) {
    this.primaryTransport = primaryTransport;
    this.backupTransport = backupTransport;
    this.maxRetries = Math.max(1, maxRetries);
  }

  async print(escPosFrame) {
    let lastPrimaryErr;
    for (let attempt = 1; attempt <= this.maxRetries; attempt++) {
      try {
        const res = await this.primaryTransport.send(escPosFrame);
        return { usedBackup: false, attempts: attempt, ...res };
      } catch (err) {
        lastPrimaryErr = err;
      }
    }
    if (!this.backupTransport) {
      throw lastPrimaryErr;
    }
    const res = await this.backupTransport.send(escPosFrame);
    return { usedBackup: true, primaryError: lastPrimaryErr.message, ...res };
  }
}

function isOriginAllowed(origin, extraAllowedOrigins) {
  if (!origin) return true; // Non-browser local caller
  if (DEFAULT_ALLOWED_ORIGIN_PATTERNS.some((re) => re.test(origin))) {
    return true;
  }
  return extraAllowedOrigins.includes(origin.toLowerCase());
}

function constantTimeEquals(a, b) {
  if (typeof a !== 'string' || typeof b !== 'string') return false;
  const bufA = Buffer.from(a, 'utf8');
  const bufB = Buffer.from(b, 'utf8');
  if (bufA.length !== bufB.length) return false;
  return crypto.timingSafeEqual(bufA, bufB);
}

function readJsonBody(req, maxBytes = 256 * 1024) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let total = 0;
    let failed = false;

    req.on('aborted', () => {
      if (!failed) {
        failed = true;
        reject(Object.assign(new Error('REQUEST_ABORTED'), { statusCode: 400 }));
      }
    });
    req.on('data', (chunk) => {
      if (failed) return;
      total += chunk.length;
      if (total > maxBytes) {
        failed = true;
        reject(Object.assign(new Error('PAYLOAD_TOO_LARGE'), { statusCode: 413 }));
        req.pause();
        return;
      }
      chunks.push(chunk);
    });
    req.on('end', () => {
      if (failed) return;
      try {
        resolve(JSON.parse(Buffer.concat(chunks).toString('utf8')));
      } catch {
        reject(Object.assign(new Error('INVALID_JSON'), { statusCode: 400 }));
      }
    });
    req.on('error', (err) => {
      if (!failed) {
        failed = true;
        reject(Object.assign(err, { statusCode: 400 }));
      }
    });
  });
}

function buildDefaultDispatcherFromEnv() {
  const host = process.env.QMS_PRINTER_HOST;
  if (host) {
    const port = Number(process.env.QMS_PRINTER_PORT || 9100);
    const primary = new TcpRawPrinterTransport(host, port);
    const backupHost = process.env.QMS_BACKUP_PRINTER_HOST;
    const backup = backupHost
      ? new TcpRawPrinterTransport(backupHost, Number(process.env.QMS_BACKUP_PRINTER_PORT || 9100))
      : null;
    return new FailoverPrinterDispatcher(primary, backup);
  }
  return new FailoverPrinterDispatcher({
    async send(frame) {
      return { bytesWritten: frame.length, target: 'dry-run-printer' };
    },
  });
}

export function createDeviceAgentServer({
  dispatcher,
  sessionToken = process.env.QMS_AGENT_SESSION_TOKEN || '',
  allowedOrigins = parseExtraAllowedOrigins(),
  statusProvider = () => parsePrinterStatusRegister(0x12, 0x12),
} = {}) {
  const effectiveDispatcher = dispatcher ?? buildDefaultDispatcherFromEnv();

  const server = http.createServer(async (req, res) => {
    const origin = req.headers.origin;
    if (!isOriginAllowed(origin, allowedOrigins)) {
      res.writeHead(403, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ error: 'ORIGIN_NOT_ALLOWED' }));
      return;
    }

    const corsHeaders = origin
      ? {
          'Access-Control-Allow-Origin': origin,
          'Access-Control-Allow-Methods': 'GET, POST, OPTIONS',
          'Access-Control-Allow-Headers': 'Content-Type, X-Agent-Session-Token',
        }
      : {};

    if (req.method === 'OPTIONS') {
      res.writeHead(204, corsHeaders);
      res.end();
      return;
    }

    const providedToken = req.headers['x-agent-session-token'];
    if (sessionToken && !constantTimeEquals(String(providedToken || ''), sessionToken)) {
      res.writeHead(401, { 'Content-Type': 'application/json', ...corsHeaders });
      res.end(JSON.stringify({ error: 'INVALID_AGENT_SESSION_TOKEN' }));
      return;
    }

    const pathname = new URL(req.url || '/', 'http://127.0.0.1').pathname;

    if (req.method === 'GET' && pathname === '/health') {
      const telemetry = statusProvider();
      res.writeHead(200, { 'Content-Type': 'application/json', ...corsHeaders });
      res.end(JSON.stringify({ status: 'UP', bindHost: '127.0.0.1', telemetry }));
      return;
    }

    if (req.method === 'POST' && pathname === '/print/raster') {
      try {
        const body = await readJsonBody(req);
        const rasterBytes = new Uint8Array(Buffer.from(body.base64Raster || '', 'base64'));
        const escPosFrame = buildGsV0RasterFrame({
          bytesPerRow: body.bytesPerRow,
          heightPx: body.heightPx,
          rasterBytes,
          cutPaper: body.cutPaper !== false,
        });
        const dispatchRes = await effectiveDispatcher.print(escPosFrame);
        res.writeHead(200, { 'Content-Type': 'application/json', ...corsHeaders });
        res.end(
          JSON.stringify({
            printed: true,
            tokenNumber: body.tokenNumber || null,
            escPosBytes: escPosFrame.length,
            ...dispatchRes,
          })
        );
      } catch (err) {
        if (!res.writableEnded) {
          res.writeHead(err.statusCode || 400, { 'Content-Type': 'application/json', ...corsHeaders });
          res.end(JSON.stringify({ printed: false, error: err.message }));
        }
      }
      return;
    }

    if (req.method === 'POST' && pathname === '/legacy/display') {
      try {
        const body = await readJsonBody(req);
        const frame = encodeSevenSegmentFrame(body.counterCode, body.tokenNumber);
        res.writeHead(200, { 'Content-Type': 'application/json', ...corsHeaders });
        res.end(
          JSON.stringify({
            encodedHex: Buffer.from(frame).toString('hex'),
            frameLength: frame.length,
          })
        );
      } catch (err) {
        if (!res.writableEnded) {
          res.writeHead(err.statusCode || 400, { 'Content-Type': 'application/json', ...corsHeaders });
          res.end(JSON.stringify({ error: err.message }));
        }
      }
      return;
    }

    res.writeHead(404, { 'Content-Type': 'application/json', ...corsHeaders });
    res.end(JSON.stringify({ error: 'NOT_FOUND' }));
  });

  server.requestTimeout = 10_000;
  server.headersTimeout = 5_000;
  return server;
}

// Start strictly bound to 127.0.0.1 when invoked directly (cross-platform Linux/macOS/Windows safe)
const isDirectEntry =
  process.argv[1] && import.meta.url === pathToFileURL(path.resolve(process.argv[1])).href;

if (isDirectEntry) {
  const port = Number(process.env.QMS_AGENT_PORT || 19100);
  if (!process.env.QMS_AGENT_SESSION_TOKEN) {
    console.warn('SECURITY WARNING: QMS_AGENT_SESSION_TOKEN is unset; set a shared session token in production.');
  }
  const server = createDeviceAgentServer();
  server.listen(port, '127.0.0.1', () => {
    console.log(`oneQMS Device Agent listening strictly on http://127.0.0.1:${port}`);
  });

  if (process.env.QMS_API_BASE_URL && process.env.QMS_DEVICE_PUBLIC_ID && process.env.QMS_DEVICE_JWT) {
    const poller = new PrinterTelemetryPoller({
      apiBaseUrl: process.env.QMS_API_BASE_URL,
      devicePublicId: process.env.QMS_DEVICE_PUBLIC_ID,
      deviceBearerToken: process.env.QMS_DEVICE_JWT,
      readStatusBytes: async () => ({ paperStatusByte: 0x12, offlineStatusByte: 0x12 }),
    });
    poller.start();
  }
}
