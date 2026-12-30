# AGENTS.md

Guidance for AI coding agents (Copilot, Claude Code, Codex, Cursor…) and people working on this repository. For using
One Thing *from* an agent (MCP tools, `ot`, the skill), see [docs/ai-connectors.md](docs/ai-connectors.md).

## What this is

One Thing is an ADHD-friendly task app: it always shows **one thing to do now**, keeps deferred work out of sight
until it's due, and lets AI agents read and change the list. Tasks are markdown files in a folder the user owns (an
Obsidian vault works). One .NET server (REST, MCP, the web app) runs inside every desktop app; the phone apps and the
Mac app have native ports of the core rules.

## Map

| Path | What | Built/tested on |
| --- | --- | --- |
| `src/OneThing.Core` | Domain model (`TaskBoard`, `WorkItem`), agenda rules, search, quick capture, snooze, repeat, focus timer, the markdown vault store and its format (`Vault/TaskMarkdown.cs`), connectors' sync engine | any OS |
| `src/OneThing.Server` | REST API (`ApiEndpoints.cs`), MCP tools (`TodoTools.cs`), security, hooks, plugins (sync, connectors, Ask AI, GitHub), the embedded web app (`wwwroot/`) | any OS |
| `src/OneThing.Web` | The server on its own (no desktop shell) | any OS |
| `src/OneThing.Cli` | `onething` (`ot` for short; both are built and shipped), and `onething mcp` (MCP over stdio) | any OS |
| `src/OneThing.Desktop` | Platform-neutral view models for the sidebar and tray | any OS |
| `src/OneThing.Windows` | The WPF sidebar (AppBar docking, toasts, hotkey, app window with WebView2) | Windows |
| `src/OneThing.Tray` | The Avalonia tray app for Linux (and macOS) | any OS |
| `apple/` | Swift core port, SwiftUI app for macOS and iOS, the Apple TV app (`apple/TV`, logic in `OneThingKit/Sources/OneThingTV`) (XcodeGen) | macOS CI only |
| `android/` | Kotlin core port and Jetpack Compose app, for phones, tablets and TVs (the TV screens and their logic in `app/tv`) | JDK 17 + Android SDK |
| `extension/` | Edge/Chrome/Safari side panel extension | any OS |
| `integrations/` | Claude Desktop extension, Claude Code / Copilot CLI plugin and skill, VS Code sample | — |
| `tests/` | xUnit v3 tests per project, `web/` (node:test), `e2e/` (Playwright), `system/` (Windows UI Automation), `fixtures/` (shared by C#, Swift and Kotlin) | |
| `docs/` | User docs, the product spec, and generated references (`mcp.md`, `cli.md`) | |
| `store/` | Store screenshots (raw and framed), the Play feature graphic, and the scripts that make them | macOS |
| `website/` | The public site at onething.awesomehq.app (static, Cloudflare Workers; `website/README.md` says how to deploy) | any OS |

## Build and test

```bash
dotnet build OneThing.slnx -c Release -warnaserror      # warnings are errors (also locally: Directory.Build.props)
dotnet test --solution OneThing.slnx -c Release --no-build
node --test tests/web/*.test.mjs extension/tests/*.test.mjs
cd tests/e2e && npm install && npx playwright install chromium && npx playwright test   # needs: dotnet build tests/FakeAcpAgent
```

Narrow a run while you work: `dotnet test --project tests/OneThing.Core.Tests --filter "FullyQualifiedName~Snooze"`.
The solution includes the Windows app, so on Linux and macOS build and test the other projects one by one, as CI does:
`for p in Core Server Desktop Cli Tray; do dotnet test --project tests/OneThing.$p.Tests; done`.

- **Swift:** `cd apple/OneThingKit && swift test` (macOS only; CI runs it and builds both apps).
- **Mac App Store:** `build/mac-app-store.sh <out folder>` builds the sandboxed app (configuration `AppStore`, id
  `app.awesomehq.onething`, no command line) ad hoc and runs `build/mac-app-store-check.sh`: entitlements, no Homebrew
  libraries, and the server working in the sandbox. The download (`Release`, `com.onething.macos`) isn't sandboxed. Code
  that differs asks `AppSandbox.isOn`; folders outside the container come only from `SandboxFolders`.
- **Android:** `cd android && gradle testDebugUnitTest assembleDebug` (JDK 17, Gradle 8.11, SDK platform 36).
- **Windows end to end:** `OneThing.exe --smoke-test --smoke-log smoke.log` boots the real app on a temporary board
  and checks that the API and the sidebar see the same data. The system tests drive the real sidebar with UI
  Automation (`-Exe <OneThing.exe>`; they take over the screen and keyboard for a while, so not while you work):
  `tests/system/placement.system-test.ps1` (dock, float, always on top, restarts), `fullscreen.system-test.ps1`
  (full-screen apps and Remote Desktop), and `multimonitor.system-test.ps1` (needs two monitors; skipped in CI, run it
  after changing placement code).
- **Android by hand:** an emulator (`system-images;android-35;google_apis;x86_64`) runs the app; a debug build started
  with `adb shell am start -n dev.onething/.app.MainActivity --ez demo true` shows a made-up board (`DemoBoard`, in a
  folder of its own, never your tasks; a banner says so, and opening the app again without the extra leaves it), for
  screenshots;
  on an Android TV emulator (`system-images;android-34;android-tv;arm64-v8a` or `x86`) start `dev.onething/.app.tv.TvActivity` the
  same way and drive it with `adb shell input keyevent` (`KEYCODE_DPAD_*`, `KEYCODE_MEDIA_PLAY_PAUSE`);
  `adb shell date @<seconds>` (as root) moves its clock to reach a break quickly.

CI (`.github/workflows/ci.yml`) runs seven jobs on every PR: Linux (core, server, CLI, view models, coverage), Linux
tray, Android, web + e2e, AI connectors (packages `onething`/`ot` and the Claude Desktop extension), Windows (build, tests,
publish, smoke and system tests), and macOS/iOS. Keep all of them green.

## Run it without touching anyone's tasks

Never point a test or a demo at the user's own data folder or tasks folder.

```bash
DATA=$(mktemp -d)
ONETHING_TOKEN=dev-token-0123456789abcdefghijklmnop ONETHING_CLOUD=off ONETHING_VAULT="$DATA/vault" \
  dotnet run --project src/OneThing.Web -- --port 5399 --data "$DATA"
# open the sign-in link it prints; the API takes:  Authorization: Bearer dev-token-…
dotnet run --project src/OneThing.Cli -- now --data "$DATA" --vault "$DATA/vault" --as my-agent
```

- `--data <dir>` (or `ONETHING_DATA`) is the app's data folder; with it, the tasks folder is `<dir>/vault` unless
  `--vault`/`ONETHING_VAULT` says otherwise. **`ONETHING_VAULT` wins over `--data`**: set it (as above) or make
  sure it isn't set, or a test run writes into the folder it names. `ONETHING_CLOUD=off` keeps it from syncing
  through OneDrive/iCloud.
- With a data folder of its own (`--data` or `ONETHING_DATA`, not the app's usual one) and the tasks inside it, the
  tasks folder's lock and version history live in `<data>/locks` too, so nothing lands in local app data. Tasks
  outside that folder (yours) keep their lock and history in local app data, shared with the app.
- Only one Windows sidebar runs at a time: a second start hands over to the running one. To try a build of the sidebar,
  quit the running app first, and start it again when you're done.
- `ONETHING_AGENT_PATH` (a folder) and `ONETHING_TEST_AGENT` (the e2e fake agent) control what Ask AI finds.

## Rules that keep the product what it is

- **Nothing is ever lost.** Agents get no delete tool; connectors never delete (they archive or close); sync merges;
  every change is a version. Don't add a path that destroys user data without an explicit, human-only action.
- **Every change says who made it.** Mutations go through `TaskBoard` with an `Actor` (user, agent, connector, vault,
  system); the timeline and hooks show it. Use the `X-OneThing-Actor` header / `--as` / the MCP client name.
- **The same rules on every platform.** Agenda, quick capture, snooze choices, repeat rules, energy, search, deep links,
  board moves, the plan, reports, widgets and the export format are implemented in C#, Swift and Kotlin with shared
  cases in `tests/fixtures` (`scenarios/`, `quick-capture.json`, `snooze.json`, `breaks.json`, `repeat.json`,
  `energy.json`, `search.json`, `undo.json`, `links.json`, `board-moves.json`, `plan.json`, `reports.json`,
  `widget.json`, `feedback.json`, `focus-lengths.json`, `export.json`). Change one, change all three and the fixture. The tasks folder format
  and sync have generated fixtures too (`vault/`, `sync/`) for the phones that sync on their own
  ([docs/design/phone-sync.md](docs/design/phone-sync.md)).
- **Every feature on every platform, docs in the same PR.** A user-facing change lands in the web app, the Windows
  sidebar, Mac/iPhone (SwiftUI) and Android where it applies (the Linux tray is quick add only), and the docs it touches
  (`docs/guide.md`, `docs/product-spec.md`, `docs/plugins.md`, the README, the skill) change with it. An optional
  feature is a plugin (`docs/plugins.md`): switched off, it leaves every window at once.
- **Cross-platform by default.** Server, Core, CLI and tray code run on Windows, macOS and Linux: guard OS-specific
  code with `OperatingSystem.IsWindows()`/`IsMacOS()`, use `Path.Combine`, and find external tools (git, gh) without
  assuming the PATH a terminal has.
- **Local only, owner first.** The server binds to loopback, checks the Host header and a bearer token. Things only the
  person at the computer may do (approve hooks, move where tasks live, delete) check `Security.IsAppSession` (on an
  endpoint: `.OwnerOnly("…")`); the Mac app counts as the owner by sending the owner key with the token.
- **Extras are plugins** (`src/OneThing.Server/Plugins`; GitHub Issues in `src/OneThing.Server/GitHub`): each can be
  switched off; new ones are registered in `PluginHost.BuiltIn` (`Plugins/Plugins.cs`) and listed in
  `tests/OneThing.Server.Tests/AgentChat/PluginApiTests.cs`.

## Changing things: where else to look

| When you change… | Also update |
| --- | --- |
| an MCP tool (`TodoTools.cs`) | `[Description]`s on the tool and every parameter; the skill (`integrations/agent-plugin/skills/onething/SKILL.md`); `integrations/claude-desktop/manifest.json`; then regenerate `docs/mcp.md` |
| an `ot` command (`CliCommands.cs`) | its usage/details text; the skill; then regenerate `docs/cli.md` |
| a REST endpoint (`ApiEndpoints.cs`) | the published list in `OpenApiSetup.cs` if agents should see it |
| the task model (`WorkItem`, `TaskBoard`) | `BoardSerializer`, `Vault/TaskMarkdown.cs` (+ `docs/vault-format.md`), the Swift and Kotlin codecs, `tests/fixtures/export.json` |
| the vault format or sync (`Core/Vault`, `Core/Sync`) | regenerate `tests/fixtures/vault/` and `tests/fixtures/sync/` and review the diff; the Swift and Kotlin vault and sync code ([docs/design/phone-sync.md](docs/design/phone-sync.md)) |
| the web app's `format.js` or `icons.js` | copy them to `extension/lib/` (a test checks they're identical) |
| anything a user sees | the docs in `docs/` and the README; screenshots if it shows (`node tests/e2e/screenshots.mjs`) |

Generated files (commit them after regenerating):

```bash
ONETHING_WRITE_DOCS=1 dotnet test tests/OneThing.Cli.Tests --filter ReferenceDocsTests     # docs/mcp.md, docs/cli.md
ONETHING_WRITE_FIXTURES=1 dotnet test tests/OneThing.Core.Tests --filter ExportFixtureTests  # tests/fixtures/export.json (PlanFixtureTests, ReportFixtureTests, WidgetFixtureTests: plan.json, reports.json, widget.json)
ONETHING_WRITE_FIXTURES=1 dotnet test --project tests/OneThing.Core.Tests --filter "FullyQualifiedName~Fixtures"  # tests/fixtures/vault, sync, board-moves.json, quick-capture.json, focus-lengths.json (then build again: tests read the copies in bin/)
cd tests/e2e && node screenshots.mjs        # docs/images/*.png, og.png and the website's WebP copies, from a made-up demo board (quit the app first on Windows for the sidebar; --web-only skips it, --only <names> picks some)
# The iPhone pictures (macos-ios-light/-dark): run the Screenshots workflow (.github/workflows/screenshots.yml; also on a push to a branch named screenshots), then unzip its artifact at the repo root
store/capture-mac.sh && /usr/bin/python3 store/frame.py   # Mac store screenshots from the demo board, then every store shot framed (store/README.md)
python3 build/icons.py                      # the app icon on every platform (pip install cairosvg pillow); the tray icons draw the same shapes in code
```

## Style

- **C#:** .NET 10, nullable on, analyzers at `latest-recommended`, warnings are errors. File-scoped namespaces,
  primary constructors, records for DTOs. XML doc comments on public members say *what it is for the user*, briefly.
- **Tests first** for behavior changes: a failing test, then the fix. Test names are sentences
  (`A_task_moved_to_another_group_leaves_this_groups_repository`).
- **Words the user reads** (UI, errors, docs): plain, short, friendly, second person, no jargon ("Couldn't move your
  tasks yet: a file is open in another app"). Say what happened and what to do.
- **Web app:** plain ES modules, no framework, no build step; DOM built with `h(...)` and `textContent` only (strict
  CSP, no inline script).
- Line endings follow `.gitattributes` (`.sh`, `.swift`, `.yml`: LF).

## Pull requests

One topic per PR, a short description of what changes for the user, tests for the change, docs updated, all seven CI
jobs green. Commit messages: a short summary line, then what and why.

Releases: add the version's section to `CHANGELOG.md` (it becomes the release notes), then push a version tag
(`git tag v2.0.0 && git push origin v2.0.0`). `.github/workflows/release.yml` runs the
whole CI workflow on it and publishes a GitHub Release with the apps it built. The Mac app ships as a notarized
download (Developer ID, not the Mac App Store): with the six secrets `MACOS_CERTIFICATE_P12` (base64 .p12),
`MACOS_CERTIFICATE_PASSWORD`, `APPLE_TEAM_ID`, `ASC_KEY_P8` (base64 App Store Connect API key), `ASC_KEY_ID` and
`ASC_ISSUER_ID`, the `mac-notarized` job signs CI's app again with `build/mac-notarize.sh` (inside out, hardened
runtime, `apple/Support/Server-macOS.entitlements` for the .NET programs), makes a DMG, notarizes and staples it, and
the release carries `OneThing-macOS.dmg`; without them it carries the ad hoc zip as before. That notarized path hasn't
run with real credentials yet; `build/mac-notarize.sh <app> - <out.dmg>` is its dry run (ad hoc, no notarization; it
signs a copy, so the app you give it stays as it was). If notarizing fails, the release still goes out with the ad hoc
zip and a warning on the run.
The Android version name and code come from the tag (`ONETHING_VERSION_NAME`). Actions in the workflows are pinned to
commit SHAs (the version in a comment); `npx` tools to a version.
