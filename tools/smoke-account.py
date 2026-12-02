"""Verify the integrated account, the demo entitlement, and the real VPN in one APK."""

from pathlib import Path
import os
import re
import runpy
import subprocess
import time

helpers = runpy.run_path(str(Path(__file__).with_name("smoke-pattng-connection.py")))
shell = helpers["shell"]
find = helpers["find"]
tap = helpers["tap"]
screenshot = helpers["screenshot"]
check_traffic = helpers["check_traffic"]
package = helpers["PACKAGE"]
profile = helpers["PROFILE_NAME"]
activity = package + "/com.v2ray.ang.ui.mobile.main.MainActivity"
hero = os.environ.get("STORM_HERO_TEST") == "1"


def label(value, seconds=30):
    return find("text", value, seconds)


def description(value, seconds=30):
    return find("content-desc", value, seconds)


def enter_code(code):
    tap(description("Code"))
    shell("input", "text", code)
    shell("input", "keyevent", "KEYCODE_BACK")


def activate():
    tap(label(re.compile("Redeem")))
    label("Access activated")
    screenshot("06-activated")
    tap(label(re.compile("OK")))
    description("Select location")


def vpn_is_alive():
    return "CoreVpnService" in shell("dumpsys", "activity", "services", package)


def verify_lock():
    label("Subscription required")
    tap(description("Start service"))
    label("Unlock Global Access")
    assert not vpn_is_alive(), "The locked connection action started the VPN service"
    tap(label("Not Now"))
    tap(description("Select location"))
    label("Unlock Global Access")
    screenshot("01-locked")
    tap(label("Upgrade Plans"))
    label("Subscription plans")
    label("Premium · Demo")
    screenshot("02-plans")
    print("Locked connect and location controls link directly to subscription plans.", flush=True)


def verify_profile():
    tap(description("Back"))
    label("My Account")
    screenshot("03-account")
    tap(description("Edit profile"))
    label("Profile photo")
    tap(label("Ice avatar"))
    node = description("Display name")
    tap(node)
    shell("input", "keyevent", "KEYCODE_MOVE_END")
    shell("input", "keyevent", *(["KEYCODE_DEL"] * 30))
    shell("input", "text", "Account%sTest")
    shell("input", "keyevent", "KEYCODE_BACK")
    tap(label("Save profile"))
    label("Account Test")
    print("The name and preset avatar were saved through My Account.", flush=True)


def verify_validation():
    tap(label("Redeem Code"))
    enter_code("invalid000000000")
    label("Incorrect Redeem Code")
    screenshot("04-code-invalid")
    tap(description("Clear"))
    tap(label("Test subscription code"))
    label("Valid code")
    screenshot("05-code-valid")
    tap(description("Back"))
    label("No active subscription")
    print("Invalid and valid codes produced distinct results. Validation alone did not activate access.", flush=True)


def verify_hero_label(action, visible_label):
    control = description(action)
    text = label(re.compile(visible_label))
    control_bottom = int(re.findall(r"\d+", control.get("bounds", ""))[3])
    label_top = int(re.findall(r"\d+", text.get("bounds", ""))[1])
    # Android 10 can expose the description on a separate accessibility node.
    # The smoke test uses these bounds to tap the actual control and verifies the service result.
    assert label_top > control_bottom, f"{visible_label} must be outside the circular tap target"


def capture_startup_frames():
    # Capture directly via adb so UI Automator's idle wait cannot miss real startup frames.
    folder = Path(os.environ.get("STORM_SCREENSHOTS", "storm-screenshots"))
    folder.mkdir(exist_ok=True)
    for index in range(1, 13):
        pixels = subprocess.check_output(["adb", "exec-out", "screencap", "-p"], timeout=15)
        (folder / f"v4-startup-{index:02}.png").write_bytes(pixels)
        time.sleep(.2)


def verify_trial_and_vpn():
    tap(label("Free Trial"))
    if os.environ.get("STORM_ACCOUNT_NEW_CODES") == "1":
        enter_code("demohour00000010")
        label("Valid code")
        label("60 min")
        tap(description("Clear"))
    enter_code("demotria00000002")
    label("Valid code")
    activate()
    tap(description("Select location"))
    label("All (27)")
    tap(label("United States"))
    tap(label(profile))
    label(profile)
    if hero:
        verify_hero_label("Start service", "Connect")
        screenshot("v4-disconnected")
    tap(description("Start service"))
    tap(find("resource-id", "android:id/button1", 25))
    if hero:
        capture_startup_frames()
    check_traffic()
    label("Disconnect")
    if hero:
        verify_hero_label("Stop service", "Disconnect")
    screenshot("07-vpn-connected")
    assert vpn_is_alive(), "The Android VPN service did not stay active"
    print("Trial access unlocked all 27 locations, then Aether carried live HTTPS.", flush=True)

    shell("input", "keyevent", "KEYCODE_HOME")
    deadline = time.monotonic() + 130
    while time.monotonic() < deadline and vpn_is_alive():
        time.sleep(2)
    assert not vpn_is_alive(), "The VPN service stayed active after the trial expired in the background"
    shell("am", "start", "-n", activity)
    try:
        label("Your access has expired", 8)
        screenshot("08-expiry-notice")
        tap(label("Not Now"))
    except RuntimeError:
        # The account can already be expired on recreation, so no transition dialog is needed.
        pass
    label("Subscription required")
    tap(description("My Account"))
    label("Free Trial expired")
    screenshot("08-trial-expired")
    print("Trial expiry stopped the VPN while the app was in the background and re-locked access.", flush=True)


