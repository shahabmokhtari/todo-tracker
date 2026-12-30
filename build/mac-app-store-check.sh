#!/usr/bin/env bash
# Checks a Mac App Store build (build/mac-app-store.sh runs it): every program in it is sandboxed with the entitlements
# it needs and no others, nothing depends on Homebrew, and the server really runs in the sandbox: started by a small
# sandboxed app with this app's own entitlements but the App Group, on a port and in a container of its own (never your
# tasks). That app and its copy of the server are signed ad hoc, so what runs there says nothing about a distribution
# signature: that, the App Group and the profiles are only read, not tried (TestFlight tries them).
#   build/mac-app-store-check.sh <OneThing.app> [--store]     --store: fails unless it's signed for the App Store
set -euo pipefail

app=${1%/}
store=${2:-}
[ -z "$store" ] || [ "$store" = --store ] || { echo "Unknown option: $store" >&2; exit 2; }
repo=$(cd "$(dirname "$0")/.." && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
fail() { echo "Not ready for the Mac App Store: $1" >&2; exit 1; }

codesign --verify --deep --strict "$app" || fail 'its signature is broken'
[ "$(/usr/libexec/PlistBuddy -c 'Print :CFBundleIdentifier' "$app/Contents/Info.plist")" = app.awesomehq.onething ] || fail 'the wrong bundle id'
[ ! -e "$app/Contents/Resources/Server/cli" ] || fail 'the command line is in it (it cannot work in the sandbox)'

# What each part may do, value by value; ids, the App Group they share, privacy manifests, and who signed it.
signed=$(python3 -I "$repo/build/mac_app_store_parts.py" "$app" ${store:+"$store"}) || fail 'see above'

# Its programs (the check above lets in no others) need only the system's libraries.
while IFS= read -r -d '' f; do
  case "$(file -b "$f")" in *Mach-O*) ;; *) continue ;; esac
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
echo 'The Mac App Store build is sandboxed. A copy of its server, signed ad hoc and without the App Group, works in the sandbox.'
echo "$signed"
