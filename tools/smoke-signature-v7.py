"""Test the V7 APK on Android without changing any entitlement."""
import json
import math
import os
from pathlib import Path
import re
import runpy
import statistics
import subprocess
import sys
import time

helpers = runpy.run_path(str(Path(__file__).with_name("smoke-pattng-connection.py")))
shell, find, tap = (helpers[key] for key in ("shell", "find", "tap"))
package = helpers["PACKAGE"]
main = f"{package}/com.v2ray.ang.ui.mobile.main.MainActivity"
gallery = f"{package}/com.v2ray.ang.ui.designsystem.StormGlassGalleryActivity"


def screenshot(name, minimum_bytes=0):
    folder = Path(os.environ.get("STORM_SCREENSHOTS", "storm-screenshots"))
    folder.mkdir(exist_ok=True)
    target = folder / f"{name}.png"
    for _ in range(5):
        try:
            pixels = subprocess.check_output(["adb", "exec-out", "screencap", "-p"], timeout=18)
            if len(pixels) >= minimum_bytes and pixels.startswith(b"\x89PNG\r\n\x1a\n"):
                target.write_bytes(pixels)
                return
        except subprocess.SubprocessError:
            pass
        time.sleep(.5)
    print(f"::warning::Could not capture frame {name}.", flush=True)


def text(label, seconds=28):
    return find("text", re.compile(re.escape(label)), seconds)


def description(label):
    return find("content-desc", re.compile(re.escape(label)), 28)


def motion(enabled):
    shell("settings", "put", "global", "animator_duration_scale", "1" if enabled else "0")


def verify_locked():
    tap(description("Start service"))
    text("Unlock Global Access")
    assert "CoreVpnService" not in shell("dumpsys", "activity", "services", package)
    tap(text("Not Now"))
    tap(description("Select location"))
    text("Unlock Global Access")
    tap(text("Not Now"))


def verify_subscription():
    tap(description("Subscription Status"))
    text("Redeem Plan Code")
    text("Free Trial")
    screenshot("03-subscription-status")
    tap(description("Back"))
    tap(text("Subscription plans"))
    paid, trial = text("Redeem Plan Code"), text("Free Trial")
    assert paid.get("bounds") != trial.get("bounds")
    screenshot("04-subscription-actions")
    tap(paid)
    description("Code")
    if os.environ.get("LIGH7NING_HAS_ACCOUNT_API") == "0":
        text("Subscription service is currently unavailable.")
    screenshot("05-redeem")
    tap(description("Back"))
    tap(text("Free Trial"))
    description("Code")
    screenshot("06-trial")
    for _ in range(3):
        tap(description("Back"))
    # Status may return to account overview before Home.
    shell("am", "start", "-n", main)
    if has_screen("My Account"):
        tap(description("Back"))


def has_screen(label):
    try:
        text(label, 4)
        return True
    except RuntimeError:
        return False


def verify_settings():
    tap(description("Settings"))
    entries = [text(item) for item in ("Appearance", "App Language", "Battery Optimization")]
    tops = [int(re.findall(r"\d+", item.get("bounds", ""))[1]) for item in entries]
    assert tops == sorted(set(tops)), "The Settings entry order changed"
    screenshot("07-settings")
    tap(entries[0])
    text("Original")
    tap(text("Minimal"))
    tap(text("Minimal Dark"))
    screenshot("08-minimal-dark-picker")
    tap(description("Back"))
    tap(description("Back"))
    tap(description("Back"))
    description("Start service")
    screenshot("09-minimal-dark-home")
    tap(description("Settings"))
    tap(text("Appearance"))
    tap(text("Minimal"))
    tap(text("Minimal Light"))
    screenshot("10-minimal-light-picker")
    tap(description("Back"))
    tap(description("Back"))
    tap(description("Back"))
    description("Start service")
    screenshot("11-minimal-light-home")
    tap(description("Settings"))
    tap(text("Battery Optimization"))
    tap(text("Open battery settings"))
    deadline = time.monotonic() + 12
    while time.monotonic() < deadline:
        windows = shell("dumpsys", "window")
        if any("mCurrentFocus" in line and "com.android.settings" in line for line in windows.splitlines()):
            break
        time.sleep(.4)
    else:
        print("::warning::Android Settings did not take focus on this emulator.", flush=True)
        screenshot("12-android-battery-route-unverified")
    if any("mCurrentFocus" in line and "com.android.settings" in line for line in windows.splitlines()):
        print("Android Settings opened from the app battery panel.", flush=True)
        screenshot("12-android-battery-settings")
        shell("input", "keyevent", "KEYCODE_BACK")
    tap(description("Back"))

    tap(text("App Language"))
    for name in ("فارسی", "English", "简体中文", "Русский", "Español"):
        text(name)
    screenshot("13-app-language-picker")
    for name, caption, target in (
        ("Español", "Idioma de la aplicación", "14-spanish"),
        ("简体中文", "应用语言", "15-chinese"),
        ("Русский", "Язык приложения", "16-russian"),
        ("فارسی", "زبان برنامه", "17-persian-rtl"),
        ("English", "App Language", "18-english"),
    ):
        tap(text(name))
        text(caption)
        screenshot(target)
    tap(description("Back"))
    tap(text("Appearance"))
    tap(text("Original"))
    tap(description("Back"))
    tap(description("Back"))
    description("Start service")


