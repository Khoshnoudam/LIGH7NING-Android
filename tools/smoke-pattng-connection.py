"""Exercise private locations, VPN startup, connectivity tests, and tunneled HTTPS."""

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


def tap(node):
    left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds", "")))
    shell("input", "tap", str((left + right) // 2), str((top + bottom) // 2))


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


def main():
    profile = ("aether://?protocol=masque&scan=balanced&ip=v4&transport=h2"
               "&psiphon=chain&psiphon_mode=auto&region=US#CI")
    catalog = f"United States\nUnited States - {PROFILE_NAME}\n{profile}\n"
    shell("am", "force-stop", PACKAGE)
    install = ("run-as " + PACKAGE
               + " sh -c 'umask 077; mkdir -p no_backup && cat > no_backup/ligh7ning-locations.txt'")
    subprocess.run(["adb", "shell", "-T", install], input=catalog, check=True, text=True, timeout=20)
    shell("am", "start", "-n", PACKAGE + "/com.v2ray.ang.ui.mobile.main.MainActivity")
    tap(find("content-desc", "Select location", 35))
    find("text", "United States", 35)
    screenshot("01-countries")
    tap(find("text", "United States", 20))
    find("text", PROFILE_NAME, 30)
    screenshot("02-servers")
    tap(find("text", PROFILE_NAME, 20))
    find("text", PROFILE_NAME, 30)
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
    main()
