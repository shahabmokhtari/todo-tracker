#!/usr/bin/env python3
"""Checks the parts of a Mac App Store build (build/mac-app-store-check.sh runs it): the exact entitlements of the app,
its widgets and its server, that app and widgets share one App Group, the ids and versions, what the store reads in
Info.plist, Apple silicon only, no other programs in it, and the privacy manifests (the same as in apple/Support/Privacy).
Says whether it's signed for the App Store (by a certificate Apple issued to the team for that, not only one with the
name) or only ad hoc; signed, its profiles have to grant what it claims. --store: ad hoc is not good enough.
  python3 build/mac_app_store_parts.py <OneThing.app> [--store]
  python3 build/mac_app_store_parts.py --installer <OneThing.pkg> <OneThing.app>
The second checks the installer's signature and that it carries exactly that app. 0: right, 1: wrong, 3: can't tell.
Tests: python3 -m unittest discover -s build -p '*_test.py'
"""
import base64
import datetime
import hashlib
import pathlib
import plistlib
import re
import struct
import subprocess
import sys
import tempfile
import zlib

TEAM = "MB5TRHW2GC"
APP_ID = "app.awesomehq.onething"
WIDGETS_ID = APP_ID + ".widgets"
GROUP = "group." + APP_ID
S = "com.apple.security."
APP = {S + k: True for k in (
    "app-sandbox", "automation.apple-events", "files.bookmarks.app-scope", "files.downloads.read-write",
    "files.user-selected.read-write", "network.client", "network.server")}
APP[S + "temporary-exception.apple-events"] = ["com.apple.Notes"]
WIDGETS = {S + "app-sandbox": True}
SERVER = {S + "app-sandbox": True, S + "inherit": True, S + "cs.allow-jit": True}

# What Apple marks its certificates with: for distribution (Apple Distribution, 3rd Party Mac Developer Application), and
# for installers of the Mac App Store.
DISTRIBUTION = (f'anchor apple generic and certificate leaf[subject.OU] = "{TEAM}" and '
                "(certificate leaf[field.1.2.840.113635.100.6.1.4] or certificate leaf[field.1.2.840.113635.100.6.1.7])")
STORE_INSTALLER = bytes.fromhex("2a864886f76364060108")  # 1.2.840.113635.100.6.1.8
APPLE_ROOT = "B0B1730ECBC7FF4505142C49F1295E6EDA6BCAED7E2C68C5BE91B5A11001F024"  # Apple Root CA, SHA-256
# pkgutil's words for a certificate Apple issued for distribution.
ISSUED_BY_APPLE = ("signed by a developer certificate issued by Apple for distribution", "signed by a certificate trusted by macOS")
# What it may also say of a store installer, but nobody here has seen it do so for a real one: not wrong, and not right.
UNCLEAR = "signed by a developer certificate issued by Apple (Development)"
PROGRAMS = tuple(bytes.fromhex(m) for m in ("cffaedfe", "cefaedfe", "feedfacf", "feedface", "cafebabe", "cafebabf"))  # Mach-O

PRIVACY = pathlib.Path(__file__).resolve().parent.parent / "apple/Support/Privacy"
EVENTS = "NSAppleEventsUsageDescription"


def same(a, b):
    """Equal, and of the same kind (in Python 1 == True)."""
    return type(a) is type(b) and a == b


def info_problems(name, info):
    """What App Store Connect would refuse, or ask about, in the Info.plist of the app or its widgets."""
    found = []
    # Apple silicon only is allowed from macOS 12 on.
    minimum = re.match(r"\d+", str(info.get("LSMinimumSystemVersion")))
    if not minimum or int(minimum[0]) < 12:
        found.append(f"{name}: LSMinimumSystemVersion is {info.get('LSMinimumSystemVersion')!r}, not 12 or later")
    if name == "app":
        if info.get("LSApplicationCategoryType") != "public.app-category.productivity":
            found.append(f"app: LSApplicationCategoryType is {info.get('LSApplicationCategoryType')!r}, not productivity")
        if not str(info.get(EVENTS) or "").strip():
            found.append(f"app: {EVENTS} doesn't say why it uses Apple Notes")
    elif (info.get("NSExtension") or {}).get("NSExtensionPointIdentifier") != "com.apple.widgetkit-extension":
        found.append(f"{name}: NSExtension isn't a widget's")
    for key in info:
        if key.endswith("UsageDescription") and (name, key) != ("app", EVENTS):
            found.append(f"{name}: has {key}, for something it doesn't use")
    return found


