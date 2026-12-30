"""What build/mac_app_store_parts.py lets through and stops (made-up parts, and the entitlements files in apple/Support)."""
import copy
import datetime
import hashlib
import io
import struct
import tempfile
import zlib
import base64
import contextlib
import pathlib
import plistlib
import unittest
from unittest import mock

import mac_app_store_parts as check

SUPPORT = pathlib.Path(__file__).parent.parent / "apple/Support"


def parts(distribution=False):
    prefix = check.TEAM + "." if distribution else ""

    def part(name, bundle_id, manifest):
        text = (SUPPORT / f"{name}-AppStore.entitlements").read_text().replace("$(TeamIdentifierPrefix)", prefix)
        entitlements = plistlib.loads(text.encode())
        if distribution and bundle_id:
            entitlements["com.apple.application-identifier"] = f"{check.TEAM}.{bundle_id}"
            entitlements["com.apple.developer.team-identifier"] = check.TEAM
        info = {"CFBundleIdentifier": bundle_id, "WidgetAppGroup": prefix + check.GROUP, "CFBundleShortVersionString": "2.0.0", "CFBundleVersion": "1", "LSMinimumSystemVersion": "14.0"}
        if name == "OneThing":
            info |= {"LSApplicationCategoryType": "public.app-category.productivity", "NSAppleEventsUsageDescription": "Why."}
        else:
            info["NSExtension"] = {"NSExtensionPointIdentifier": "com.apple.widgetkit-extension"}
        privacy = plistlib.loads((SUPPORT / f"Privacy/{manifest}/PrivacyInfo.xcprivacy").read_bytes()) if manifest else None
        return {"entitlements": entitlements, "info": info if bundle_id else {}, "privacy": privacy, "archs": ["arm64"]}

    return {"app": part("OneThing", check.APP_ID, "App"), "widgets": part("Widgets", check.WIDGETS_ID, "Widgets"), "server": part("Server", None, None)}


class Parts(unittest.TestCase):
    def test_what_the_repository_signs_with_is_right(self):
        self.assertEqual(check.problems(parts(), False), [])
        self.assertEqual(check.problems(parts(True), True), [])

    def test_a_wrong_value_is_found_not_only_a_wrong_name(self):
        for name, key, value in (
            ("app", "app-sandbox", False), ("app", "app-sandbox", 1), ("server", "inherit", False),
            ("app", "temporary-exception.apple-events", ["com.apple.Notes", "com.apple.finder"]),
            ("widgets", "application-groups", ["group.someone.else"]), ("app", "get-task-allow", True)):
            with self.subTest(name=name, key=key, value=value):
                p = parts()
                p[name]["entitlements"][check.S + key] = value
                found = check.problems(p, False)
                self.assertEqual(len(found), 1, found)
                self.assertIn(key, found[0])

    def test_a_missing_entitlement_is_found(self):
        p = parts()
        del p["widgets"]["entitlements"][check.S + "app-sandbox"]
        self.assertEqual(len(check.problems(p, False)), 1)

    def test_ids_groups_versions_manifests_and_processors(self):
        for name, field, key, value in (
            ("widgets", "info", "CFBundleIdentifier", "com.onething.macos.widgets"), ("app", "info", "WidgetAppGroup", ""),
            ("widgets", "info", "CFBundleVersion", "2"), ("app", "privacy", "NSPrivacyTracking", True)):
            with self.subTest(key=key):
                p = copy.deepcopy(parts())
                p[name][field][key] = value
                self.assertEqual(len(check.problems(p, False)), 1)
        for field, value in (("privacy", None), ("archs", ["x86_64", "arm64"])):
            p = parts()
            p["widgets"][field] = value
            self.assertEqual(len(check.problems(p, False)), 1)

    def test_an_ad_hoc_build_is_not_taken_for_a_signed_one(self):
        self.assertTrue(check.problems(parts(), True))

    def test_a_privacy_manifest_that_says_something_else_is_found(self):
        for name in ("app", "widgets"):
            p = parts()
            p[name]["privacy"]["NSPrivacyAccessedAPITypes"] = []
            self.assertEqual(len(check.problems(p, False)), 1, name)
        p = parts()
        p["app"]["privacy"]["NSPrivacyCollectedDataTypes"].pop()
        self.assertEqual(len(check.problems(p, False)), 1)

    def test_what_the_store_reads_in_info_plist(self):
        for name, key, value in (
            ("app", "LSApplicationCategoryType", None), ("app", "NSAppleEventsUsageDescription", " "), ("app", "LSMinimumSystemVersion", "11.0"),
            ("widgets", "LSMinimumSystemVersion", None), ("widgets", "NSExtension", {"NSExtensionPointIdentifier": "com.apple.share-services"}),
            ("app", "NSCameraUsageDescription", "Why?")):
            with self.subTest(key=key):
                p = parts()
                p[name]["info"][key] = value
                found = check.problems(p, False)
                self.assertEqual(len(found), 1, found)
                self.assertIn(key, found[0])


