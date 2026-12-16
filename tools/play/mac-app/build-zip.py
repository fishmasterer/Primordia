#!/usr/bin/env python3
"""Package "Play Primordia.app" into a zip, with the execute bit set on its program.

    python3 tools/play/mac-app/build-zip.py OUT.zip [VERSION]

Built straight into the zip (no .app folder on disk), so this works from Linux too.
The zip stores Unix modes, which macOS keeps when it unzips: that is what makes the
app runnable after a browser download.
"""
import os, sys, zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
out = sys.argv[1]
version = sys.argv[2] if len(sys.argv) > 2 else "1.0"
APP = "Play Primordia.app/Contents/"

plist = f"""<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
    <key>CFBundleName</key><string>Play Primordia</string>
    <key>CFBundleDisplayName</key><string>Play Primordia</string>
    <key>CFBundleIdentifier</key><string>dev.primordia.play</string>
    <key>CFBundleExecutable</key><string>Play Primordia</string>
    <key>CFBundleIconFile</key><string>icon</string>
    <key>CFBundlePackageType</key><string>APPL</string>
    <key>CFBundleInfoDictionaryVersion</key><string>6.0</string>
    <key>CFBundleShortVersionString</key><string>{version}</string>
    <key>CFBundleVersion</key><string>{version}</string>
    <key>LSMinimumSystemVersion</key><string>10.13</string>
    <key>NSHighResolutionCapable</key><true/>
</dict>
</plist>
"""

def add(z, name, data, mode):
    info = zipfile.ZipInfo(name, date_time=(2026, 1, 1, 0, 0, 0))
    info.create_system = 3                       # Unix, so the mode is honoured
    if name.endswith("/"):
        info.external_attr = ((0o040000 | mode) << 16) | 0x10
    else:
        info.external_attr = (0o100000 | mode) << 16
        info.compress_type = zipfile.ZIP_DEFLATED
    z.writestr(info, data)

with open(os.path.join(HERE, "launcher.sh"), "rb") as f: launcher = f.read()
with open(os.path.join(HERE, "icon.icns"), "rb") as f: icon = f.read()
with zipfile.ZipFile(out, "w") as z:
    for d in ["Play Primordia.app/", APP, APP + "MacOS/", APP + "Resources/"]:
        add(z, d, b"", 0o755)
    add(z, APP + "Info.plist", plist.encode(), 0o644)
    add(z, APP + "PkgInfo", b"APPL????", 0o644)
    add(z, APP + "MacOS/Play Primordia", launcher, 0o755)
    add(z, APP + "Resources/icon.icns", icon, 0o644)
print("Wrote", out)
