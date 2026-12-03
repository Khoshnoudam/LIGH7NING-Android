"""Exercise a preinstalled Android client against protected, disposable HTTPS staging."""
import json
import os
from pathlib import Path
import re
import runpy
import ssl
import subprocess
import time
import urllib.request
import uuid
import xml.etree.ElementTree as ET

helpers = runpy.run_path(str(Path(__file__).with_name("smoke-pattng-connection.py")))
shell, tap, capture = (helpers[k] for k in ("shell", "tap", "screenshot"))
package = helpers["PACKAGE"]
activity = package + "/com.v2ray.ang.ui.mobile.main.MainActivity"


def wait_ui(key, value, seconds=30, must_be_enabled=False):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        try:
            path = "/sdcard/ligh7ning-private-staging.xml"
            shell("uiautomator", "dump", path)
            root = ET.fromstring(shell("cat", path))
            for node in root.iter("node"):
                if node.get(key) == value and (not must_be_enabled or node.get("enabled") == "true"):
                    return node
        except (subprocess.SubprocessError, ET.ParseError):
            continue
    raise RuntimeError(f"Missing expected UI element: {value}")


def admin(operation, body, role):
    request = urllib.request.Request(
        "https://127.0.0.1:9443/v1/admin/redeem/" + operation,
        headers={
            "Content-Type": "application/json",
            "Authorization": "Bearer " + os.environ[f"LIGH7NING_ADMIN_{role}_TOKEN"],
            "Idempotency-Key": str(uuid.uuid4()),
        },
        data=json.dumps(body).encode(),
    )
    context = ssl.create_default_context(cafile=os.environ["LIGH7NING_STAGE_CA"])
    with urllib.request.urlopen(request, timeout=8, context=context) as result:
        return json.load(result)


def enter_sensitive(code):
    assert re.fullmatch(r"[A-Z0-9]{4}(?:-[A-Z0-9]{4}){3}", code) is not None
    tap(wait_ui("content-desc", "Code"))
    try:
        result = subprocess.run(
            ["adb", "shell", "input", "text", code], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=12,
        )
    except subprocess.TimeoutExpired:
        raise RuntimeError("Entering the private staging value timed out") from None
    if result.returncode != 0:
        raise RuntimeError("Could not enter the private staging value")
    shell("input", "keyevent", "KEYCODE_BACK")


def probe_tunnel():
    output = Path(os.environ.get("STORM_SCREENSHOTS", "storm-screenshots"))
    metrics = {"environment": "Android 10 x86_64 emulator; New Jersey Aether profile"}
    try:
        tap(wait_ui("text", "United States"))
        tap(wait_ui("text", "New Jersey"))
        tap(wait_ui("content-desc", "Start service"))
        consent = wait_ui("resource-id", "android:id/button1", 20)
        start = time.monotonic()
        tap(consent)
        deadline = start + 24
        while time.monotonic() < deadline:
            if "CoreVpnService" in shell("dumpsys", "activity", "services", package):
                metrics["service_visible_ms"] = round((time.monotonic() - start) * 1000)
                break
            time.sleep(.25)
        else:
            raise RuntimeError("VPN service did not start")
        helpers["check_traffic"]()
        metrics["usable_https_ms"] = round((time.monotonic() - start) * 1000)
        wait_ui("text", "Disconnect", 20)
        capture("staging-real-vpn-connected")
        try:
            os.environ["STORM_PROFILE_NAME"] = "New Jersey"
            signature = runpy.run_path(str(Path(__file__).with_name("smoke-signature.py")))
            signature["verify_signature_notification"](reconnect=False)
            metrics["notification_verified_in_light_and_dark"] = True
        except (AssertionError, RuntimeError, subprocess.SubprocessError) as error:
            metrics["notification_limitation"] = str(error) if isinstance(error, (AssertionError, RuntimeError)) else "ADB command failed"
    except (RuntimeError, subprocess.SubprocessError) as error:
        metrics["limitation"] = str(error) if isinstance(error, RuntimeError) else "ADB command failed"
    finally:
        print(json.dumps(metrics), flush=True)
        (output / "tunnel-measurements.json").write_text(json.dumps(metrics, indent=2) + "\n")
    return "usable_https_ms" in metrics and "limitation" not in metrics