NOW = datetime.datetime(2027, 1, 1)
CLAIMED = parts(True)["app"]["entitlements"]
STORE_INSTALLER = bytes.fromhex("2a864886f76364060108")
APPLE_ROOT = "B0B1730ECBC7FF4505142C49F1295E6EDA6BCAED7E2C68C5BE91B5A11001F024"


def tlv(tag, *content):
    content = b"".join(content)
    size = bytes([len(content)]) if len(content) < 128 else b"\x82" + len(content).to_bytes(2, "big")
    return bytes([tag]) + size + content


def certificate(*extensions, subject=b"made up", padding=b""):
    """A made-up certificate with these extensions: the right shape, signed by nobody."""
    algorithm = tlv(0x30, tlv(0x06, b"\x2a\x03"))
    listed = tlv(0xA3, tlv(0x30, *(tlv(0x30, tlv(0x06, e), tlv(0x01, b"\xff"), tlv(0x04, b"\x05\x00")) for e in extensions)))
    body = tlv(0x30, tlv(0xA0, tlv(0x02, b"\x02")), tlv(0x02, b"\x01"), algorithm, tlv(0x30, tlv(0x0C, subject)), tlv(0x30), tlv(0x30, tlv(0x0C, padding)), tlv(0x30, algorithm), listed)
    return tlv(0x30, body, algorithm, tlv(0x03, b"\x00" * 9))


LEAF = certificate(b"\x55\x1d\x0f", STORE_INSTALLER)


def said(status="signed by a developer certificate issued by Apple for distribution", name=f"3rd Party Mac Developer Installer: Awesome HQ LLC ({check.TEAM})", leaf=LEAF, root=APPLE_ROOT):
    """What pkgutil --check-signature prints."""
    def pairs(hexes):
        return "           " + " ".join(hexes[i:i + 2] for i in range(0, 48, 2)) + "\n           " + " ".join(hexes[i:i + 2] for i in range(48, 64, 2))
    chain = ((name, hashlib.sha256(leaf).hexdigest().upper()), ("Apple Worldwide Developer Relations Certification Authority", "AB" * 32), ("Apple Root CA", root))
    return f'Package "OneThing.pkg":\n   Status: {status}\n   Certificate Chain:\n' + "".join(
        f"    {n}. {who}\n       Expires: 2030-01-01 00:00:00 +0000\n       SHA256 Fingerprint:\n{pairs(print_)}\n       {'-' * 72}\n" for n, (who, print_) in enumerate(chain, 1))


def package(folder, *certificates):
    """A package file with only a table of contents that names these certificates."""
    names = "".join(f"<X509Certificate>{base64.b64encode(c).decode()}</X509Certificate>" for c in certificates)
    toc = f'<?xml version="1.0"?><xar><toc><signature style="RSA"><KeyInfo xmlns="http://www.w3.org/2000/09/xmldsig#"><X509Data>{names}</X509Data></KeyInfo></signature></toc></xar>'.encode()
    path = pathlib.Path(folder, "made-up.pkg")
    packed = zlib.compress(toc)
    path.write_bytes(struct.pack(">4sHHQQI", b"xar!", 28, 1, len(packed), len(toc), 1) + packed)
    return path


def made_up_app(app):
    (app / "Contents/MacOS").mkdir(parents=True)
    (app / "Contents/Info.plist").write_bytes(b"info")
    (app / "Contents/MacOS/OneThing").write_bytes(b"program")
    (app / "Contents/MacOS/OneThing").chmod(0o755)
    (app / "Contents/link").symlink_to("Info.plist")
    return app


