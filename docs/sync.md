# Sync

Your tasks stay in a folder on each computer. Sync keeps those folders in step through a place every computer can
reach, and merges changes made on more than one of them. It is on by default and needs no setup when OneDrive or
iCloud Drive is on the computer.

| Where | Plugin | Used |
| --- | --- | --- |
| **OneDrive** | OneDrive sync | First choice. A work or school account first, then a personal one. |
| **iCloud Drive** | iCloud Drive sync | When there is no OneDrive (Mac, or iCloud for Windows). |
| **A private GitHub gist** | GitHub gist sync (off by default) | When you pick it. Signs in with the GitHub CLI (`gh auth login`) or `GH_TOKEN`. |

Each is a plugin: turn them on or off under **Plugins**. Open the **Sync** panel from the cloud button in the dashboard
header (or **⋯ › Sync** in the sidebar) to see where it syncs, when it last did, to sync now, to pick another place or
turn sync off.

## How it works

* On OneDrive and iCloud Drive, computers meet in **`Apps/OneThingSync/<library>`**. Each computer writes only its own files
  there: `devices/<id>.json` (what its tasks folder holds) and `blobs/` (the contents, named by their hash; contents are
  written first, the list last, so a half-uploaded change is never read).
* A gist (one per library) holds one file per computer (`device-<id>.json`, up to 9 MB including attachments: bigger tasks folders should sync through OneDrive or iCloud Drive). Each check sends the gist's **ETag**
  (`If-None-Match`); GitHub answers *304 Not Modified* when nothing changed, so idle checks cost almost nothing.
  After its own write a computer only treats the gist as "seen" when the gist's history shows no other write in
  between.