def verify_paid_and_restart():
    tap(label("Redeem Code"))
    dual = os.environ.get("STORM_ACCOUNT_NEW_CODES") == "1"
    plan = "Two devices · Demo" if dual else "Premium · Demo"
    if dual:
        enter_code("demodual00000001")
    else:
        tap(label("Test subscription code"))
    label("Valid code")
    activate()
    tap(description("My Account"))
    label(plan)
    tap(label("Device management"))
    label("Current device")
    if dual:
        label("1 / 2")
    screenshot("09-devices")
    shell("am", "force-stop", package)
    shell("am", "start", "-n", activity)
    tap(description("My Account"))
    label("Account Test")
    label(plan)
    print("A recovered paid subscription and edited profile persisted after a cold start.", flush=True)


def verify_persian_and_code_editing():
    tap(description("Settings"))
    tap(label("Language"))
    tap(label("فارسی"))
    label("زبان")
    shell("input", "keyevent", "KEYCODE_BACK")
    shell("wm", "size", "576x1280")
    shell("settings", "put", "system", "font_scale", "1.15")
    tap(description("حساب من"))
    tap(label("فعال‌سازی با کد"))
    field = description("کد فعال‌سازی")
    tap(field)
    shell("input", "text", "demoplan00000001")
    label("کد معتبر است")
    screenshot("10-persian-redeem")
    # Refocus the field after UI Automator inspection and place the caret inside its text.
    tap(description("کد فعال‌سازی"))
    shell("input", "keyevent", "KEYCODE_DEL")
    label(re.compile("[A-Z0-9]{4}-[A-Z0-9]{4}-[A-Z0-9]{4}-[A-Z0-9]{3}|[A-Z0-9]{15}"))
    tap(description("پاک کردن"))
    tap(description("کد فعال‌سازی"))
    shell("input", "text", "demoplan00000001")
    label("کد معتبر است")
    tap(description("کد فعال‌سازی"))
    shell("input", "text", "Z")
    label(re.compile("DEMO-PLAN-0000-0001|DEMOPLAN00000001"))
    label("کد معتبر است")
    shell("input", "keyevent", "KEYCODE_BACK")
    screenshot("11-persian-editor-verified")
    print("Persian code entry retained LTR groups, verified a middle deletion, and capped ordinary typing at 16.", flush=True)


def connect_for_notification():
    tap(description("My Account"))
    tap(label("Redeem Code"))
    tap(label("Test subscription code"))
    label("Valid code")
    activate()
    tap(description("Select location"))
    label("All (27)")
    tap(label("United States"))
    tap(label(profile))
    tap(description("Start service"))
    tap(find("resource-id", "android:id/button1", 25))


if __name__ == "__main__":
    signature = os.environ.get("STORM_SIGNATURE_TEST") == "1"
    if signature or hero:
        signature_checks = runpy.run_path(str(Path(__file__).with_name("smoke-signature.py")))
    if (signature or hero) and os.environ.get("STORM_SIGNATURE_NOTIFICATION_ONLY") == "1":
        connect_for_notification()
        signature_checks["verify_signature_notification"](reconnect=False, dark_only=True)
    elif os.environ.get("STORM_LAYOUT_TEST") == "1":
        if signature:
            signature_checks["verify_native_masks"]()
        verify_persian_and_code_editing()
    else:
        if signature:
            signature_checks["verify_signature_gallery"]()
        verify_lock()
        verify_profile()
        verify_validation()
        verify_trial_and_vpn()
        verify_paid_and_restart()
        if signature or hero:
            signature_checks["verify_signature_notification"](light_only=hero)
        if hero:
            tap(description("Stop service"))
            verify_hero_label("Start service", "Connect")
            assert not vpn_is_alive(), "The hero's stop action did not tear down the VPN service"
            print("The circular V4 control stopped the actual VPN.", flush=True)
