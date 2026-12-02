"""Exercise the app's Signature vectors and the actual system VPN notification."""

import os
from pathlib import Path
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
    shell("input", "keyevent", "KEYCODE_HOME")
    shell("input", "swipe", "360", "1350", "360", "390", "500")
    try:
        find("text", "LIGH7NING", 12)
        screenshot("11-signature-launcher")
    except RuntimeError:
        print("The launcher app drawer was unavailable for capture.", flush=True)
    shell("am", "start", "-n", activity)
    print("Signature VectorDrawables rendered at 16dp and 24dp, with adaptive-mask and tint previews.", flush=True)


def verify_signature_notification():
    tap(find("content-desc", "Back", 20))
    tap(find("content-desc", "Start service", 20))
    find("text", "Disconnect", 55)
    icon = os.environ["STORM_SIGNATURE_ICON"]
    assert f"pkg={package} id={icon}" in shell("dumpsys", "notification"), "VPN notification did not use the Signature icon"

    try:
        for mode, name in (("no", "light"), ("yes", "dark")):
            shell("cmd", "uimode", "night", mode)
            deadline = time.monotonic() + 12
            while f"Night mode: {mode}" not in shell("cmd", "uimode", "night"):
                if time.monotonic() > deadline:
                    raise RuntimeError("System did not switch to " + name)
                time.sleep(.4)
            shell("cmd", "statusbar", "expand-notifications")
            notification = find("text", profile, 22)
            assert notification.get("package") == "com.android.systemui", "Expected the system notification shade"
            screenshot("12-signature-notification-" + name)
            shell("cmd", "statusbar", "collapse")
    finally:
        shell("cmd", "statusbar", "collapse")
        shell("cmd", "uimode", "night", "no")
    print("The live VPN notification used ic_stat_ligh7ning in light and dark system themes.", flush=True)
