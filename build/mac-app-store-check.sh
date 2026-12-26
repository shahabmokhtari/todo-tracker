#!/usr/bin/env bash
# Checks a Mac App Store build (build/mac-app-store.sh runs it): every program in it is sandboxed with the entitlements
# it needs and no others, nothing depends on Homebrew, and the server really runs in the sandbox: started by a small
# sandboxed app with this app's own entitlements, on a port and in a container of its own (never your tasks).
#   build/mac-app-store-check.sh <OneThing.app>
set -euo pipefail

app=${1%/}
repo=$(cd "$(dirname "$0")/.." && pwd)
server="$app/Contents/Resources/Server/OneThing.Web"
appex="$app/Contents/PlugIns/OneThingWidgets.appex"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
fail() { echo "Not ready for the Mac App Store: $1" >&2; exit 1; }

codesign --verify --deep --strict "$app" || fail 'its signature is broken'
[ "$(/usr/libexec/PlistBuddy -c 'Print :CFBundleIdentifier' "$app/Contents/Info.plist")" = app.awesomehq.onething ] || fail 'the wrong bundle id'
[ ! -e "$app/Contents/Resources/Server/cli" ] || fail 'the command line is in it (it cannot work in the sandbox)'

keys() { codesign -d --entitlements - --xml "$1" 2>/dev/null | plutil -convert json -o - - | python3 -I -c 'import json,sys; print(" ".join(sorted(k for k in json.load(sys.stdin) if k.startswith("com.apple.security."))).replace("com.apple.security.", ""))'; }
expect() { [ "$(keys "$1")" = "$2" ] || fail "$(basename "$1") has these entitlements: $(keys "$1")"; }
expect "$app" 'app-sandbox application-groups automation.apple-events files.bookmarks.app-scope files.downloads.read-write files.user-selected.read-write network.client network.server temporary-exception.apple-events'
expect "$appex" 'app-sandbox application-groups'
expect "$server" 'app-sandbox cs.allow-jit inherit'

# Every program and library in the bundle: one of those three, and only the system's libraries.
while IFS= read -r -d '' f; do
  case "$(file -b "$f")" in *Mach-O*) ;; *) continue ;; esac
  case "$f" in "$server"|"$appex"/Contents/MacOS/*|"$app"/Contents/MacOS/*) ;; *) fail "an unexpected program: $f" ;; esac
  if otool -L "$f" | tail -n +2 | grep -qvE '^[[:space:]]+(/usr/lib/|/System/|@rpath/)'; then otool -L "$f" >&2; fail "$(basename "$f") needs a library other Macs lack"; fi
done < <(find "$app" -type f -print0)

# The server in the sandbox.
probe="$work/OneThingSandboxCheck.app"
mkdir -p "$probe/Contents/MacOS" "$probe/Contents/Resources"
cp -R "$app/Contents/Resources/Server" "$probe/Contents/Resources/Server"
cat > "$probe/Contents/Info.plist" <<'P'
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
<key>CFBundleIdentifier</key><string>app.awesomehq.onething.sandbox-check</string>
<key>CFBundleExecutable</key><string>check</string><key>CFBundlePackageType</key><string>APPL</string><key>LSUIElement</key><true/>
<key>NSAppTransportSecurity</key><dict><key>NSAllowsLocalNetworking</key><true/></dict>
</dict></plist>
P
swiftc -o "$probe/Contents/MacOS/check" "$repo/build/mac-sandbox-check.swift"
python3 -I - "$repo/apple/Support/OneThing-AppStore.entitlements" "$work/check.entitlements" <<'P'
import plistlib, sys
e = plistlib.load(open(sys.argv[1], 'rb'))
del e['com.apple.security.application-groups']  # the check has no team
plistlib.dump(e, open(sys.argv[2], 'wb'))
P
codesign --force --options runtime --sign - --entitlements "$repo/apple/Support/Server-AppStore.entitlements" "$probe/Contents/Resources/Server/OneThing.Web" 2>/dev/null
codesign --force --options runtime --sign - --entitlements "$work/check.entitlements" "$probe"
"$probe/Contents/MacOS/check" || fail 'the server did not work in the sandbox'
echo 'The Mac App Store build is sandboxed, and its server works in the sandbox.'
