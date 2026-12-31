<div align="center">

<img src="docs/images/logo.png" alt="" width="96" height="96">

# One Thing

**The to-do list that tells you what to do *now*.**
Built for ADHD brains, busy weeks, and the AI agents that help you get through them.

[![CI](https://github.com/shahabmokhtari/todo-tracker/actions/workflows/ci.yml/badge.svg)](https://github.com/shahabmokhtari/todo-tracker/actions/workflows/ci.yml)
![Windows](https://img.shields.io/badge/Windows-0078D4?logo=windows&logoColor=white)
![macOS](https://img.shields.io/badge/macOS-000000?logo=apple&logoColor=white)
![iOS](https://img.shields.io/badge/iOS-000000?logo=ios&logoColor=white)
![Android](https://img.shields.io/badge/Android-34A853?logo=android&logoColor=white)
![Linux](https://img.shields.io/badge/Linux-FCC624?logo=linux&logoColor=black)
![MCP](https://img.shields.io/badge/MCP-server-8B5CF6)

[Get started](#get-started) · [Use it with AI](#your-ai-can-use-it-too) · [Guide](docs/guide.md) · [Docs](#documentation)

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/today-dark.png">
  <img src="docs/images/today-light.png" alt="Today: one task to do now, with its reminder and actions, then the rest of Do now, what got done today, and the progress of a rollout">
</picture>

</div>

## Why One Thing

Most task apps show you everything, all the time. One Thing shows you **one thing to do now**, and keeps the rest
calm until it matters.

- 🎯 **One focus, not fifty.** A big card says what to do now. The rest waits below, in the order *you* chose.
- 💤 **Later means later.** Snooze to "tomorrow 9:00", "next week", or "after the other task is done". It disappears
  and comes back on time, with a reminder. Nothing rots at the top of a list.
- 🪜 **Big things get small.** Break work into steps that unlock one at a time: perfect for rollouts ("ring 1 tomorrow").
- ⏱️ **Focus and time, built in.** A focus timer with a full-screen break on every monitor, a timer on every task, and
  reports that show where your week actually went.
- ⚡ **Plan for the energy you have.** Mark draining tasks ⚡⚡⚡ and easy ones ⚡; each day adds up what its plan takes
  and tells you before you've planned more than you have.
- 🤖 **Your AI agent's favorite to-do list.** Claude, Copilot, ChatGPT and VS Code can see your list, capture tasks,
  log progress and plan your day: through MCP, a CLI, or a skill.
- 📁 **Your tasks are your files.** Plain markdown in a folder you own. Open it in Obsidian, version it with git, sync
  it however you like. No account, no cloud, no telemetry.

## A quick tour

| Board | Plan your day or week |
|---|---|
| ![Board: Inbox, Next, Doing and Done columns with cards that show labels, tags, deadlines, progress and time](docs/images/board.png) | ![Plan: a week as a time grid with blocks of work, and the tasks not planned yet on the side](docs/images/plan.png) |
| **Drag cards** along, or use the keyboard. Doing is kept to three, on purpose. | **Drag a task onto a time** to block it out; while the block is on, it's the thing to do now. |

| Reports | Every task, as an outline |
|---|---|
| ![Reports: time tracked, tasks done, a streak, time per day, a donut by group, where the time went, and when you work](docs/images/reports.png) | ![Tasks: an outline of every task with icons, labels, tags, deadlines and time spent; a rollout expanded into its steps](docs/images/tasks.png) |
| See **where the time went**: by day, group and task, and when you work best. | **Type an outline**: Enter for the next task, Tab to nest, Space to finish. Groups on top, progress on every parent, and zoom into one branch. |

| Everything about a task | The Windows sidebar | In a narrow window |
|---|---|---|
| ![A task's details: icon, labels, color, tags, priority, deadline, repeat, plan, details, time spent and reminders](docs/images/task-details.png) | ![The Windows sidebar docked to the screen edge: the focus card, Do now, a focus timer and Ask AI](docs/images/windows-sidebar.png) | ![The web app in a narrow window: Today with the focus card and a tab bar](docs/images/phone.png) |
| Icons, colors, labels, repeat rules, a time log and **version history**. | **Docked to your screen edge**: maximized windows don't cover it. | Native Android and iPhone apps. They sync on their own with your computers (iCloud Drive or a GitHub gist), no computer needed. |

<details>
<summary>More: dark mode, the sidebar in dark, a tablet, the iPhone app, the browser extension</summary>

| Dark mode | Sidebar, dark |
|---|---|
| ![Today in dark mode](docs/images/today-dark.png) | ![The Windows sidebar in dark mode](docs/images/windows-sidebar-dark.png) |

| On a tablet |
|---|
| ![The web app on a tablet in portrait: a rail of icons on the left, Today, and a task's details as a panel down the right edge](docs/images/tablet.png) |

| iPhone (SwiftUI) | Browser side panel |
|---|---|
| ![The SwiftUI app on iPhone: the focus card, Do now, the running timers and the tab bar](docs/images/macos-ios-light.png) | ![The Edge and Chrome side panel](docs/images/browser-extension.png) |

</details>

*Every screenshot shows a made-up demo board (`node tests/e2e/screenshots.mjs` makes them; the iPhone ones come from the Screenshots workflow).*

## Your AI can use it too

One Thing speaks **MCP**, so your AI agent can work with your list like a good assistant: capture what you said in
a meeting, tell you what to do next, break a project into steps, log what it did, and snooze what can wait.

> **You:** what should I work on now?
> **Agent:** *Reply to the security review*: it's critical and the review closes at 5 pm. Two findings are left; want
> me to draft the replies?

> **You:** add follow-ups from this meeting: send Maya the API notes by Friday, book the offsite, ask IT about runners
> **Agent:** Added three tasks to Work: *Send Maya the API notes* (due Fri), *Book the offsite*, *Ask IT about runners*.

Connect it in one line:

```bash
claude mcp add onething --scope user -- onething mcp    # Claude Code
copilot plugin install onething@onething            # GitHub Copilot CLI (after: copilot plugin marketplace add shahabmokhtari/todo-tracker)
```

…or **⋯ › Connect an AI app** in the app, which gives you the setup to copy for Claude Desktop, VS Code, ChatGPT and
others. Every
change an agent makes is **attributed to it and versioned**, there's deliberately **no delete tool**, and hooks an
agent adds wait until you allow them.

📚 [Connect an AI app](docs/ai-connectors.md) · [MCP tools](docs/mcp.md) · [`ot` commands](docs/cli.md) ·
[The skill](integrations/agent-plugin/skills/onething/SKILL.md) · [`llms.txt`](llms.txt)

## Your tasks are just files

```
Documents/OneThing/
├── Work/
│   ├── Ship v2.4 release.md        ← one file per task: frontmatter, steps as checkboxes, notes as callouts
│   └── Reply to the security review.md
└── Personal/
    └── Renew passport.md
```

- **Obsidian-friendly:** point the app at your vault and every task opens in Obsidian.
- **Version history:** every change is a version you can look at and restore.
- **Sync your way:** OneDrive, iCloud Drive or a private GitHub gist, merging changes made on two computers.
- **Or live on GitHub:** each group can be a private GitHub repository with tasks as issues (snoozes and reminders as
  labels), made for you with the GitHub CLI. Groups can share one repository too, each telling its issues apart with a
  `group:` label. [More](docs/connectors.md#github-issues)
- **Connectors:** keep a group in step with Notion or Microsoft To Do, both ways, never deleting anything.

## Everywhere you work

| | |
|---|---|
| **Windows** | A native sidebar docked to the screen edge, toasts, `Ctrl+Alt+Space` quick capture, the whole app in its own window, full-screen breaks on every monitor |
| **macOS / iOS** | Native SwiftUI apps: Today, Board, Tasks and Done with a sidebar on iPad and Mac (tabs on iPhone), keyboard shortcuts and drag and drop; home-screen, Lock Screen and desktop widgets (Now, Today) with Done; the Mac adds a menu bar glance and a One Thing window (connected apps, sync, hooks, extras, Ask AI), and asks you about an agent's hooks |
| **Apple TV** | A calm "one thing now" screen for the living room: the task in huge type, the focus timer big when it runs, Up next and Done today; Select marks it done, Play/Pause runs the focus timer; syncs through the same GitHub gist as your phones ([guide](docs/guide.md#apple-tv)) |
| **Android** | A native app: Today, the Board, the Tasks outline, Done, Plan and Reports (with the Timeline), a rail, a two-column Today and side-by-side details on tablets, swipe and long-press on rows, quick capture, every task's details, search, reminders that notify you even with the app closed, snooze, notes, task timers and the focus timer with full-screen breaks; home-screen widgets (Now, Today) with Done; syncs on its own with your computers through a GitHub gist ([sync](docs/sync.md)) |
| **Android TV / Google TV** | The same Android app, with the Apple TV's calm "one thing now" screens run from the remote: Select marks the task done, Play/Pause (or the button on screen) runs the focus timer ([guide](docs/guide.md#android-tv-and-google-tv)) |
| **Linux** | A tray app that runs everything; click it for the full window |
| **Web** | The whole app at `http://127.0.0.1:5317` (local only), on any screen |
| **Browser** | An Edge, Chrome and Safari side panel: glance, capture, and notes that keep the page you were on |
| **Terminal** | `ot now`, `ot add 'Call the bank @tomorrow'`, `ot done`, with `--json` for scripts (`ot` is short for `onething`; both work) |
| **Teams** | Reminder cards in a channel |

Type tasks the way you think: `Deploy ring 2 !! @2h due:tomorrow #release` is a critical task, back in two hours with a
reminder, due tomorrow, tagged *release*. Repeat with plain words: `every weekday`, `every month on the last Friday`.

## Get started

**Windows.** With the [.NET 10 SDK](https://dotnet.microsoft.com/download):

```powershell
git clone https://github.com/shahabmokhtari/todo-tracker && cd todo-tracker
dotnet run --project src/OneThing.Windows
```

The sidebar docks on the right (move it with **⋯ › Position**). Ready-built apps for every platform are on the
[Releases page](https://github.com/shahabmokhtari/todo-tracker/releases): the Windows app, the Linux tray app, the Mac
app, the Android app, the browser extensions (Edge/Chrome and Safari), and `onething`/`ot` with the Claude Desktop
extension. Every change's builds are also attached to its
[CI run](https://github.com/shahabmokhtari/todo-tracker/actions/workflows/ci.yml) (sign in to GitHub to download).

**Linux.** Unpack `onething-linux-x64.tar.gz` and run `./install.sh` (add `--autostart` to start with your session).

**macOS / iOS.** `cd apple && brew install xcodegen && xcodegen generate && open OneThing.xcodeproj`. To build the Mac
app with its sync server and put it in /Applications: `build/install-mac.sh` (needs Xcode, xcodegen and the .NET SDK).

**Anywhere (the web app, API and MCP server):**

```bash
dotnet run --project src/OneThing.Web -- --port 5317
```

Then read the [guide](docs/guide.md): the sidebar, the views and their keyboard shortcuts, snoozing, rollouts, links
to tasks, and more.

## Documentation

| | |
|---|---|
| [Guide](docs/guide.md) | Using every part of the app |
| [Connect AI apps](docs/ai-connectors.md) | Claude, Copilot, VS Code, ChatGPT, Copilot Studio |
| [MCP tools](docs/mcp.md) · [`ot` commands](docs/cli.md) | The full references (made from the code) |
| [Task files](docs/vault-format.md) | The markdown format, for Obsidian and agents |
| [Sync](docs/sync.md) · [Connectors](docs/connectors.md) | Your computers, Notion, Microsoft To Do, GitHub Issues |
| [Hooks](docs/hooks.md) · [Plugins](docs/plugins.md) | Automations and the event stream; every extra and its switch |
| [Browser extension](docs/browser-extension.md) | Install and pair |
| [Send feedback](docs/plugins.md#send-feedback) · [Privacy](docs/privacy.md) | Tell us about a bug or an idea from any app; what's sent and where |
| [Product spec](docs/product-spec.md) | Design, rules, security, decisions |

## Privacy and security

Everything runs on your computer. The server only listens on `127.0.0.1`, checks the address it was called on (no DNS
rebinding) and a 256-bit token, and never puts the token in a URL. Phones don't connect to it: they sync on their own
through iCloud Drive or a GitHub gist. There's no account and no telemetry: the app only
talks to the services you switch on (sync, connectors, an AI model you add). **Send feedback** sends a note only when
you press Send: your words, an email if you add one, and the app version, your system and its version, device
model, language and screen size, never your tasks. Your note, and your email if you add one, are posted on GitHub for
anyone to read ([privacy](docs/privacy.md)). Details: [product spec › Security](docs/product-spec.md#8-security-local-server).

## Contributing

Issues and pull requests are welcome. [AGENTS.md](AGENTS.md) is the place to start, for people and coding agents
alike: the map of the code, how to build and test, and the rules that keep users' tasks safe. In short:

```bash
dotnet build OneThing.slnx -c Release -warnaserror
dotnet test --solution OneThing.slnx -c Release --no-build
node --test tests/web/*.test.mjs extension/tests/*.test.mjs
```

### Publishing a release

Push a version tag and the [Release workflow](.github/workflows/release.yml) builds and tests everything as CI does,
then publishes a GitHub Release with the apps attached:

```bash
git tag v2.0.0 && git push origin v2.0.0
```

The same run builds the Android App Bundle for Google Play (the `android-bundle` artifact), signed with the upload
key, once these repository secrets exist: `ANDROID_UPLOAD_KEYSTORE_BASE64` (the `.jks` file, base64-encoded),
`ANDROID_UPLOAD_KEYSTORE_PASSWORD`, `ANDROID_UPLOAD_KEY_ALIAS` and `ANDROID_UPLOAD_KEY_PASSWORD`. Without them it
skips the bundle and says so. To build one on your own computer, set the same four values as
`ONETHING_UPLOAD_STORE_FILE` (a path), `ONETHING_UPLOAD_STORE_PASSWORD`, `ONETHING_UPLOAD_KEY_ALIAS` and
`ONETHING_UPLOAD_KEY_PASSWORD`, then `cd android && gradle bundleRelease`.

The Mac app ships as a notarized DMG (Developer ID; not the Mac App Store) once these six repository secrets exist:
`MACOS_CERTIFICATE_P12` (the "Developer ID Application" certificate with its key, a `.p12`, base64-encoded),
`MACOS_CERTIFICATE_PASSWORD`, `APPLE_TEAM_ID`, `ASC_KEY_P8` (an App Store Connect API key, the `.p8`, base64-encoded),
`ASC_KEY_ID` and `ASC_ISSUER_ID`. The `mac-notarized` job imports the certificate into a keychain of its own (deleted
afterwards), and [`build/mac-notarize.sh`](build/mac-notarize.sh) signs the app CI built again, inside out with the
hardened runtime (the server and `onething` with the entitlements a .NET program needs), puts it in a DMG with a link
to Applications, has Apple notarize it, staples the ticket and checks it with `spctl`. Without the secrets the release
carries the ad hoc `OneThing-macOS.zip` as before. The notarized path has not been run with real credentials yet; on
your own Mac, `build/mac-notarize.sh <OneThing.app> - <out.dmg>` does a dry run (signed ad hoc the same way, the DMG
built and checked, nothing sent to Apple).

The Android app's version comes from the tag: `versionName` is the tag without its `v`, and `versionCode` (what
Google Play orders updates by) is major × 10000 + minor × 100 + patch (`v2.1.3` is 20103; a pre-release suffix like
`-beta.1` stays in the name and is left out of the code), so minor and patch stay under 100. On your own computer,
pass it as `-PonethingVersionName=2.1.3` or `ONETHING_VERSION_NAME=2.1.3`; without it a build is 2.0.0, code 1.
