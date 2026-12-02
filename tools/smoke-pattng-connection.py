"""Exercise private locations, VPN startup, connectivity tests, and tunneled HTTPS."""

import os
from pathlib import Path
import re
import shlex
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PACKAGE = "com.ligh7ning.pattngbase"
UI_PATH = "/sdcard/ligh7ning-smoke.xml"
PROFILE_NAME = os.environ.get("STORM_PROFILE_NAME", "LIGH7NING-CI")
CATALOG_ASSET = Path("V2rayNG/app/src/main/assets/ligh7ning-locations.txt")
FIXTURE_COUNTRIES = {
    "AU": "Australia", "AT": "Austria", "BE": "Belgium", "BR": "Brazil", "CA": "Canada",
    "CZ": "Czechia", "DK": "Denmark", "FI": "Finland", "FR": "France", "DE": "Germany",
    "IN": "India", "ID": "Indonesia", "IE": "Ireland", "IT": "Italy", "JP": "Japan",
    "LT": "Lithuania", "NL": "Netherlands", "NO": "Norway", "PL": "Poland", "RO": "Romania",
    "RS": "Serbia", "SG": "Singapore", "ES": "Spain", "SE": "Sweden", "CH": "Switzerland",
    "GB": "United Kingdom", "US": "United States",
}


def fixture():
    records = []
    for code, country in FIXTURE_COUNTRIES.items():
        name = PROFILE_NAME if code == "US" else ("Hesse" if code == "DE" else code + "-CI")
        profile = ("aether://?protocol=masque&scan=balanced&ip=v4&transport=h2"
                   f"&psiphon=chain&psiphon_mode=auto&region={code}#CI")
        records.extend((country, f"{country} - {name}", profile))
    return "\n".join(records) + "\n"


def shell(*args):
    return subprocess.run(
        ["adb", "shell", shlex.join(args)], check=True, text=True,
        stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=15,
    ).stdout


def find(key, value, seconds):
    deadline = time.monotonic() + seconds
    root = None
    while time.monotonic() < deadline:
        try:
            shell("uiautomator", "dump", UI_PATH)
            root = ET.fromstring(shell("cat", UI_PATH))
        except (subprocess.SubprocessError, ET.ParseError):
            continue
        for node in root.iter("node"):
            label = node.get(key, "")
            if (isinstance(value, str) and value in label) or (
                isinstance(value, re.Pattern) and value.fullmatch(label)
            ):
                return node
    if root is not None:
        labels = [node.get("content-desc") or node.get("text") for node in root.iter("node")]
        print("Last screen:", " | ".join(label for label in labels if label), flush=True)
    raise RuntimeError(f"The emulator UI did not show {value!r}")


def center(node):
    left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds", "")))
    return (left + right) // 2, (top + bottom) // 2


def tap(node):
    x, y = center(node)
    shell("input", "tap", str(x), str(y))


def screenshot(name):
    folder = Path(os.environ.get("STORM_SCREENSHOTS", "storm-screenshots"))
    folder.mkdir(exist_ok=True)
    path = folder / (name + ".png")
    remote = "/sdcard/ligh7ning-screenshot.png"
    try:
        subprocess.run(["adb", "shell", "screencap", "-p", remote], check=True, timeout=35)
        subprocess.run(["adb", "pull", remote, str(path)], check=True, timeout=25)
    except subprocess.SubprocessError:
        path.unlink(missing_ok=True)
        print(f"::warning::Unable to capture {name}")


def check_traffic():
    port = subprocess.check_output(["adb", "forward", "tcp:0", "tcp:10808"], text=True).strip()
    try:
        deadline = time.monotonic() + 100
        while time.monotonic() < deadline:
            response = subprocess.run(
                ["curl", "--noproxy", "", "--socks5-hostname", f"127.0.0.1:{port}", "--fail",
                 "--silent", "--connect-timeout", "5", "--max-time", "10",
                 "-o", "/dev/null", "https://www.cloudflare.com/cdn-cgi/trace"],
            )
            if response.returncode == 0:
                return
            time.sleep(1)
        raise RuntimeError("HTTPS did not pass through the app's SOCKS listener.")
    finally:
        subprocess.run(["adb", "forward", "--remove", f"tcp:{port}"], check=False)


def check_latency(name):
    tap(find("content-desc", "Connection details", 20))
    find("text", "Connection details", 20)
    result = find("text", re.compile(r"\d+ ms|No response from the route"), 35).get("text")
    print(f"{name} latency: {result}", flush=True)
    screenshot(name)
    tap(find("text", "Cancel", 15))


