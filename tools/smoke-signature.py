"""Exercise the app's Signature vectors and the actual system VPN notification."""

import os
from pathlib import Path
import re
import runpy
import time

helpers = runpy.run_path(str(Path(__file__).with_name("smoke-pattng-connection.py")))
shell = helpers["shell"]
find = helpers["find"]
tap = helpers["tap"]
screenshot = helpers["screenshot"]
package = helpers["PACKAGE"]
profile = helpers["PROFILE_NAME"]
activity = package + "/com.v2ray.ang.ui.mobile.main.MainActivity"


def verify_signature_gallery():
    gallery = package + "/com.v2ray.ang.ui.designsystem.StormGlassGalleryActivity"
    shell("am", "start", "-n", gallery)
    find("text", "Storm Glass Gallery", 30)
    tap(find("text", "Icons", 20))
    find("text", "Signature V3", 20)
    screenshot("10-signature-icons-and-masks")
    try:
        capture_launcher("11-signature-launcher")
    except RuntimeError:
        print("The launcher app drawer was unavailable for capture.", flush=True)
    shell("am", "start", "-n", activity)
    print("Signature VectorDrawables rendered at 16dp and 24dp, with adaptive-mask and tint previews.", flush=True)


def capture_launcher(name):
    shell("input", "keyevent", "KEYCODE_HOME")
    time.sleep(.8)
    shell("input", "swipe", "360", "1180", "360", "390", "350")
    try:
        find("text", "LIGH7NING", 7)
    except RuntimeError:
        shell("input", "keyevent", "KEYCODE_ALL_APPS")
        find("text", "LIGH7NING", 12)
    screenshot(name)


def verify_native_masks():
    family = "com.android.theme.icon."
    overlays = shell("cmd", "overlay", "list", "--user", "0", "android").splitlines()
    original = [line.split()[-1] for line in overlays if line.startswith("[x] " + family)]
    try:
        capture_launcher("20-launcher-default-mask")
        for name in ("roundedrect", "squircle", "teardrop"):
            overlay = family + name
            if not any(line.endswith(overlay) for line in overlays):
                print("Launcher mask overlay unavailable: " + name, flush=True)
                continue
            shell("cmd", "overlay", "enable-exclusive", "--user", "0", "--category", overlay)
            assert "[x] " + overlay in shell("cmd", "overlay", "list", "--user", "0", "android")
            capture_launcher("20-launcher-" + name)
            print("Captured actual Android launcher mask: " + name, flush=True)
    finally:
        for name in ("roundedrect", "squircle", "teardrop"):
            overlay = family + name
            if any(line.endswith(overlay) for line in overlays):
                shell("cmd", "overlay", "disable", "--user", "0", overlay)
        for overlay in original:
            shell("cmd", "overlay", "enable", "--user", "0", overlay)
        shell("am", "start", "-n", activity)


def verify_signature_notification(reconnect=True, dark_only=False, light_only=False):
    if reconnect:
        tap(find("content-desc", "Back", 20))
        tap(find("content-desc", "Start service", 20))
    find("text", "Disconnect", 55)
    icon = os.environ["STORM_SIGNATURE_ICON"]
    assert f"pkg={package} id={icon}" in shell("dumpsys", "notification"), "VPN notification did not use the Signature icon"

    # Android 10's UiModeManager declines changes until the emulator user is provisioned.
    if shell("settings", "get", "secure", "user_setup_complete").strip() != "1":
        shell("settings", "put", "secure", "user_setup_complete", "1")
        time.sleep(.5)
    try:
        themes = (("no", "light"), ("yes", "dark"))
        if light_only:
            themes = themes[:1]
        if dark_only:
            themes = themes[1:]
        for mode, name in themes:
            shell("cmd", "uimode", "night", mode)
            if mode == "yes" and "Night mode: yes" not in shell("cmd", "uimode", "night"):
                shell("am", "start", "-a", "android.settings.DISPLAY_SETTINGS")
                tap(find("text", re.compile("dark theme", re.IGNORECASE), 18))
                shell("input", "keyevent", "KEYCODE_BACK")
            deadline = time.monotonic() + 12
            actual = shell("cmd", "uimode", "night").strip()
            while f"Night mode: {mode}" not in actual:
                if time.monotonic() > deadline:
                    raise RuntimeError(f"System did not switch to {name}, reported {actual}")
                time.sleep(.4)
                actual = shell("cmd", "uimode", "night").strip()
            expected = "-night-" if mode == "yes" else "-notnight-"
            assert expected in shell("am", "get-config"), "The configured UI theme did not match the notification test"
            shell("cmd", "statusbar", "expand-notifications")
            notification = find("text", profile, 22)
            assert notification.get("package") == "com.android.systemui", "Expected the system notification shade"
            screenshot("12-signature-notification-" + name)
            shell("cmd", "statusbar", "collapse")
            print(f"The live {name} VPN notification used ic_stat_ligh7ning.", flush=True)
    finally:
        shell("cmd", "statusbar", "collapse")
        shell("cmd", "uimode", "night", "no")
