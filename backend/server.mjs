import { readFileSync } from 'node:fs';
import { createServer } from 'node:https';
import { pathToFileURL } from 'node:url';
import { configFromEnv, createEntitlements } from './redeem.mjs';

const BODY_LIMIT = 8192;

function send(res, http, body) {
  const payload = JSON.stringify(body);
  res.writeHead(http, {
    'Content-Type': 'application/json; charset=utf-8',
    'Cache-Control': 'no-store',
    'X-Content-Type-Options': 'nosniff',
    'Content-Length': Buffer.byteLength(payload),
    ...(http === 429 ? { 'Retry-After': '60' } : {}),
  });
  res.end(payload);
}

export function createApiServer({
  tls, service, keepAliveTimeout = 30_000, onFailure = () => console.error('Request failed internally'),
}) {
  return createServer({
    ...tls, minVersion: 'TLSv1.2', maxHeaderSize: 8192, headersTimeout: 5000,
    requestTimeout: 10_000, keepAliveTimeout, connectionsCheckingInterval: 1000,
  }, async (req, res) => {
    res.on('error', () => {});
    try {
      if (req.method !== 'POST' && req.method !== 'GET') return send(res, 405, { status: 'METHOD_NOT_ALLOWED' });
      if (!/^\/v1\/[a-z0-9/_-]{1,80}$/.test(req.url ?? '')) return send(res, 404, { status: 'NOT_FOUND' });
      if (req.method === 'POST' && !/^application\/json(?:\s*;\s*charset=utf-8)?$/i.test(req.headers['content-type'] ?? '')) {
        return send(res, 415, { status: 'JSON_REQUIRED' });
      }
      if (Number(req.headers['content-length']) > BODY_LIMIT ||
          (req.method === 'GET' && (req.headers['transfer-encoding'] || Number(req.headers['content-length']) > 0))) {
        res.setHeader('Connection', 'close');
        return send(res, 413, { status: 'BODY_TOO_LARGE' });
      }
      const chunks = [];
      let received = 0;
      for await (const chunk of req.iterator({ destroyOnReturn: false })) {
        received += chunk.length;
        if (received > BODY_LIMIT) {
          res.setHeader('Connection', 'close');
          return send(res, 413, { status: 'BODY_TOO_LARGE' });
        }
        chunks.push(chunk);
      }
      const raw = Buffer.concat(chunks);
      let body = {};
      if (req.method === 'POST') {
        try {
          body = JSON.parse(new TextDecoder('utf-8', { fatal: true }).decode(raw));
        } catch {
          return send(res, 422, { status: 'INVALID_JSON' });
        }
        if (!body || Array.isArray(body) || typeof body !== 'object') return send(res, 422, { status: 'INVALID_JSON' });
      }
      const reply = service.handle({
        method: req.method, path: req.url, raw, body, headers: req.headers, peer: req.socket.remoteAddress,
        installation: req.headers['x-installation-id'] ?? '', nonce: req.headers['x-request-nonce'] ?? '',
        requestKey: req.headers['idempotency-key'] ?? '',
      });
      return send(res, reply.http, reply.body);
    } catch {
      if (req.aborted) return;
      onFailure();
      if (!res.headersSent) send(res, 503, { status: 'SERVICE_UNAVAILABLE' });
    }
  });
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  process.umask(0o077);
  const env = process.env;
  const port = Number(env.PORT ?? 9443);
  if (!Number.isInteger(port) || port < 1 || port > 65535 || !env.LIGH7NING_DB_PATH ||
      !env.LIGH7NING_TLS_KEY_FILE || !env.LIGH7NING_TLS_CERT_FILE) {
    throw new Error('Configure the port, persistent database path and TLS credentials');
  }
  const tls = { key: readFileSync(env.LIGH7NING_TLS_KEY_FILE), cert: readFileSync(env.LIGH7NING_TLS_CERT_FILE) };
  const service = createEntitlements({ database: env.LIGH7NING_DB_PATH, config: configFromEnv(env) });
  const server = createApiServer({ tls, service });
  server.listen(port, env.HOST ?? '127.0.0.1', () => console.log('LIGH7NING v1 HTTPS service ready'));
  for (const signal of ['SIGINT', 'SIGTERM']) process.once(signal, () => server.close(() => service.close()));
}