def problems(parts, distribution):
    """What is wrong with the parts: {name: {entitlements, info, privacy, archs}} for app, widgets and server."""
    found = []
    group = (TEAM + "." if distribution else "") + GROUP
    for name, bundle_id, expected in (("app", APP_ID, APP), ("widgets", WIDGETS_ID, WIDGETS), ("server", None, SERVER)):
        part, expected = parts[name], dict(expected)
        if bundle_id:
            expected[S + "application-groups"] = [group]
            if distribution:
                expected["com.apple.application-identifier"] = f"{TEAM}.{bundle_id}"
                expected["com.apple.developer.team-identifier"] = TEAM
            for key, value in (("CFBundleIdentifier", bundle_id), ("WidgetAppGroup", group)):
                if part["info"].get(key) != value:
                    found.append(f"{name}: {key} is {part['info'].get(key)!r}, not {value!r}")
            if part["privacy"] != plist(PRIVACY / name.capitalize() / "PrivacyInfo.xcprivacy"):
                found.append(f"{name}: its privacy manifest isn't the one in apple/Support/Privacy")
            found += info_problems(name, part["info"])
        actual = part["entitlements"]
        for key in sorted(expected.keys() | actual.keys()):
            if key not in expected:
                found.append(f"{name}: has the entitlement {key}, which it doesn't need")
            elif not same(actual.get(key), expected[key]):
                found.append(f"{name}: the entitlement {key} is {actual.get(key)!r}, not {expected[key]!r}")
        if part["archs"] != ["arm64"]:
            found.append(f"{name}: built for {' '.join(part['archs']) or 'nothing'}, not arm64")
    for key in ("CFBundleShortVersionString", "CFBundleVersion"):
        app, widgets = (parts[p]["info"].get(key) for p in ("app", "widgets"))
        if not app or app != widgets:
            found.append(f"{key}: the app has {app!r}, its widgets {widgets!r}")
    return found


def run(*args):
    return subprocess.run(args, capture_output=True, check=True)


def plist(path):
    return plistlib.loads(path.read_bytes()) if path.is_file() else None


def read(bundle, code):
    entitlements = run("codesign", "-d", "--entitlements", "-", "--xml", str(bundle)).stdout.rstrip(b"\0")
    return {
        "entitlements": plistlib.loads(entitlements) if entitlements else {},
        "info": plist(bundle / "Contents/Info.plist") or {},
        "privacy": plist(bundle / "Contents/Resources/PrivacyInfo.xcprivacy"),
        "archs": run("lipo", "-archs", str(code)).stdout.decode().split(),
    }


def signed_for_distribution(details):
    """Whether what codesign -dvv says is Apple's distribution signature by our team."""
    return bool(re.search(r"^Authority=(Apple Distribution|3rd Party Mac Developer Application): ", details, re.M)) and f"TeamIdentifier={TEAM}" in details.splitlines()


def distribution_verified(path):
    """Whether the signature holds, and Apple issued its certificate to the team for distribution (not only by its name)."""
    return subprocess.run(["codesign", "--verify", "--strict", f"-R={DISTRIBUTION}", str(path)], capture_output=True).returncode == 0


def signer(details, verified):
    """Who signed a part: "store" (the team, for distribution), "ad hoc" (nobody), or "other"."""
    if signed_for_distribution(details):
        return "store" if verified else "other"
    return "ad hoc" if "Signature=adhoc" in details.splitlines() else "other"


def program_problems(app, own):
    """The programs in the app: the ones it should have, and no others."""
    found = [f"no program at {p.relative_to(app)}" for p in own if not p.is_file()]
    for path in sorted(app.rglob("*")):
        if path.is_file() and not path.is_symlink() and path not in own:
            with path.open("rb") as f:
                start = f.read(4)
            if start in PROGRAMS or start[:2] == b"#!":
                found.append(f"an unexpected program: {path.relative_to(app)}")
    return found


def granted(claimed, grant):
    """Whether a profile's grant covers what is claimed (in a list, "TEAM.*" is anything of the team's)."""
    if isinstance(claimed, list):
        return isinstance(grant, list) and all(any(c == g or (g == f"{TEAM}.*" and c.startswith(f"{TEAM}.")) for g in grant) for c in claimed)
    return same(claimed, grant)


def profile_problems(name, profile, claimed, bundle_id, certificate, now):
    """What is wrong with the provisioning profile inside a signed part (claimed: the entitlements it's signed with;
    certificate: the one it was signed with)."""
    if not profile:
        return [f"{name}: no provisioning profile"]
    entitlements = profile.get("Entitlements", {})
    checks = (
        (profile.get("TeamIdentifier") == [TEAM], "is another team's"),
        ("OSX" in profile.get("Platform", []), "isn't for the Mac"),
        (profile.get("ExpirationDate", now) > now, "has expired"),
        ("ProvisionedDevices" not in profile, "is for development (it names devices)"),
        (not profile.get("ProvisionsAllDevices"), "is for Developer ID, not the App Store"),
        (certificate in profile.get("DeveloperCertificates", []), "doesn't have the certificate it was signed with"),
        (not entitlements.get(S + "get-task-allow"), "allows debugging"),
        (entitlements.get("com.apple.application-identifier") == f"{TEAM}.{bundle_id}", f"isn't for {bundle_id}"),
    )
    found = [f"{name}: its provisioning profile {what}" for ok, what in checks if not ok]
    # The sandbox's own entitlements are anyone's; these are only the team's when its profile says so.
    for key, value in sorted(claimed.items()):
        if (key.startswith("com.apple.developer.") or key == S + "application-groups") and not granted(value, entitlements.get(key)):
            found.append(f"{name}: its provisioning profile doesn't grant {key} {value!r} (it has {entitlements.get(key)!r})")
    return found


