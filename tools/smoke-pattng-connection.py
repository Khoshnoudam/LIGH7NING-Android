"""Exercise profile import, VPN startup, and HTTPS through the app on a fresh emulator."""

import os
from pathlib import Path
import re
import shlex
import subprocess
import time
import xml.etree.ElementTree as ET

PACKAGE = "com.ligh7ning.pattngbase"
UI_PATH = "/sdcard/ligh7ning-smoke.xml"
PROFILE_NAME = "LIGH7NING-CI"


def shell(*args):
    return subprocess.run(
        ["adb", "shell", shlex.join(args)], check=True, text=True,
        stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=15,
    ).stdout


def find(key, value, seconds):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        try:
            shell("uiautomator", "dump", UI_PATH)
            root = ET.fromstring(shell("cat", UI_PATH))
        except (subprocess.SubprocessError, ET.ParseError):
            continue
        for node in root.iter("node"):
            if value in node.get(key, ""):
                return node
    raise RuntimeError(f"The emulator UI did not show {value!r}")


def tap(node):
    left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds", "")))
    shell("input", "tap", str((left + right) // 2), str((top + bottom) // 2))


def screenshot(name):
    folder = Path(os.environ.get("STORM_SCREENSHOTS", "storm-screenshots"))
    folder.mkdir(exist_ok=True)
    path = folder / (name + ".png")
    try:
        with path.open("wb") as output:
            subprocess.run(["adb", "exec-out", "screencap", "-p"], check=True, stdout=output, timeout=12)
    except subprocess.SubprocessError:
        # Some graphics runners send the complete PNG before the capture process returns.
        if not path.read_bytes().endswith(b"IEND\xaeB`\x82"):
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


def main():
    profile = ("aether://?protocol=masque&scan=balanced&ip=v4&transport=h2"
               f"&psiphon=chain&psiphon_mode=auto#{PROFILE_NAME}")
    shell("am", "start", "-W", "-n", PACKAGE + "/com.v2ray.ang.ui.UrlSchemeActivity",
          "-a", "android.intent.action.SEND", "-t", "text/plain", "--es", "android.intent.extra.TEXT", profile)
    dashboard = find("content-desc", "Profiles", 35)
    screenshot("01-disconnected")
    tap(dashboard)
    tap(find("text", PROFILE_NAME, 35))
    tap(find("content-desc", "Start service", 25))
    tap(find("resource-id", "android:id/button1", 25))
    find("content-desc", "Stop service", 125)
    screenshot("02-connecting")
    check_traffic()
    find("text", "Disconnect", 30)
    screenshot("03-connected")
    print("LIGH7NING Aether live connection validated.")


if __name__ == "__main__":
    main()