def profile(**changes):
    entitlements = {"com.apple.application-identifier": f"{check.TEAM}.{check.APP_ID}", "com.apple.developer.team-identifier": check.TEAM,
                    "com.apple.security.application-groups": [check.GROUP, f"{check.TEAM}.*"]}
    return {"TeamIdentifier": [check.TEAM], "Platform": ["OSX"], "ExpirationDate": datetime.datetime(2027, 6, 1), "DeveloperCertificates": [b"ours"], "Entitlements": entitlements} | changes


class Signing(unittest.TestCase):
    def test_a_store_profile_for_this_app_is_right(self):
        self.assertEqual(check.profile_problems("app", profile(), CLAIMED, check.APP_ID, b"ours", NOW), [])

    def test_any_other_profile_is_found(self):
        own = profile()["Entitlements"]
        for what, p in (
            ("missing", None), ("another team", profile(TeamIdentifier=["OTHERTEAM1"])), ("another platform", profile(Platform=["iOS"])),
            ("expired", profile(ExpirationDate=datetime.datetime(2026, 12, 31))), ("development", profile(ProvisionedDevices=["x"])),
            ("Developer ID", profile(ProvisionsAllDevices=True)), ("another certificate", profile(DeveloperCertificates=[b"theirs"])),
            ("debugging", profile(Entitlements=own | {"com.apple.security.get-task-allow": True})),
            ("another app", profile(Entitlements=own | {"com.apple.application-identifier": f"{check.TEAM}.{check.WIDGETS_ID}"})),
            ("any app", profile(Entitlements=own | {"com.apple.application-identifier": f"{check.TEAM}.*"}))):
            with self.subTest(what):
                self.assertEqual(len(check.profile_problems("app", p, CLAIMED, check.APP_ID, b"ours", NOW)), 1)

    def test_a_profile_has_to_grant_what_the_part_claims(self):
        own, groups, team = profile()["Entitlements"], check.S + "application-groups", "com.apple.developer.team-identifier"
        without = {k: v for k, v in own.items() if k != groups}
        for what, entitlements, claimed, missing in (
            ("no groups at all", without, CLAIMED, groups), ("another group", own | {groups: ["group.someone.else"]}, CLAIMED, groups),
            ("any group of another team", own | {groups: ["OTHERTEAM1.*"]}, CLAIMED, groups),
            ("the group without the team", own | {groups: [check.GROUP]}, CLAIMED, groups),
            ("another team", own | {team: "OTHERTEAM1"}, CLAIMED, team), ("no team", {k: v for k, v in own.items() if k != team}, CLAIMED, team),
            ("more than it grants", own, CLAIMED | {"com.apple.developer.icloud-services": ["CloudKit"]}, "icloud-services")):
            with self.subTest(what):
                found = check.profile_problems("app", profile(Entitlements=entitlements), claimed, check.APP_ID, b"ours", NOW)
                self.assertEqual(len(found), 1, found)
                self.assertIn(missing, found[0])
        exact = own | {groups: [f"{check.TEAM}.{check.GROUP}"]}
        self.assertEqual(check.profile_problems("app", profile(Entitlements=exact), CLAIMED, check.APP_ID, b"ours", NOW), [])

    def test_only_the_teams_installer_signature_counts(self):
        for status in check.ISSUED_BY_APPLE:
            self.assertEqual(check.installer_problems(0, said(status=status), LEAF), [])
            self.assertFalse(check.installer_unclear(said(status=status)))
        self.assertTrue(check.installer_unclear(said(status=check.UNCLEAR)))
        name = f"3rd Party Mac Developer Installer: Awesome HQ LLC ({check.TEAM})"
        for what, code, text, leaf in (
            ("refused by pkgutil, whatever it prints", 1, said(), LEAF), ("nothing", 0, "", LEAF),
            ("not signed", 1, "   Status: no signature\n", None),
            ("not trusted", 0, said(status="signed by untrusted certificate"), LEAF),
            ("expired", 0, said(status="signed by a certificate that has since expired"), LEAF),
            ("trusted only on this Mac", 0, said(status="signed by a certificate trusted for current user"), LEAF),
            ("another team", 0, said(name=name.replace(check.TEAM, "OTHERTEAM1")), LEAF),
            ("Developer ID", 0, said(name=name.replace("3rd Party Mac Developer Installer", "Developer ID Installer")), LEAF),
            ("a certificate that only has the name", 0, said(leaf=b"made up"), b"made up"),
            ("the store's mark somewhere else in it", 0, said(leaf=certificate(subject=tlv(0x06, STORE_INSTALLER))), certificate(subject=tlv(0x06, STORE_INSTALLER))),
            ("the store's mark after a certificate", 0, said(leaf=certificate() + tlv(0x06, STORE_INSTALLER)), certificate() + tlv(0x06, STORE_INSTALLER)),
            ("another certificate than the one checked", 0, said(), certificate(STORE_INSTALLER)), ("no certificate", 0, said(), None),
            ("another root", 0, said(root="CD" * 32), LEAF)):
            with self.subTest(what):
                self.assertNotEqual(check.installer_problems(code, text, leaf), [])

    def test_the_installers_certificate_is_read_from_the_package(self):
        with tempfile.TemporaryDirectory() as folder:
            self.assertEqual(check.installer_certificate(package(folder, LEAF, b"apple's")), LEAF)
            self.assertIsNone(check.installer_certificate(package(folder)))
            for damaged in (b"", b"xar!", b"PK\3\4 something else entirely, long enough to have a header"):
                pathlib.Path(folder, "x.pkg").write_bytes(damaged)
                self.assertIsNone(check.installer_certificate(pathlib.Path(folder, "x.pkg")))

    def test_a_certificate_that_is_cut_short_or_odd_has_no_extensions(self):
        self.assertEqual(check.certificate_extensions(LEAF), {b"\x55\x1d\x0f", STORE_INSTALLER})
        self.assertEqual(check.certificate_extensions(certificate(STORE_INSTALLER, padding=b"x" * 300)), {STORE_INSTALLER})
        for odd in [LEAF[:n] for n in range(len(LEAF))] + [LEAF + b"!", b"\x30\x80\x00\x00", b"\x30\x85" + b"\x01" * 5]:
            self.assertEqual(check.certificate_extensions(odd), set())

    def test_what_the_installer_check_answers(self):
        def run(code, status, unpack, change):
            with tempfile.TemporaryDirectory() as folder:
                app = made_up_app(pathlib.Path(folder, "OneThing.app"))

                def answer(args, **_):
                    if args[1] == "--check-signature":
                        return mock.Mock(returncode=code, stdout=said(status=status).encode())
                    change(made_up_app(pathlib.Path(args[3], "OneThing.pkg/Payload/OneThing.app")))
                    return mock.Mock(returncode=unpack)
                with mock.patch.object(check.subprocess, "run", side_effect=answer), \
                        contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(io.StringIO()):
                    return check.main("--installer", str(package(folder, LEAF)), str(app))
        good, same = check.ISSUED_BY_APPLE[0], lambda app: None
        for what, expected, args in (
            ("right", 0, (0, good, 0, same)), ("refused by pkgutil", 1, (1, good, 0, same)), ("can't be unpacked", 1, (0, good, 1, same)),
            ("pkgutil's words leave it open", 3, (0, check.UNCLEAR, 0, same)),
            ("open, and another app in it", 1, (0, check.UNCLEAR, 0, lambda app: (app / "Contents/MacOS/OneThing").write_bytes(b"other")))):
            with self.subTest(what):
                self.assertEqual(run(*args), expected)
        with contextlib.redirect_stderr(io.StringIO()):
            self.assertEqual(check.main("--installer", "only.pkg"), 2)

    def test_the_installer_carries_exactly_the_app_that_was_checked(self):
        inside = "OneThing.pkg/Payload/OneThing.app"
        for what, change, right in (
            ("the same", lambda e: None, True),
            ("under Applications", lambda e: ((e / "OneThing.pkg/Payload/Applications").mkdir(), (e / inside).rename(e / "OneThing.pkg/Payload/Applications/OneThing.app")), True),
            ("a changed file", lambda e: (e / inside / "Contents/MacOS/OneThing").write_bytes(b"other"), False),
            ("a file more", lambda e: (e / inside / "Contents/more").write_bytes(b""), False),
            ("a file less", lambda e: (e / inside / "Contents/Info.plist").unlink(), False),
            ("not a program any more", lambda e: (e / inside / "Contents/MacOS/OneThing").chmod(0o644), False),
            ("a link elsewhere", lambda e: ((e / inside / "Contents/link").unlink(), (e / inside / "Contents/link").symlink_to("/etc")), False),
            ("something beside it", lambda e: (e / "OneThing.pkg/Payload/Other.app").mkdir(), False),
            ("a second package", lambda e: (e / "Other.pkg/Payload").mkdir(parents=True), False),
            ("scripts", lambda e: (e / "OneThing.pkg/Scripts").mkdir(), False)):
            with self.subTest(what), tempfile.TemporaryDirectory() as folder:
                app = made_up_app(pathlib.Path(folder, "OneThing.app"))
                expanded = pathlib.Path(folder, "expanded")
                made_up_app(expanded / inside)
                change(expanded)
                self.assertEqual(check.payload_problems(expanded, app) == [], right)

    def test_who_signed_a_part(self):
        team = f"TeamIdentifier={check.TEAM}\n"
        ours = f"Authority=Apple Distribution: Awesome HQ LLC ({check.TEAM})\n" + team
        for text, verified, kind in (
            ("Signature=adhoc\nTeamIdentifier=not set\n", False, "ad hoc"), (ours, True, "store"),
            # The name alone is no proof: anyone can make a certificate that is called that.
            (ours, False, "other"), ("Authority=Apple Development: A (X)\n" + team, True, "other"),
            (f"Authority=Developer ID Application: Awesome HQ LLC ({check.TEAM})\n" + team, True, "other"), ("", False, "other")):
            with self.subTest(text=text, verified=verified):
                self.assertEqual(check.signer(text, verified), kind)

    def test_a_part_signed_some_other_way_is_never_called_ad_hoc_or_ready(self):
        details = mock.Mock(stderr=f"Authority=Apple Development: A (X)\nTeamIdentifier={check.TEAM}\n".encode(), returncode=0)
        for args in (["x.app"], ["x.app", "--store"]):
            errors = io.StringIO()
            with mock.patch.object(check, "run", return_value=details), mock.patch.object(check, "read"), mock.patch.object(check, "problems", return_value=[]), \
                    mock.patch.object(check, "program_problems", return_value=[]), mock.patch.object(check, "distribution_verified", return_value=False), \
                    contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(errors):
                self.assertEqual(check.main(*args), 1, args)
            self.assertIn("distribution", errors.getvalue())

    def test_only_the_three_programs_are_in_it(self):
        def made(folder, *more):
            app = pathlib.Path(folder, "OneThing.app")
            own = ("Contents/MacOS/OneThing", "Contents/PlugIns/OneThingWidgets.appex/Contents/MacOS/OneThingWidgets", "Contents/Resources/Server/OneThing.Web")
            for name, start in [(n, b"\xcf\xfa\xed\xfe") for n in own] + list(more):
                path = app / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_bytes(start + b"\0" * 16)
            (app / "Contents/Resources/readme.txt").write_text("words")
            return app, [app / n for n in own]
        with tempfile.TemporaryDirectory() as folder:
            self.assertEqual(check.program_problems(*made(folder)), [])
        for name, start in (
            ("Contents/MacOS/helper", b"\xcf\xfa\xed\xfe"), ("Contents/PlugIns/OneThingWidgets.appex/Contents/MacOS/helper", b"\xca\xfe\xba\xbe"),
            ("Contents/Resources/Server/cli/ot", b"\xcf\xfa\xed\xfe"), ("Contents/Resources/install", b"#!/bin/sh\n"), ("Contents/Frameworks/x.dylib", b"\xfe\xed\xfa\xcf")):
            with self.subTest(name), tempfile.TemporaryDirectory() as folder:
                found = check.program_problems(*made(folder, (name, start)))
                self.assertEqual(len(found), 1, found)
                self.assertIn(name, found[0])
        with tempfile.TemporaryDirectory() as folder:
            app, own = made(folder)
            own[2].unlink()
            self.assertEqual(len(check.program_problems(app, own)), 1)

    def test_an_ad_hoc_build_fails_when_one_for_the_store_was_asked_for(self):
        ad_hoc = mock.Mock(stderr=b"Signature=adhoc\nTeamIdentifier=not set\n", returncode=0)
        for args, code in ((["x.app"], 0), (["x.app", "--store"], 1)):
            with mock.patch.object(check, "run", return_value=ad_hoc), mock.patch.object(check, "read"), mock.patch.object(check, "problems", return_value=[]), \
                    mock.patch.object(check, "program_problems", return_value=[]), mock.patch.object(check, "distribution_verified", return_value=False), \
                    contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(io.StringIO()):
                self.assertEqual(check.main(*args), code, args)


if __name__ == "__main__":
    unittest.main()
