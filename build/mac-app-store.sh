#!/usr/bin/env bash
# Builds the Mac App Store app (configuration AppStore: sandboxed, the server inside, no command line) and checks it:
#   build/mac-app-store.sh <out folder>
# Without more it's signed ad hoc: OneThing.app to try on this Mac, nothing for Apple. For App Store Connect, set
#   MAC_APP_IDENTITY         "Apple Distribution: …" (name or SHA-1, in the keychain)
#   MAC_INSTALLER_IDENTITY   "3rd Party Mac Developer Installer: …"
#   MAC_APP_PROFILE          the Mac App Store profile (.provisionprofile) for app.awesomehq.onething
#   MAC_WIDGETS_PROFILE      the one for app.awesomehq.onething.widgets
#   ONETHING_BUILD           the build number (each upload needs a higher one)
# and it makes OneThing.pkg as well. It never uploads. Needs Xcode, xcodegen and the .NET SDK.
set -euo pipefail

[ $# -eq 1 ] || { echo 'Usage: build/mac-app-store.sh <out folder>' >&2; exit 2; }
repo=$(cd "$(dirname "$0")/.." && pwd)
mkdir -p "$1"; out=$(cd "$1" && pwd)
team=MB5TRHW2GC
identity=${MAC_APP_IDENTITY:--}
if [ "$identity" != - ]; then
  for name in MAC_INSTALLER_IDENTITY MAC_APP_PROFILE MAC_WIDGETS_PROFILE ONETHING_BUILD; do
    [ -n "${!name:-}" ] || { echo "Signing for the App Store needs $name." >&2; exit 1; }
  done
fi
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

. "$repo/build/apple-project.sh"
generate_apple_project "$repo/apple" "$work"
(cd "$repo/apple" && xcodebuild -project OneThing.xcodeproj -scheme OneThing-macOS -destination 'generic/platform=macOS' \
  -configuration AppStore -derivedDataPath "$work/dd" CODE_SIGNING_ALLOWED=NO \
  ARCHS=arm64 CURRENT_PROJECT_VERSION="${ONETHING_BUILD:-1}" build -quiet) &
xcode=$!
# Microsoft's runtime by its version: Homebrew's .NET links its own to Homebrew's libraries, which no other Mac has.
runtime=${ONETHING_DOTNET_RUNTIME:-10.0.16}
dotnet publish "$repo/src/OneThing.Web" --configuration Release --runtime osx-arm64 --self-contained \
  -p:PublishSingleFile=true -p:RuntimeFrameworkVersion="$runtime" -p:DebugType=none --output "$work/server" --nologo -v q
wait "$xcode"

rm -rf "$out/OneThing.app"
app="$out/OneThing.app"
ditto "$work/dd/Build/Products/AppStore/OneThing.app" "$app"
server="$app/Contents/Resources/Server/OneThing.Web"
appex="$app/Contents/PlugIns/OneThingWidgets.appex"
mkdir -p "$(dirname "$server")"
cp -R "$work/server/." "$(dirname "$server")/"
rm -f "$(dirname "$server")/"*.pdb

# Signed inside out, each part with its own entitlements. A real signature also names the app and the team.
prefix=""; stamp=--timestamp=none
if [ "$identity" != - ]; then
  prefix="$team."; stamp=--timestamp
  cp "$MAC_APP_PROFILE" "$app/Contents/embedded.provisionprofile"
  cp "$MAC_WIDGETS_PROFILE" "$appex/Contents/embedded.provisionprofile"
fi
for plist in "$app/Contents/Info.plist" "$appex/Contents/Info.plist"; do
  /usr/libexec/PlistBuddy -c "Set :WidgetAppGroup ${prefix}group.app.awesomehq.onething" "$plist"
done
entitlements() { # file, bundle id
  sed "s|\$(TeamIdentifierPrefix)|$prefix|g" "$repo/apple/Support/$1" > "$work/$1"
  if [ -n "$prefix" ]; then
    /usr/libexec/PlistBuddy -c "Add :com.apple.application-identifier string $team.$2" \
      -c "Add :com.apple.developer.team-identifier string $team" "$work/$1"
  fi
  echo "$work/$1"
}
sign() { codesign --force --options runtime "$stamp" --sign "$identity" "$@"; }
xattr -cr "$app"
sign --identifier app.awesomehq.onething.server --entitlements "$repo/apple/Support/Server-AppStore.entitlements" "$server"
sign --entitlements "$(entitlements Widgets-AppStore.entitlements app.awesomehq.onething.widgets)" "$appex"
sign --entitlements "$(entitlements OneThing-AppStore.entitlements app.awesomehq.onething)" "$app"

store=(); [ "$identity" = - ] || store=(--store)
"$repo/build/mac-app-store-check.sh" "$app" ${store[@]+"${store[@]}"}

if [ "$identity" != - ]; then
  productbuild --component "$app" /Applications --sign "$MAC_INSTALLER_IDENTITY" "$out/OneThing.pkg"
  python3 -I "$repo/build/mac_app_store_parts.py" --installer "$out/OneThing.pkg" "$app"
  echo "For App Store Connect (not uploaded): $out/OneThing.pkg"
fi
echo "Built $app"