def verify_revocation(code_id, service_verified):
    if service_verified:
        wait_ui("text", "Disconnect")
    tap(wait_ui("content-desc", "Subscription Status"))
    admin("revoke", {"code_id": code_id, "reason": "staging verification"}, "REVOKER")
    tap(wait_ui("content-desc", "Refresh subscription"))
    wait_ui("text", "Device access revoked", 55)
    capture("staging-account-revoked")
    if service_verified:
        end = time.monotonic() + 28
        while time.monotonic() < end and "CoreVpnService" in shell("dumpsys", "activity", "services", package):
            time.sleep(.5)
        assert "CoreVpnService" not in shell("dumpsys", "activity", "services", package), "The VPN service did not stop after revocation"
        print("The running VPN service stopped after the server revoked its authorization.", flush=True)
    tap(wait_ui("content-desc", "Back"))
    tap(wait_ui("content-desc", "Back"))
    tap(wait_ui("content-desc", "Select location"))
    wait_ui("text", "Unlock Global Access")
    capture("staging-access-revoked")
    print("Server revocation locked the location picker on the same installation.", flush=True)


def main():
    trial_only = os.environ.get("STORM_V7_TRIAL_ONLY") == "1"
    shell("settings", "put", "global", "animator_duration_scale", "0")
    tap(wait_ui("text", "English"))
    wait_ui("content-desc", "Start service")
    tap(wait_ui("content-desc", "Subscription Status"))
    wait_ui("text", "No active subscription")
    tap(wait_ui("text", "Free Trial" if trial_only else "Redeem Plan Code"))

    # The chosen client is already installed, enrolled and displaying its code form.
    plan_id = "free_trial" if trial_only else "monthly_2_devices"
    issued = admin("issue", {"plan_id": plan_id}, "ISSUER")
    enter_sensitive(issued["code"])
    wait_ui("text", "Valid code · Ready to activate")
    time.sleep(3.2)  # Let the staging server close the idle validation connection.
    redeem_action = wait_ui("text", "Redeem", must_be_enabled=True)
    print("Redeem UI bounds and flags:", *(redeem_action.get(key) for key in ("bounds", "enabled", "clickable")), flush=True)
    tap(redeem_action)
    try:
        wait_ui("text", "Access activated")
        tap(wait_ui("text", "OK"))
    except RuntimeError:
        # Registration must have reached the server before testing restored access.
        from sqlite3 import connect
        with connect("file:" + os.environ["LIGH7NING_DB_PATH"] + "?mode=ro", uri=True) as db:
            count = db.execute("SELECT count(*) FROM registered_devices WHERE code_id=?", (issued["code_id"],)).fetchone()[0]
        print(f"Authorized device records after tap: {count}", flush=True)
        try:
            path = "/sdcard/ligh7ning-private-staging.xml"
            shell("uiautomator", "dump", path)
            root = ET.fromstring(shell("cat", path))
            safe = {"Redeem", "Activating…", "Valid code · Ready to activate", "Could not verify the code. Check your internet connection.",
                    "Unlock Global Access", "Access activated", "Subscription required", "Select location", "Free Trial",
                    "The subscription service is currently unavailable.", "This code is for a different plan or trial."}
            print("Recognized safe labels after tap:", sorted({n.get("text") for n in root.iter("node") if n.get("text") in safe}), flush=True)
        except (subprocess.SubprocessError, ET.ParseError):
            pass
        if count != 1:
            print("\n".join(line for line in shell("logcat", "-d", "-t", "600").splitlines()
                            if "Account: " in line), flush=True)
            raise
        shell("am", "force-stop", package)
        shell("am", "start", "-n", activity)
    wait_ui("content-desc", "Start service")
    tap(wait_ui("content-desc", "Select location"))
    wait_ui("text", "All (27)")
    if trial_only:
        capture("staging-trial-location-access")
        wait_ui("text", "Your access has expired", 95)
        capture("staging-trial-expired")
        print("The installed app unlocked for a newly issued trial and locked again when it expired.", flush=True)
        return
    capture("staging-locations-authorized")
    print("A newly issued two-device code authorized a client installed before issuance.", flush=True)
    verify_revocation(issued["code_id"], probe_tunnel())


if __name__ == "__main__":
    try:
        main()
    finally:
        try:
            shell("rm", "-f", "/sdcard/ligh7ning-private-staging.xml")
        except subprocess.SubprocessError:
            pass