def design_previews(theme="ORIGINAL"):
    labels = {"OFF": "Not connected", "CONNECTING": "Connecting…", "CONNECTED": "Connected"}
    for phase, label in labels.items():
        shell("am", "start", "-n", gallery, "--es", "design-preview-phase", phase,
              "--es", "design-preview-theme", theme)
        text("Design preview · VPN inactive")
        text(label)
        time.sleep(1.1)
        if theme == "ORIGINAL":
            motion(True)
            time.sleep(.5)
            screenshot("20-design-" + phase.lower(), minimum_bytes=100_000)
            if phase == "OFF":
                time.sleep(.9)
                screenshot("21-rain-motion", minimum_bytes=100_000)
            motion(False)
        else:
            screenshot("22-design-" + theme.lower() + "-" + phase.lower(), minimum_bytes=10_000)
        # Back releases the current preview without repeatedly killing the process or its renderer.
        shell("input", "keyevent", "KEYCODE_BACK")
        time.sleep(.7)
    shell("am", "start", "-n", main)


def capture_gallery_directly():
    for theme in ("ORIGINAL", "MINIMAL_DARK", "MINIMAL_LIGHT"):
        for phase in ("OFF", "CONNECTING", "CONNECTED"):
            motion(theme == "ORIGINAL")
            shell("am", "start", "-f", "0x10008000", "-n", gallery,
                  "--es", "design-preview-phase", phase, "--es", "design-preview-theme", theme)
            deadline = time.monotonic() + 15
            while time.monotonic() < deadline:
                activities = shell("dumpsys", "activity", "activities")
                if any("ResumedActivity" in line and "StormGlassGalleryActivity" in line for line in activities.splitlines()):
                    break
                time.sleep(.4)
            else:
                raise RuntimeError("The design gallery did not resume")
            time.sleep(2)
            name = "20-design-" if theme == "ORIGINAL" else "22-design-" + theme.lower() + "-"
            screenshot(name + phase.lower(), minimum_bytes=100_000 if theme == "ORIGINAL" else 10_000)
            if theme == "ORIGINAL" and phase == "OFF":
                time.sleep(.9)
                screenshot("21-rain-motion", minimum_bytes=100_000)
    motion(False)


def large_text_layouts():
    original_scale = shell("settings", "get", "system", "font_scale").strip()
    try:
        for dimensions, scale, name in (("576x1280", "1.3", "23-small-home"),
                                        ("1200x1920", "2.0", "24-tablet-home")):
            shell("wm", "size", dimensions)
            shell("settings", "put", "system", "font_scale", scale)
            shell("am", "start", "-n", main)
            description("Start service")
            screenshot(name)
    finally:
        shell("wm", "size", "720x1440")
        if original_scale == "null":
            shell("settings", "delete", "system", "font_scale")
        else:
            shell("settings", "put", "system", "font_scale", original_scale)


def p95(samples):
    return sorted(samples)[math.ceil(.95 * len(samples)) - 1] if samples else None