def check_layouts():
    activity = PACKAGE + "/com.v2ray.ang.ui.mobile.main.MainActivity"
    font_scale = shell("settings", "get", "system", "font_scale").strip()
    try:
        for resolution, scale, name in [
            ("576x1280", "1.0", "08-narrow"),
            ("1080x1600", "1.35", "09-wide-large-text"),
        ]:
            shell("am", "force-stop", PACKAGE)
            shell("wm", "size", resolution)
            shell("settings", "put", "system", "font_scale", scale)
            shell("am", "start", "-n", activity)
            find("text", "Select location", 40)
            tap(find("content-desc", "Select location", 25))
            find("text", "All (27)", 25)
            screenshot(name)
            tap(find("text", "Germany", 25))
            find("text", "Hesse", 25)
            screenshot(name + "-detail")
            print(f"Country and city controls responded at {resolution}, font scale {scale}.", flush=True)
    finally:
        shell("wm", "size", "720x1440")
        if font_scale == "null":
            shell("settings", "delete", "system", "font_scale")
        else:
            shell("settings", "put", "system", "font_scale", font_scale)

    shell("am", "force-stop", PACKAGE)
    shell("am", "start", "-n", activity)
    tap(find("content-desc", "Settings", 25))
    tap(find("text", "Language", 25))
    tap(find("text", "فارسی", 25))
    find("text", "زبان", 25)
    shell("input", "keyevent", "KEYCODE_BACK")
    tap(find("content-desc", "انتخاب لوکیشن", 30))
    find("text", "همه", 25)
    back_x, _ = center(find("content-desc", "بازگشت", 25))
    refresh_x, _ = center(find("content-desc", "تازه‌سازی پینگ", 25))
    if back_x <= refresh_x:
        raise RuntimeError("The Persian heading did not put the back button on the right.")
    screenshot("10-persian-rtl")
    tap(find("text", "Germany", 25))
    find("text", "Hesse", 25)
    screenshot("10-persian-rtl-detail")
    print("Country and city controls responded in Persian with a mirrored header.", flush=True)


def main():
    if os.environ.get("STORM_LAYOUT_TEST") == "1":
        check_layouts()
        return

    if os.environ.get("STORM_GALLERY_TEST") == "1":
        shell("am", "start", "-n", PACKAGE + "/com.v2ray.ang.ui.designsystem.StormGlassGalleryActivity")
        find("text", "Storm Glass Gallery", 30)
        tap(find("text", "Switch sample state", 20))
        screenshot("00-gallery")
        tap(find("text", "Flags", 20))
        find("text", "AU", 20)
        screenshot("00-gallery-flags")
        print("The debug gallery opened and both the component and flag pages responded.", flush=True)
    shell("am", "force-stop", PACKAGE)
    shell("am", "start", "-n", PACKAGE + "/com.v2ray.ang.ui.mobile.main.MainActivity")
    find("text", "Select location", 35)
    tap(find("content-desc", "Select location", 25))
    find("text", "All (27)", 35)
    print("All 27 bundled locations are visible after a fresh install.", flush=True)
    screenshot("01-countries")
    if os.environ.get("STORM_GALLERY_TEST") == "1":
        tap(find("class", "android.widget.EditText", 15))
        shell("input", "text", "germ")
        find("text", "Germany", 20)
        tap(find("content-desc", "Clear", 15))
        shell("input", "keyevent", "KEYCODE_BACK")
        find("text", "All (27)", 15)
        print("Country search and its clear button responded.", flush=True)
    tap(find("text", "Germany", 20))
    find("text", "Hesse", 25)
    screenshot("02-germany")
    tap(find("content-desc", "Back", 15))
    tap(find("text", "United States", 20))
    find("text", PROFILE_NAME, 30)
    screenshot("02-servers")
    tap(find("text", PROFILE_NAME, 20))
    find("text", PROFILE_NAME, 30)
    print("The chosen location returned to the home screen.", flush=True)
    screenshot("03-selected")
    check_latency("04-offline-ping")
    tap(find("content-desc", "Start service", 25))
    tap(find("resource-id", "android:id/button1", 25))
    try:
        find("text", "Connecting", 25)
        screenshot("05-connecting")
    except RuntimeError:
        print("Connecting passed before the accessibility capture.", flush=True)
    check_traffic()
    find("text", "Disconnect", 30)
    screenshot("06-connected")
    print("LIGH7NING Aether live connection validated.")
    check_latency("07-online-ping")


if __name__ == "__main__":
    if sys.argv[1:] == ["--write-bundled-fixture"]:
        CATALOG_ASSET.parent.mkdir(parents=True, exist_ok=True)
        with CATALOG_ASSET.open("x", encoding="utf-8") as file:
            file.write(fixture())
    else:
        main()
