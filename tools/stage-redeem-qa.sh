#!/usr/bin/env bash
set -euo pipefail
umask 077
staging="$(mktemp -d)"
cleanup() {
  if [[ -n "${server_pid:-}" ]]; then kill "$server_pid" 2>/dev/null || true; fi
  rm -rf "$staging"
}
trap cleanup EXIT
openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj '/CN=LIGH7NING ephemeral test CA' \
  -addext 'basicConstraints=critical,CA:TRUE,pathlen:0' -addext 'keyUsage=critical,keyCertSign,cRLSign' \
  -addext 'subjectKeyIdentifier=hash' -keyout "$staging/ca.key" -out "$staging/ca.pem" >/dev/null 2>&1
openssl req -new -newkey rsa:2048 -nodes -subj '/CN=10.0.2.2' \
  -keyout "$staging/server.key" -out "$staging/server.csr" >/dev/null 2>&1
cat > "$staging/server.ext" <<'CERT'
subjectAltName=IP:10.0.2.2,IP:127.0.0.1
basicConstraints=critical,CA:FALSE
keyUsage=critical,digitalSignature,keyEncipherment
extendedKeyUsage=serverAuth
subjectKeyIdentifier=hash
authorityKeyIdentifier=keyid,issuer
CERT
openssl x509 -req -days 1 -in "$staging/server.csr" -CA "$staging/ca.pem" -CAkey "$staging/ca.key" \
  -CAcreateserial -extfile "$staging/server.ext" -out "$staging/server.pem" >/dev/null 2>&1
openssl verify -x509_strict -purpose sslserver -verify_ip 10.0.2.2 -CAfile "$staging/ca.pem" "$staging/server.pem" >/dev/null
export LIGH7NING_STAGE_CA="$staging/ca.pem"
export LIGH7NING_TLS_CERT_FILE="$staging/server.pem"
export LIGH7NING_TLS_KEY_FILE="$staging/server.key"
export LIGH7NING_DB_PATH="$staging/entitlements.db"
export LIGH7NING_ACTIVE_PEPPER=stage
if [[ "${STORM_V7_TRIAL_ONLY:-0}" == 1 ]]; then export LIGH7NING_TRIAL_SECONDS=60; fi
LIGH7NING_CODE_PEPPERS="$(node -p 'JSON.stringify({stage:require("crypto").randomBytes(32).toString("base64")})')"
LIGH7NING_ISSUE_REPLAY_KEY="$(openssl rand -base64 32)"
LIGH7NING_ADMIN_ISSUER_TOKEN="$(node -p 'require("crypto").randomBytes(32).toString("base64url")')"
LIGH7NING_ADMIN_REVOKER_TOKEN="$(node -p 'require("crypto").randomBytes(32).toString("base64url")')"
export LIGH7NING_CODE_PEPPERS LIGH7NING_ISSUE_REPLAY_KEY LIGH7NING_ADMIN_ISSUER_TOKEN LIGH7NING_ADMIN_REVOKER_TOKEN
node --input-type=module <<'NODE' &
import { readFileSync } from 'node:fs';
import { configFromEnv, createEntitlements } from './backend/redeem.mjs';
import { createApiServer } from './backend/server.mjs';

const env = process.env;
const backend = createEntitlements({ database: env.LIGH7NING_DB_PATH, config: configFromEnv(env) });
const tls = { key: readFileSync(env.LIGH7NING_TLS_KEY_FILE), cert: readFileSync(env.LIGH7NING_TLS_CERT_FILE) };
const service = {
  handle(request) {
    const result = backend.handle(request);
    // The disposable runner logs only the fixed API route and coarse result.
    console.log(request.method, request.path, result.http, result.body.status);
    return result;
  },
};
// The short idle timeout lets staging exercise the client’s stale-socket recovery.
createApiServer({ tls, service, keepAliveTimeout: 3000 }).listen(9443, '127.0.0.1', () => console.log('LIGH7NING v1 HTTPS service ready'));
NODE
server_pid=$!
bundle="$(openssl x509 -in "$LIGH7NING_STAGE_CA" -subject_hash_old -noout).0"
cp "$LIGH7NING_STAGE_CA" "$staging/$bundle"
export LIGH7NING_STAGE_CA_FILE="$staging/$bundle"
STORM_V7_REDEEM_TEST=1 bash tools/smoke-pattng.sh "$1"