def signed_profile(name, bundle, bundle_id, claimed):
    path = bundle / "Contents/embedded.provisionprofile"
    profile = plistlib.loads(run("security", "cms", "-D", "-i", str(path)).stdout) if path.is_file() else None
    with tempfile.TemporaryDirectory() as folder:
        run("codesign", "-d", f"--extract-certificates={folder}/c", str(bundle))
        certificate = pathlib.Path(folder, "c0").read_bytes()
    # A plist's dates are UTC, without saying so.
    return profile_problems(name, profile, claimed, bundle_id, certificate, datetime.datetime.now(datetime.timezone.utc).replace(tzinfo=None))


def der(data):
    """The values (tag, content) one after the other in DER; ValueError when it isn't that."""
    found, at = [], 0
    while at < len(data):
        if len(data) < at + 2 or data[at] & 0x1F == 0x1F:
            raise ValueError("not DER")
        tag, size, at = data[at], data[at + 1], at + 2
        if size & 0x80:
            count = size & 0x7F
            if not 1 <= count <= 4 or len(data) < at + count:
                raise ValueError("not DER")
            size, at = int.from_bytes(data[at:at + count], "big"), at + count
        if len(data) < at + size:
            raise ValueError("cut short")
        found.append((tag, data[at:at + size]))
        at += size
    return found


def certificate_extensions(certificate):
    """The ids of an X.509 certificate's extensions (as DER has them), from where they belong in it; none if it isn't one."""
    try:
        (outer, content), = der(certificate)
        body, algorithm, signature = der(content)
        if (outer, body[0], algorithm[0], signature[0]) != (0x30, 0x30, 0x30, 0x03):
            return set()
        (listed, extensions), = der(dict(der(body[1]))[0xA3])
        if listed != 0x30:
            return set()
        ids = [der(extension)[0] for tag, extension in der(extensions) if tag == 0x30]
        return {value for tag, value in ids if tag == 0x06}
    except (ValueError, KeyError, IndexError):
        return set()


def installer_unclear(details):
    """Whether pkgutil's words leave open if this is a certificate for distribution."""
    status = re.search(r"^\s*Status: (.+)$", details, re.M)
    return bool(status) and status[1].strip() == UNCLEAR


def installer_problems(code, details, certificate):
    """What is wrong with an installer's signature: pkgutil --check-signature's exit code and words, and the certificate in
    the package itself."""
    found = [] if code == 0 else [f"pkgutil refused its signature (exit code {code})"]
    status = re.search(r"^\s*Status: (.+)$", details, re.M)
    if not status or status[1].strip() not in (*ISSUED_BY_APPLE, UNCLEAR):
        found.append(f"its status is {status[1].strip() if status else 'unknown'!r}")
    chain = re.findall(r"^\s*\d+\. (.+)$", details, re.M)
    prints = ["".join(p.split()).upper() for p in re.findall(r"SHA256 Fingerprint:((?:\s+[0-9A-Fa-f]{2}\b)+)", details)]
    if not chain or not re.fullmatch(rf"3rd Party Mac Developer Installer: .*\({TEAM}\)", chain[0].strip()):
        found.append(f"it's signed by {chain[0].strip() if chain else 'nobody'!r}, not by the team's 3rd Party Mac Developer Installer")
    if not prints or len(prints) != len(chain) or prints[-1] != APPLE_ROOT:
        found.append("its certificate doesn't lead to Apple's root")
    if not certificate or STORE_INSTALLER not in certificate_extensions(certificate):
        found.append("its certificate isn't one Apple issues for installers of the Mac App Store")
    elif not prints or hashlib.sha256(certificate).hexdigest().upper() != prints[0]:
        found.append("the certificate in it isn't the one pkgutil checked")
    return found


def installer_certificate(path):
    """The certificate a package (a xar archive) says it was signed with, or None."""
    try:
        with open(path, "rb") as f:
            magic, size, _, packed, _, _ = struct.unpack(">4sHHQQI", f.read(28))
            if magic != b"xar!" or packed > 64 * 1024 * 1024:
                return None
            f.seek(size)
            toc = zlib.decompress(f.read(packed)).decode()
        first = re.search(r"<X509Certificate>([^<]+)</X509Certificate>", toc)
        return base64.b64decode(first[1]) if first else None
    except (struct.error, zlib.error, ValueError):
        return None