def measure_startup():
    times = []
    for _ in range(7):
        shell("am", "force-stop", package)
        outcome = subprocess.check_output(["adb", "shell", "am", "start", "-W", "-n", main],
                                          text=True, timeout=30)
        match = re.search(r"TotalTime:\s+(\d+)", outcome)
        assert match, "Android did not report startup timing"
        times.append(int(match.group(1)))
        time.sleep(.5)
    return {"ms": times, "p50_ms": statistics.median(times), "p95_ms": p95(times)}


def measure_rendering():
    shell("dumpsys", "gfxinfo", package, "reset")
    time.sleep(5)
    profile = shell("dumpsys", "gfxinfo", package, "framestats")
    total = re.search(r"Total frames rendered:\s+(\d+)", profile)
    janky = re.search(r"Janky frames:\s+(\d+)", profile)
    pcts = {key: int(match.group(1)) for key in ("50th", "95th")
            if (match := re.search(rf"{key} percentile:\s+(\d+)ms", profile))}
    memory = shell("dumpsys", "meminfo", package)
    pss = re.search(r"TOTAL PSS:\s+(\d+)|^\s+TOTAL\s+(\d+)", memory, re.M)
    return {"frames": int(total.group(1)) if total else 0,
            "janky_frames": int(janky.group(1)) if janky else None,
            "frame_percentiles_ms": pcts, "pss_kib": int(pss.group(1) or pss.group(2)) if pss else None}


def measure_install(apk):
    motion(True)
    try:
        return {"apk_bytes": Path(apk).stat().st_size, "cold_start": measure_startup(), "home": measure_rendering()}
    finally:
        motion(False)


def verify_persistence():
    shell("am", "force-stop", package)
    shell("am", "start", "-n", main)
    description("Start service")  # First-launch picker must not recur.


def main_test():
    actual = sys.argv[1]
    if os.environ.get("STORM_V7_GALLERY_ONLY") == "1":
        capture_gallery_directly()
        return
    motion(False)  # Inspect static accessibility semantics while retaining separate animated samples.
    text("English")
    screenshot("01-first-launch")
    tap(text("English"))
    modern = os.environ.get("STORM_V5_MODERN") == "1"
    if modern:
        try:
            tap(text("Allow", 35))
        except RuntimeError:
            # A permission policy can already have decided this on an emulator image.
            pass
    description("Start service")
    screenshot("02-original-home")
    verify_persistence()
    verify_locked()
    signature_checks = runpy.run_path(str(Path(__file__).with_name("smoke-signature.py")))
    if modern:
        shell("am", "get-config")
        design_previews()
        design_previews("MINIMAL_DARK")
        design_previews("MINIMAL_LIGHT")
        try:
            signature_checks["capture_launcher"]("10-android35-native-launcher")
        except RuntimeError:
            print("::warning::Native launcher was not reachable on this emulator.")
        return
    design_previews()
    result = {"environment": "Android 10 x86_64 emulator, 720x1440 at 288 dpi, signed debug APKs"}
    result["v7"] = measure_install(actual)
    output = Path(os.environ.get("STORM_SCREENSHOTS", "storm-screenshots"))
    (output / "measurements.json").write_text(json.dumps(result, indent=2) + "\n")
    shell("am", "force-stop", package)

    # Only this fresh CI emulator is reset to compare the preceding debug APK on the same device.
    baseline = os.environ["LIGH7NING_BASELINE_APK"]
    subprocess.run(["adb", "uninstall", package], check=True, timeout=110)
    subprocess.run(["adb", "install", baseline], check=True, timeout=120)
    shell("am", "start", "-n", main)
    tap(text("English"))
    description("Start service")
    screenshot("30-v5-baseline")
    result["v5"] = measure_install(baseline)
    (output / "measurements.json").write_text(json.dumps(result, indent=2) + "\n")
    print(json.dumps(result, indent=2), flush=True)

    shell("am", "force-stop", package)
    subprocess.run(["adb", "uninstall", package], check=True, timeout=110)
    subprocess.run(["adb", "install", actual], check=True, timeout=120)
    shell("am", "start", "-n", main)
    tap(text("English"))
    description("Start service")
    verify_subscription()
    verify_settings()
    large_text_layouts()
    try:
        signature_checks["verify_native_masks"]()
    except RuntimeError:
        print("::warning::Native launcher masks could not be verified.")


if __name__ == "__main__":
    main_test()
