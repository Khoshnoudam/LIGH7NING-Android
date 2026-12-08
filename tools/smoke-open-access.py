"""Exercise the offline OPEN UI using a synthetic catalog only."""

import os
import re
import runpy
from pathlib import Path

helpers = runpy.run_path(str(Path(__file__).with_name("smoke-pattng-connection.py")))
shell, find, tap = (helpers[name] for name in ("shell", "find", "tap"))
assert shell("getconf", "PAGE_SIZE").strip() == os.environ.get("STORM_EXPECTED_PAGE_SIZE", "4096")
if os.environ.get("STORM_ANDROID_IMAGE_TAG") == "default":
    assert not shell("pm", "list", "packages", "com.google.android.gms").strip()
shell("svc", "wifi", "disable")
shell("svc", "data", "disable")
tap(find("text", re.compile(r"English"), 60))
if int(shell("getprop", "ro.build.version.sdk").strip()) >= 33:
    tap(find("text", re.compile(r"Don[’']t allow", re.IGNORECASE), 25))
tap(find("content-desc", "Select location", 45))
find("text", "All (27)", 35)
tap(find("class", "android.widget.EditText", 15))
shell("input", "text", "United")
tap(find("text", "United States", 30))
tap(find("text", "Offline US", 30))
find("text", "Offline US", 25)
tap(find("content-desc", "Start service", 30))
find("resource-id", "android:id/button1", 25)
print("The app opened offline, selected a fixture location without an account, and reached Android VPN consent.", flush=True)