def contents(folder):
    """Everything in a folder: {path: what it is}, to compare two."""
    found = {}
    for path in folder.rglob("*"):
        if path.is_symlink():
            what = ("link", str(path.readlink()))
        elif path.is_dir():
            what = ("folder",)
        else:
            what = ("file", bool(path.stat().st_mode & 0o111), hashlib.sha256(path.read_bytes()).hexdigest())
        found[str(path.relative_to(folder))] = what
    return found


def payload_problems(expanded, app):
    """What an unpacked installer (pkgutil --expand-full) carries besides exactly this app."""
    if not app.is_dir():
        return [f"there is no {app} to compare it with"]
    payloads = [p for p in expanded.rglob("Payload") if p.is_dir() and not any(part.endswith(".app") for part in p.relative_to(expanded).parts)]
    items = [item for p in payloads for item in p.iterdir()]
    # productbuild --component leaves the app at the payload's root, or under where it's installed.
    if len(items) == 1 and items[0].name == "Applications" and items[0].is_dir() and not items[0].is_symlink():
        items = list(items[0].iterdir())
    if len(payloads) != 1 or [i.name for i in items] != [app.name] or items[0].is_symlink():
        return [f"it installs {sorted(i.name for i in items)}, not only {app.name}"]
    found = [f"it runs scripts when it's installed: {p.relative_to(expanded)}" for p in expanded.rglob("Scripts") if payloads[0] not in p.parents]
    inside, checked = contents(items[0]), contents(app)
    different = sorted(p for p in inside.keys() | checked.keys() if inside.get(p) != checked.get(p))
    if different:
        found.append(f"the app in it isn't the one that was checked: {', '.join(different[:5])}{' …' if len(different) > 5 else ''}")
    return found


def installer(package, app):
    answer = subprocess.run(["pkgutil", "--check-signature", package], capture_output=True)
    details = answer.stdout.decode()
    found = installer_problems(answer.returncode, details, installer_certificate(package))
    if not found:
        with tempfile.TemporaryDirectory() as folder:
            expanded = pathlib.Path(folder, "expanded")
            unpacked = subprocess.run(["pkgutil", "--expand-full", package, str(expanded)], capture_output=True)
            found = payload_problems(expanded, pathlib.Path(app)) if unpacked.returncode == 0 else ["it can't be unpacked to look at the app in it"]
    if found:
        print("The installer isn't right for the App Store:\n" + "\n".join(found), file=sys.stderr)
        return 1
    if installer_unclear(details):
        print(f"Can't tell whether the installer is signed for the App Store: pkgutil says it's {UNCLEAR!r}. Its certificate is of the "
              "right kind and it carries the app that was checked; only Apple's validation can settle it.", file=sys.stderr)
        return 3
    print("The installer is signed by the team for the App Store and carries the app that was checked. Apple's own validation is still to be done.")
    return 0


def main(app, *options):
    if app == "--installer":
        if len(options) != 2:
            print("Say which installer, and which app it should carry.", file=sys.stderr)
            return 2
        return installer(*options)
    app = pathlib.Path(app)
    widgets = app / "Contents/PlugIns/OneThingWidgets.appex"
    server = app / "Contents/Resources/Server/OneThing.Web"
    signers = {signer(run("codesign", "-dvv", str(p)).stderr.decode(), distribution_verified(p)) for p in (app, widgets, server)}
    found = [] if len(signers) == 1 else ["the app, its widgets and its server aren't all signed the same way"]
    if "other" in signers:
        found.append("signed, but not with a distribution certificate Apple issued to the team")
    store = signers == {"store"}
    code = {p: p / "Contents/MacOS" / str((plist(p / "Contents/Info.plist") or {}).get("CFBundleExecutable")) for p in (app, widgets)}
    found += program_problems(app, [code[app], code[widgets], server])
    parts = {"app": read(app, code[app]), "widgets": read(widgets, code[widgets]), "server": read(server, server)}
    found += problems(parts, store)
    if store:
        found += signed_profile("app", app, APP_ID, parts["app"]["entitlements"]) + signed_profile("widgets", widgets, WIDGETS_ID, parts["widgets"]["entitlements"])
    elif "--store" in options:
        found.append("not signed for the App Store")
    if found:
        print("\n".join(found), file=sys.stderr)
        return 1
    if store:
        print("Signed for the App Store by the team, with entitlements its profiles grant. Apple's own validation is still to be done.")
    else:
        print("Signed ad hoc: only to try on this Mac, not for App Store Connect.")
    return 0


if __name__ == "__main__":
    sys.exit(main(*sys.argv[1:]))
