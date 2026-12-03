#!/usr/bin/env python3
"""Private operator-side client for the LIGH7NING HTTPS admin API.
Requires a deployed backend; never include in APK. Output contains sensitive code.
"""
import argparse
import getpass
import json
import os
import re
import sys
import urllib.error
import urllib.parse
import urllib.request
import uuid

PLANS = ("monthly_1_device", "monthly_2_devices", "monthly_3_devices", "monthly_4_devices", "monthly_5_devices", "free_trial")


def normalize(raw):
    if not raw.isascii():
        raise ValueError("Code must use ASCII characters only")
    value = raw.strip(" \t\r\n")
    group = r"[A-Za-z0-9]{4}"
    whitespace = r"[ \t\r\n]"
    if not re.fullmatch(fr"(?:[A-Za-z0-9]{{16}}|{group}(?:{whitespace}*-{whitespace}*{group}){{3}}|{group}(?:{whitespace}+{group}){{3}})", value):
        raise ValueError("Code must contain exactly 16 ASCII letters/digits")
    clean = re.sub(r"[ \t\r\n-]", "", value).upper()
    return "-".join(clean[i:i+4] for i in range(0, 16, 4))


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        raise urllib.error.HTTPError(req.full_url, code, "Unexpected redirect", headers, fp)


def request(base, token, operation, body, request_id):
    parsed = urllib.parse.urlsplit(base)
    if (parsed.scheme != "https" or not parsed.hostname or parsed.username is not None or
            parsed.password is not None or parsed.query or parsed.fragment or parsed.path not in ("", "/")):
        raise ValueError("Use the trusted HTTPS backend base URL (without credentials, query or fragment)")
    url = base.rstrip("/") + "/v1/admin/redeem/" + operation
    req = urllib.request.Request(url, data=json.dumps(body).encode(), method="POST", headers={
        "Authorization": "Bearer " + token,
        "Content-Type": "application/json",
        "Accept": "application/json",
        "Idempotency-Key": request_id,
    })
    # TLS verification is enabled by default; redirects disabled to avoid leaking admin credentials.
    with urllib.request.build_opener(NoRedirect()).open(req, timeout=20) as res:
        data = res.read(65537)
        if len(data) > 65536:
            raise ValueError("Response too large; verify request status securely")
        result = json.loads(data)
        if not isinstance(result, dict) or not isinstance(result.get("code_id"), str) or not result["code_id"]:
            raise ValueError("Unexpected response; verify request status before retrying")
        return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("operation", choices=("issue", "register", "revoke"))
    parser.add_argument("--base-url", required=True, help="Trusted HTTPS backend base URL")
    parser.add_argument("--plan", choices=PLANS)
    parser.add_argument("--redeem-until", help="Optional RFC3339 UTC deadline")
    parser.add_argument("--order-ref", help="Optional non-secret external order reference")
    parser.add_argument("--code-id", help="Opaque record ID for revoke only")
    parser.add_argument("--reason", help="Non-sensitive reason for revoke only")
    parser.add_argument("--request-id", default=None, help="Reuse the same key for a retry of the same request")
    args = parser.parse_args()
    if args.operation in ("issue", "register") and not args.plan:
        parser.error("--plan is required for issue/register")
    if args.operation == "revoke" and (not args.code_id or not args.reason):
        parser.error("--code-id and --reason are required for revoke")
    scope = "REVOKER" if args.operation == "revoke" else "ISSUER"
    token = os.environ.get(f"LIGH7NING_ADMIN_{scope}_TOKEN") or os.environ.get("LIGH7NING_ADMIN_TOKEN") or getpass.getpass("Admin token: ")
    if not re.fullmatch(r"[A-Za-z0-9_-]{43,128}", token):
        parser.error("Missing or malformed admin token")
    rid = args.request_id or str(uuid.uuid4())
    body = {"plan_id": args.plan} if args.operation != "revoke" else {"code_id": args.code_id, "reason": args.reason}
    if args.operation != "revoke":
        if args.redeem_until: body["redeem_until"] = args.redeem_until
        if args.order_ref: body["order_ref"] = args.order_ref
    try:
        if args.operation == "register":
            body["code"] = normalize(getpass.getpass("Externally generated redeem code: "))
        print("Request ID (retain for safe retry): " + rid, file=sys.stderr)
        res = request(args.base_url, token, args.operation, body, rid)
        print("Record ID: " + res["code_id"])
        if args.operation == "issue":
            if isinstance(res.get("code"), str):
                print("Redeem code (private delivery only): " + normalize(res["code"]))
            else:
                print("No code returned. Check backend idempotency/recovery policy; do not issue a replacement blindly.", file=sys.stderr)
        print("Verify the response and deliver securely. Never copy credentials into chat/Git/CI logs.", file=sys.stderr)
        return 0
    except urllib.error.HTTPError as e:
        # Do not echo potentially sensitive server bodies.
        print(f"API returned HTTP {e.code}; inspect protected server diagnostics using request ID.", file=sys.stderr)
    except (urllib.error.URLError, TimeoutError, OSError, ValueError):
        print("Request failed or response was unexpected. Verify backend status and reuse the same request ID if retrying the same payload.", file=sys.stderr)
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