* It syncs when the app starts, a few seconds after you change something, and every minute (to pick up the other
  computers' changes). Nothing is read or written when neither side changed.
* `ot sync` shows how it's going (where, last synced, the other computers, clashes to settle in the app); `ot sync
  now` syncs while the app isn't running (while it runs, it syncs by itself and ot says so). Setting sync up is in the
  app.
* The tasks folder itself is never moved. If it already is inside OneDrive (say, in OneDrive's Documents), OneDrive is
  not used for sync: OneDrive already copies the folder as it is, and both at once would copy every change twice. Move
  the tasks folder out of OneDrive (**⋯ › Tasks folder › Choose another folder…**) to sync with merging instead.

* **Turning gist sync off** takes this computer's tasks out of the gist it used, and out of no other. One Thing remembers exactly which
  gist that was, and whose, also when it's turned off while signed out or while the gist is only just being made. If it can't be
  reached then (no connection, signed out, signed in to another account, or it's public now), the
  Sync panel says so and One Thing tries that same gist again at every sync, also after a restart. Deleted on GitHub: nothing is
  left to do, but "not found" only counts as deleted in the account whose gist it was
  (when an older version didn't write down whose it was, it counts as deleted: anyone with a secret gist's id can open it). When One Thing doesn't know which gist it was
  it doesn't guess. If GitHub's answer to making it was lost, the Sync panel keeps saying so until you turn the sync on, sync once and
  turn it off again (that finds the gist); if an older version left it out, it says once what to look for.
* **Cloud drives** work the same way: the folder that was used is remembered, also when another account is added or the automatic
  choice moves to another drive. For a drive that isn't on this computer any more, the Sync panel says so once, when you change how it syncs;
  on another computer you can **Forget** this one.
* **A gist is secret, not locked:** it isn't listed, but anyone with its link can open it, and GitHub keeps its earlier versions
  until you delete it. One Thing asks GitHub right before each write whether it's still private and looks again in the answer.
  GitHub can't be told to write *only if* it's private, so a gist made public in that moment can still get one write; sync then pauses and says so.

## Libraries and computers

* A **library** is a set of tasks that syncs together. It is named after the tasks folder (`One Thing` by default), so the usual folder on every computer meets the others, and a second tasks folder with another name stays separate. Change the name in the Sync panel to join or split them: this computer's copy under the old name is then taken out.
* The Sync panel lists the **other computers** and when each last synced. **Forget** one you no longer use (or an old tasks folder of this computer) and it's no longer merged.

## Changes on more than one computer

Every computer remembers what it last agreed on with each other computer, and merges three-way against that:

* **Different tasks, or different parts of a task** (one computer checks off a step, the other renames the next one;
  one adds a note, the other changes the due date): both changes are kept, the same way on every computer.
* **Moves and renames** follow the task (tasks are matched by their id, not their file name).
* **Tabs, labels and the Do now order** are merged item by item.
* **The same line changed on two computers:** both versions are kept in the task, and the Sync panel lists it under
  *Changed on both computers*: **Keep mine** or **Keep <other computer>'s** (only where the two clashed; every other change from both stays; available once the other computer has synced the merged task too, usually within a minute), **Keep both**, or compare them side by side
  in **Beyond Compare**, **WinMerge** or **Visual Studio Code** (whichever is installed; you edit the task on the right).
* **Two versions that can't be merged** (a task created on both before they ever synced, a binary attachment changed
  on both): the other one is kept next to it as *"Title (from <computer>)"*.
* **Deleted on one computer, changed on another:** the change wins (nothing you typed is lost). Deleted files go to
  the tasks folder's `.onething/trash` (kept for 30 days).
* A computer remembers what it deleted for 180 days, so an old computer that comes back can't bring deleted tasks
  back. Computers not heard from for 180 days are no longer merged.

When two computers had to choose (both moved the same task, say), they make the same choice, so they always end up
with the same files.

## Tasks in more than one place

Sync uses one place by default. When this library's tasks are also somewhere it doesn't read (say the laptop syncs
through OneDrive and the Mac through iCloud Drive), the Sync panel says so, and **More than one place** lets you choose
for each place:

* **Read and write:** the other computers' changes there come in, and this computer's tasks go out.
* **Read only:** changes come in; nothing is written there.
* **Write only:** this computer's tasks go there; nothing is read from it.
* **Not used.**

Everything read is merged into the tasks folder the same way as between computers (three-way; anything changed in
two places shows under *Changed on both computers*, with the place it came through, to keep one side, both, or compare
them). Places read come first in each sync, so the places written get what they brought in the same sync. Reading and
writing every place keeps them all the same (with a place only read or only written, a clash there can be settled right away, but later edits on both sides keep being merged against the last version both had). A place this computer stops writing to loses its copy of this computer's tasks, so nobody merges an old copy later. Choosing a single place again in **Sync with** goes back to one place.
## On a Mac

The Mac app comes with One Thing's server inside. It starts in the background with the app (and stops when the app
quits), so the Mac uses the same tasks folder as everywhere else, `~/Documents/OneThing`, and syncs it like a
Windows computer does:

* **With Windows:** both need the same cloud. Install OneDrive on the Mac (it's used first, a work or school account
  before a personal one), or iCloud for Windows on the PC. Both meet in `Apps/OneThingSync/<library>`.
* **The first time,** the tasks the Mac app kept on its own (before it synced) move into the tasks folder and sync
  from there. They are added to the other computers' tasks, never replace them (a task already there stays as it
  is). The old file is kept as `board.json.migrated`. While the folder opens, changes wait a moment.
* Version history needs git (Xcode's command line tools, or Homebrew's git); without it, history is off on the Mac.
* **More:** Settings › **Sync** (or File › Open the Full App) opens the Sync panel in the One Thing window, inside the
  app and signed in as you; Settings › **Your tasks** shows the folder (Show in Finder). The menu bar glance has
  **Open One Thing…** (the same window) and **In the browser**.
* The server comes for Apple silicon Macs. If it can't start, the app says so and keeps the tasks on the Mac
  (`~/Library/Logs/OneThing/server.log` says why). A downloaded, unsigned app may need
  `xattr -dr com.apple.quarantine "/Applications/OneThing.app"` once.
* **Android** syncs on its own, no computer needed: in the app, **Settings › Sync with your other devices** with a
  GitHub token (gist scope) and the same library name; on the computers, choose **GitHub gist** here. The phone is a
  device like any other in the gist (its own `device-<id>.json`) and is listed under the other devices
  ([guide](guide.md#sync-android-with-your-other-devices)).
* **iPhone and iPad** sync on their own too, through iCloud Drive or a gist ([below](#iphone-and-ipad)). Phones never
  connect to a computer directly: they sync through the same places your computers do. Without sync, a phone keeps
  its tasks on the device.

## iPhone and iPad

An iPhone or iPad is a device like any computer here: it keeps a tasks folder of its own (inside the app, in
`Application Support/OneThing/vault`), and syncs it with no computer running. Turn it on in **Settings › Sync ›
Sync with your other devices** ([guide](guide.md#sync-an-iphone-or-ipad-with-your-other-devices)):

* **iCloud Drive:** you pick **iCloud Drive › Apps › OneThingSync** once (or a folder holding it, or **Create it
  here**); the app keeps access to it and meets the others in `OneThingSync/<library>`, writing only its own
  `devices/<id>.json` and `blobs/`. Files iCloud hasn't downloaded yet are asked for, and merged on a later sync.
  (OneDrive's folder in the Files app may work the same way; it isn't tried yet.)
* **A gist:** a pasted GitHub token with the `gist` scope (kept in the Keychain), the same gist per library as the
  computers.
* **The first time** it joins: everything the other devices have comes in first, then the tasks the app kept before
  are brought in beside them (a task already there is never copied), and only then does it publish. If something
  hasn't arrived yet, it waits and joins on a later sync.
* **When:** at launch and back in front, a few seconds after a change, every minute while open, when you pull the list
  down, and in the background when iOS allows.
* Changed on both shows on the Sync screen; choosing a side (**Keep mine**, **Keep both**, a merge tool) happens on a
  computer.
* Turning sync off keeps the tasks on the device.
* The first launch of this version moves the tasks the app kept (`board.json`, or its backup) into the tasks folder and
  sets the file aside as `board.json.migrated` (never deleted). If they can't be read, nothing is made over them: the
  app says so and keeps changes off.
* **Backups:** the tasks folder is in your iPhone's backups; what sync remembers (this device's id, what it agreed on)
  and the tokens in the Keychain aren't. A new iPhone restored from a backup is a new device: it joins again (pulling
  first) and, for a gist, asks for a token.

## Apple TV

The Apple TV joins the same way, through a gist only (a token typed or pasted on the TV; [guide](guide.md#apple-tv)).
tvOS gives apps no lasting storage, so its tasks folder and what sync remembers live in the app's cache
(`Library/Caches/OneThing/vault` and `sync`). Its device id is also kept in the Keychain, which tvOS doesn't clear. If
tvOS clears the tasks folder, or only some of the files the TV last sent the others, what sync remembered goes before
anything syncs: the TV joins again as the same device, pulling everything first, and never tells the others its tasks
were deleted. Its old copy in the gist is its own, so it's simply replaced: no edits undone, no deleted tasks back, no
"(from …)" copies. A change made on the TV syncs when you press Home, in the little time tvOS gives the app; one that
hadn't synced yet when tvOS cleared the cache is the most it can lose.

## Android TV

An Android TV or Google TV runs the Android app, so it syncs as an Android phone does, through a gist
([guide](guide.md#set-up-sync-on-an-android-tv)). It keeps its tasks folder in the app's storage, which Android doesn't
clear.

## Safety

* Only files inside the tasks folder's own folders sync; never `AGENTS.md`, hidden folders (`.obsidian`, `.git`,
  `.onething` except the settings, order and activity), links that lead outside the folder, or files over 50 MB.
  A task that can't sync for now (over 50 MB, a link, or a name another computer can't use) stays on every computer
  as it is: the Sync panel says which one and why, and it syncs again once it's fixed.
* Paths and contents from other computers are checked (no `..`, contents must match their hash) before anything is
  written, and a file is only changed if it is still exactly what the merge was worked out from.
* What sync remembers (the device id, what it agreed on, the contents a merge needs) is kept in the app's local data
  folder (`sync/`), never in the tasks folder or the cloud.
