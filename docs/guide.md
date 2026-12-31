# One Thing guide

How to use every part of One Thing. New here? Start with the [README](../README.md); for AI apps see
[ai-connectors.md](ai-connectors.md).

## The Windows sidebar

The sidebar docks on the right. To move it, use **⋯ › Position**:
- **Dock right** or **Dock left** reserves that edge, on any monitor.
- **Float as a window** makes it a normal window you can drag and resize. Turn on **⋯ › Always on top** if you want it
  to stay above other windows.

Your choice is remembered. One Thing also sits in the notification area (the tray): click its icon to bring the
sidebar back; right-click it to open the full window, add a task, start or pause the focus timer, hide the sidebar
(it gives the screen edge back) or quit. A red dot on it means a reminder is due.

**⋯ › Hide the sidebar** puts it away until you want it back: it keeps running in the notification area, also after a
restart. Click the tray icon, press Ctrl+Alt+Space, or start One Thing again to bring it back.

**Full-screen apps and Remote Desktop:** a full-screen window (a Remote Desktop session, a video) ignores the edge the
sidebar reserves, so the sidebar goes behind it rather than covering part of it. A full-screen Remote Desktop session
you're using is resized to sit next to the sidebar instead (turn this off in **⋯ › Position › Make room for
full-screen Remote Desktop**); it goes back to full screen when you hide the sidebar or quit.

**The sidebar, like the other apps:** the big card at the top is the one thing to do now: **Mark done**, then
**Later**, **Focus** and **More**. Each row below has a circle in front: click it to mark the task done (a waiting
task shows a clock instead: click it to bring the task back now). Point at a row for **Later** and **⋯**; right-click
it (or press Shift+F10) for everything else: a note, the timer, a focus session, move up or down, **Move to group**,
open it. One strip at the bottom shows the timer on a task and the focus timer, side by side when both run.

**Order Do now your way:** drag a card (drop it on the big card to make it the focus),
or use Alt+↑/↓ or a row's menu (**Move up / Move down**; on a touch screen: **⋯ › Move up / Move down**);
**More › Skip for now** on the big card does something else first (it moves down one). New tasks
go below the ones you arranged, so your focus stays put. A reminder that
goes off brings its task to the top; move it anywhere after that and it stays there. Subtasks reorder the same way in
the web task panel.

**On every card:** **Mark done**, **Later**, **Note** (the sticky note), **Focus**, **Timer**, and **⋯** for the
rest: **Dismiss reminder** (keeps the task, stops showing the reminder), **Copy link**, and what extras add (Copy for
Loop; Open in Obsidian in the sidebar). Same on Windows, the web, Mac, iPhone and Android.

On the web the buttons are fewer, so the one thing stands out: the big card shows **Mark done**, **Later**, **Focus**
(or **Note** when the focus timer is off) and **More**, which has **Add a note**, **Start the timer**, **Open
details**, **Skip for now** and the rest. Other rows show **✓**, **Later** and **⋯** (the note, focus and timer are
in **⋯**), and only when you point at the row; on a touch screen they're always there.

**Notes on cards.** The task you're on (the big card) shows every note, newest first, with who wrote it and when. Any
other card says **2 notes ▾**: click it to read them right there, **Hide notes ▴** to fold them away.

**Open a task.** Click its title (in the sidebar it opens full size in the app window), or **⋯ › Open in the app** /
**Open in the browser** in the sidebar, **⋯ › Open full size** / **Open in a new tab** on the web, **⋯ › Open details** /
**Open in the One Thing window** / **Open in the browser** on a Mac, and on Android tap its title (or **⋯ › Open**).

Type a task in the box at the top and press Enter:

```
Deploy ring 2 !! @2h due:tomorrow      →  critical, back in 2h with a reminder, due tomorrow 17:00
Plan the offsite @next-week            →  back next Monday 9:00   (also @fri, @weekend, @tonight, @2w…)
```

**Not now?** Press **Later** on a task: back in 15 minutes, an hour, 3 hours, this evening, tomorrow morning, in 2 days,
next Monday, in a week or a month (each says when, e.g. *Fri 9:00*). Or **Pick a time…** and type it the way you'd say
it (`next week`, `fri 14:30`, `3d`, `weekend`, `2026-03-01 14:00`; it shows when that is before you snooze), or pick a
date. Or **After another task…**: it waits until that task is done, then comes back with a reminder. Every app offers
the same choices (`ot snooze <task> next week`, `ot snooze <task> after <other task>`, and the AI tools too).

**Again and again?** Type a rule in a task's **Repeat** box: `every weekday`, `every 2 weeks on Monday, Thursday`,
`every month on the last Friday`, `every 3 days when done`. Done moves it to its next time (deadline and all) instead
of finishing it; it still counts as done today. Done by mistake? **Reopen** it (or **Undo**) and it's back as it was,
with the subtasks you'd already done still done.

**Your own automations.** Hooks run a script or call a webhook when a task is done, a reminder goes off, a break
starts… Add them in Settings › Hooks, with `ot hooks add`, or ask your AI agent (the app asks you to allow its hooks: Allow once and they just run).
Extensions can listen to `GET /api/events`. See [docs/hooks.md](hooks.md).

## The full app (web and app window)

The web app (and the app window on Windows) has six views; switch with the side bar, `Alt+1`…`Alt+6`, or `Ctrl+K`:

- **Today**: what to do now (the same list as the sidebar).
- **Board**: Inbox → Next → Doing → Done. Drag cards along, or focus one and press `Alt+←/→` (`Alt+↑/↓` within a
  column). Doing is kept to three on purpose. New tasks start in Inbox.
- **Tasks**: every task as an outline. Under *All groups* your groups are the top level, each with what's left to do;
  drop a task on a group to move it there. A parent shows how far along it is (`3/8`, counting the tasks without
  subtasks under it). Click a title to pick the row and again (or `Enter`, `F2`) to rename it; `Enter` in the box adds
  the next task, `Tab`/`Shift+Tab` nest and un-nest, `Alt+↑/↓` move, `Space` finishes, `Alt+Enter` zooms in, `Esc`
  goes back up; or drag a row before, after or into another. A subtask that starts with its parent's name ("Publisher
  accounts: Pick a phone number") shows only the rest, and a subtask doesn't repeat its parent's tags (its details
  show them all).
  - **Show**: *To do*, *Can do now* (with their parents), *Waiting* (snoozed, or after an unfinished step), or
    *Everything* (finished tasks too).
  - **Open to** *Groups*, *Tasks*, *Subtasks* or *All*: one press opens the whole tree that deep.
  - **Zoom** (⊙ on a parent, or `Alt+Enter` on a row): see only that branch, with the path above it to go back. `Esc`
    goes up one level, and from the top of the branch back to the whole tree; the address (`#/tasks/…`) can be
    bookmarked. **Show** narrows a zoom without leaving it ("Nothing here is waiting" when nothing under it is). On a
    phone this is the easy way through a deep tree.
- **Done**: what you finished, day by day, with the time it took. Archive finished tasks (or everything older than a
  week or a month) to keep it short; bring them back from **Archive**, or delete them.
- **Reports**: time tracked, focus sessions and tasks done for a week, a month, three months or a year, with time per
  day, a donut by group, where the time went, when you work (weekday × hour), active days, and a timeline of each
  task's work, deadline and finish.
- **Plan**: your day or week as a time grid. Drag a task from *Not planned* onto a time to plan a block of work on it,
  drag the block to move it or its bottom edge to change how long; while a block is on, that task is the one to do
  now. Tasks you put off (snoozed, waiting for another task, a repeating task until its next time) are under
  *Later*, with when each comes back, and marked on that day; drag them in too. Each group keeps its own view (day or
  week, work hours or the whole day). An extra: switch it off in Settings.

**Phone, tablet, desktop.** On a phone the views are in a bar along the bottom and **☰** opens the side bar. On a
tablet (or any window narrower than 1280 pixels) the side bar is a narrow row of icons, groups show as their first
letter on their color, and the button at its top opens it in full over the page. On a wider screen the side bar is
full; that button narrows it to icons, and the app remembers. Today puts *Do now* beside the smaller panels when
there's room (on a tablet in portrait, the smaller panels sit side by side under it). A task's details open as a
panel down the right edge (on a phone, over the whole screen). On a touch screen every button is at least 44 pixels,
and the board's buttons sit along the foot of each card.

**Groups** are listed in the side bar. Each has a **⋯** next to it (Tab to it, or point at the group) with **Rename…**
and **Delete…**; deleting asks first and moves the group's tasks to another group, so none are lost. **+** adds one.
Extras you switch on or off in another window (or the sidebar) show or go here within a few seconds, no reload
needed. If One Thing can't be reached (it isn't running, say), a notice at the top says so and goes away by itself
once it answers again.

**How much energy do you have?** (the Energy extra) Say how draining a task is: ⚡ (light), ⚡⚡ or ⚡⚡⚡ (draining) an
hour, in its details (or ⋯ › Energy on a card in the sidebar, on a Mac or an iPhone; not said counts as ⚡). Say how much you have in a day in Settings ›
Energy (10 unless you change it; every app uses the same number). Today then says "⚡ 4.5 of 10 planned today", and
each day in the Plan view has a meter: its blocks' hours times their ⚡. Past what you have, it turns red, so you can
move something to another day before you run out. `ot energy 8` and `ot edit <task> --energy 3` do it from a terminal,
and AI apps can too.

Open a task to edit everything in one place; the expand button makes it full size (with its own address, so Back
closes it). Its **Time** section starts or stops the timer and lists the time spent, which you can fix, remove or add
by hand. Starting a focus session on a task starts that task's timer too (the session's time counts as focus time on
it). When the session ends, a full-screen break reminds you to rest: take it, skip it, or **Start next focus now**
(same task, the break ends). When a break you saw runs out, it asks **Break's over: Start next focus** or **Not now**;
on Windows the notification has the button too. The phone apps do the same (Android and iPhone), and say
when a focus session or a break ends with the app closed.

To set up a rollout, open the task (⋯ › *Edit details in browser* › *Add rollout steps*), enter one step per line,
and choose 24 hours between steps. Only the current step shows in **Do now**. When you finish it, the next step
waits 24 hours and then comes back with a reminder.

**Links to a task.** The link button in a task's header (or **⋯ › Copy link** on any card) copies
`onething://task/<id>`; paste it in a note, a chat, a mail or a calendar invite (rich editors show it as a link
named after the task). Clicking it brings the app up on that task: on Windows the app window opens on it (and the app
starts if it wasn't running), on macOS, iPhone and Android the task's details open,
and on Linux the full window opens on it. `ot show` prints a task's link, `ot open <task>` opens it, and AI apps get
it with every task (`link`). The app registers the link for you when it starts (Windows: per user, no admin rights;
Linux: `install.sh`).

## The Android app

Today on your phone: the one thing to do now, the rest of Do now, what's **Coming up**, what you did today (and when),
**Workstreams** (tasks with subtasks, with how far along each is) and **Recent notes**. Tap a title, a workstream or a
note to open that task.

The one thing to do now stands out in a colored card with **Mark done**, **Later**, **Focus** and **More** (open its
details, add a note, start the timer, skip it for now, dismiss its reminder, copy its link). The rest of Do now stays
calm: each row has a circle to mark it done, its title, then **Later** (the clock) and **⋯**. Swipe a row right to
mark it done or left for **Later**; touch and hold it (or right-click it with a mouse) for **⋯**.

The focus timer and a task's timer share one strip at the bottom: start, pause or resume a focus session (⋯ skips or
resets it), and tap **■** to stop timing a task. It's always on Today, and on the other views while a timer runs.
How long a focus session and its breaks last, and how many sessions come before the long break, is in **Settings ›
Focus timer**, in every app (a new length counts from the next session).

**A task's details** fill the screen. Change the title and details (saved when you close it), the priority, the
deadline, how much energy it takes, how it repeats (type a rule or pick one) and its group. Mark it done or reopen it,
put it off with **Later**, archive it once it's done, copy its link, or delete it (it asks first: deleting can't be
undone, archiving keeps it). Below: its subtasks (tick them off, tap one to open it; the path at the top takes you
back), **Steps in order & rollout steps** (one step after another, with hours between them), reminders, notes, and
**Timeline**: what happened to it and who did it (you, an agent, another device). It also says how long you spent on it.

**Reminders tell you, even with the app closed.** When a reminder is due, or something you snoozed comes back, your
phone shows a notification: **Mark done** (or **Open**, when it has subtasks still to do), **In an hour**, or tap it to
open the task. With notifications off, it waits on Today and tells you once they're on. On Android, the first time you
snooze or set a reminder, the app asks to send notifications, and once whether it may set alarms so they come right on
time; the iPhone and iPad ask when you first open the app.
After your phone restarts, reminders you missed show up.

**Later** offers the same quick choices as everywhere, **Pick a time…** (a day, then a time; times already past can't
be picked) and **After another task…**. Changed your mind? Tap **Undo** on the message, like after **Mark done**.

**Find a task:** tap 🔍 and type. Words match the title or details; `is:done`, `is:archived` and `group:work` work as
on the web.

**The views.** The bar along the bottom has **Today**, **Board**, **Tasks**, **Done** and **More** (**Plan**,
**Reports**, **Settings**, Send feedback). On a tablet, a foldable opened up or a phone turned sideways, a rail on the
left lists every view (with **+** for a new task), and a task you open shows beside the view instead of covering it
(like the iPad's sidebar). Today on a tablet is two columns: the one thing and Do now on the left; Workstreams, Coming
up and Done today on the right. With a keyboard, **Ctrl+N** adds a task and **Ctrl+F** searches.
Each view shows the group you pick at the top (or all of them), and 🔍 narrows the Board, Tasks and Done to what
matches.

* **Board:** your tasks as cards in Inbox, Next, Doing and Done. Hold a card and drag it to another column (or onto a
  column's name above the board on a phone), or tap ⇄ on it to move it to a column or up and down. Doing says when it
  holds more than three (finishing beats starting); starting a timer (▶) moves a card to Doing, ✓ finishes it, and a
  finished card can be archived. Type in **Add to …** under a column to add a task there. On a phone it's one column
  at a time: swipe, or tap a column's name.
* **Tasks:** every task as a tree. With all groups shown, each group is a row of its own (its color, how many tasks
  are left, its progress, and **+** to add a task to it) that stays at the top while you scroll its tasks; tap it to
  open or close it. A task with subtasks shows how many of them are done (`2/17`) with a thin bar. Tap ▸ to show
  subtasks, the circle to finish one, a title to pick it and again to rename it (Done on the keyboard saves it and
  starts the next task below). Long titles take two lines, and a subtask doesn't repeat its parent's name ("Publisher
  accounts: Pay the fee" under *Publisher accounts* reads "Pay the fee"; renaming shows the whole title), nor its parent's tags. Tap ⤢ to
  **zoom** into a task: you see only what's under it, with the path above (tap a part to go there, the last one opens
  the task); Back goes up one level, then out to the whole tree. **Show** narrows a zoom without leaving it. **Show** picks *To do*, *Can do now*, *Waiting* or *Everything* (finished tasks
  too), and **Open to** opens the tree to *Groups*, *Tasks*, *Subtasks* or *All*. ⋯ moves a task up or down, into the
  task above or out one level, to another group, adds a subtask, zooms in or times it. Hold a task and drop it on the
  top of another (before it), its middle (inside it), its bottom (after it), or on a group (first in that group). In a
  task's details, **Show in tree** takes you to it here.
* **Done:** what you finished, day by day, with the time it took: **Reopen** or **Archive** each; the **Archive** tab
  brings archived tasks back (**Unarchive**).
* **Plan:** your day (a week on a tablet) as a time grid. Tap an empty time, or **Plan…** on a task in Not planned (☰ on
  a phone), to give it a block; on a tablet you can drag a task from the list onto a time. Hold a block and drag it to
  move it, drag its bottom edge to make it longer or shorter, or tap it (open it, move it by a quarter of an hour or a
  day, change its length, take it off the plan). Work hours or the full day, and your work hours and days (⚙), are kept
  per group. Each day says how much energy its blocks take.
* **Reports:** where your time went for 7 days, 4 weeks, 3 months, a year or dates you pick: time tracked, focus
  sessions, tasks done and your longest streak; time per day, by group, top tasks, when you work, active days, and the
  **Timeline**: a row per task with its work as bars, a line from when it was made to when it was done (or is due), ◆
  due and ● done. Tap a row to open its task. Reports are worked out on the phone, so they work offline too.

**Groups:** tap the group you're in again (or **Edit**) to rename it, give it a color, or delete it. Its tasks move to
the group you pick, so none are lost.

**Settings** (⚙ on Today, or **More › Settings**): sync; light, dark, or as your phone is; how much energy you have in a day;
how long a focus session and its breaks last; and whether notifications and on-time alarms are on.

**Where your tasks are.** The phone keeps them in a tasks folder of its own, and Settings says which way it works:
**only on this phone** (the start), or **syncing on its own** with your other devices (below). Turning sync on or off
never deletes tasks: the ones on the phone stay as they are.

### Android widgets

Two widgets keep the one thing to do now on your home screen. Touch and hold an empty spot on the home screen, tap
**Widgets**, find the app and drag one out:

* **Now**: the one thing to do now and its group, with **Done**. Make it wider to see the next few too, and how many
  more there are today.
* **Today**: your list for today, each with **Done**, then what comes back later today and when. Resize it to any size;
  it scrolls.

Tap a task to open it in the app. **Done** marks it done right there, just as **Mark done** in the app does (it's yours
on the timeline). A task with subtasks still to do shows **Open** instead.
Snoozed tasks come back on the widgets on time, even with the app closed. With nothing to do, they say so.

### Sync Android with your other devices

The Android app keeps its tasks in a tasks folder on the phone, the same kind as on your computers (an older version
kept them in one file; the first start moves them in and keeps the old file as `board.json.migrated`). It can keep
that folder in step with your computers and other phones through a **private GitHub gist**, with no computer running:

1. Open **Settings › Sync with your other devices › Set up sync…**.
2. Tap **Open GitHub**: GitHub's page for a new token opens with only the **gist** scope chosen. Pick when it expires,
   **Generate token**, and copy it. Paste it in **GitHub token** (it's kept encrypted with the phone's keystore and sent
   only to GitHub).
3. Check **Library**: devices with the same library name sync together. Your computers use the name of their tasks
   folder, *One Thing* unless you changed it. On each computer, choose **GitHub gist** in its Sync panel.
   If that gist is ever made public on GitHub, sync pauses and says so before sending anything more (made public in the very
   moment of a sync, that one change can still go out; the app then says so).
4. Tap **Turn on sync**. The first sync brings in everything your other devices have, then adds the phone's own tasks
   beside them (nothing is replaced, and tabs with the same name meet). Until everything has come in, the phone's
   tasks wait to go out.

It syncs when you open the app, a few seconds after a change, every minute while it's open, and every 15 minutes or so
with the app closed (when there's a network). Reminders that came from elsewhere ring like your own.

The Sync screen shows when it last synced, **Sync now**, your **other devices** (with **Forget** for one you don't use
any more), problems (a token GitHub doesn't accept: paste a new one there; changes from another device that haven't
arrived yet), and **Changed on both**: the same line changed on the phone and elsewhere. Both versions are kept in the
task; to choose one, open it on a computer (Keep mine / Keep theirs aren't on the phone yet). **Turn sync off** keeps
your tasks on the phone and forgets the token. Joining another library adds this phone's tasks to it too.

Your phone's backup (and moving to a new phone) keeps your tasks, but not the sync sign-in: on the new phone, set up
sync again (it joins as a new device).

## Send feedback

Found a bug, or have an idea? Tell us from any app: pick **Bug**, **Idea** or **Other**, write a note, add your email
only if you'd like a reply, and press **Send**. Every note is read.

* **Web app and app window:** Settings › Feedback › **Send feedback…**, or Ctrl K › *Send feedback*.
* **Windows sidebar:** **⋯ › Send feedback…**; also in the tray icon's menu. **Linux:** the tray icon's menu. Both
  open the app's sheet.
* **Browser extension:** the speech-bubble button at the top of the panel.
* **iPhone and iPad:** Settings › Feedback › **Send feedback…**, or shake the phone (switch it off with **Shake to
  send feedback** in Settings; a shake does nothing while another sheet or a break is on screen). On an iPad with a
  keyboard, Help › Send Feedback… too.
* **Mac:** **Help › Send Feedback…**, or Settings › Feedback.
* **Android:** Settings › Feedback › **Send feedback…**, **⋮ › Send feedback…** on Today, or shake the phone (switch
  it off with **Shake to send feedback** in Settings; not while a sheet, a dialog or a break is on screen).

No connection? The sheet keeps your note and says so; press **Send** again later. The same note sent again from
that sheet is normally filed once; if you change the note or the email first, it goes as a new note, and the first one may have
arrived too. **Your note is public:** it becomes an issue on One Thing's GitHub repository, with its kind, the app version, your
platform (iOS, Windows…) and how you opened the sheet, so leave out anything private. **Your email is optional, and public too if
you add one:** anyone can see it on the issue, so add it only if you'd like a reply and don't mind that. Your system's version, device
model, language and screen size are sent too but aren't posted there; your tasks are never sent. See [privacy](privacy.md). Nothing is sent
unless you press **Send**; on the web and desktop apps you can also turn off the **Send feedback** extra (Settings ›
Extras).

## Copy to Apple Notes (Mac)

The menu bar glance has **Copy to Apple Notes**: it puts the open tasks of the group on screen in a note called
*One Thing – <group>*, in a **One Thing** folder in Notes (titles, subtasks and due dates). Each copy **replaces everything
in that note**: what you typed or ticked there is lost, and nothing comes back from Notes to One Thing. It goes by the title: a note
of your own with that title in that folder is replaced too, and of several with that title only the first that Notes finds is. To keep a copy as it
is, rename the note or move it to another folder.

## The Mac App Store version

It runs in Apple's App Sandbox, so it only opens folders you choose. Your tasks start in the app's own folder; pick
another one in Settings › Folders on this Mac (an empty folder gets a copy of your tasks, one that has tasks is shown as
it is), and allow iCloud Drive there to sync through it. A few things need the direct download: `ot` in Terminal, version
history, hooks that run programs, Ask AI with an app on your Mac, and sync through OneDrive. Run one of the two at a time.

If your tasks can't all be copied to the folder you picked, One Thing keeps using the one it had, and puts what it had copied
in **_One Thing unfinished copy** in the picked folder. It never deletes those copies, because another app may have written to
them: look, then delete the folder yourself. One Thing doesn't read,
sync or change what's in it, wherever you move it. To use something from it, move that file out of it, into a tab's folder.

## Teams reminders

Choose sidebar menu **⋯ › Connect Teams reminders…** and paste a Teams Workflows webhook URL.

## Sync your computers

Your tasks folder stays in step with your other computers through **OneDrive**, **iCloud Drive** or a **private GitHub
gist**: changes made on both are merged, and a conflict never loses either side. Turn it on in Settings › Sync. An
Android phone can join through the gist on its own ([Sync Android with your other devices](#sync-android-with-your-other-devices)),
and an iPhone or iPad joins the same sync on its own ([below](#sync-an-iphone-or-ipad-with-your-other-devices)). See
[sync.md](sync.md).

## Connectors: Notion, Microsoft To Do, GitHub Issues

Keep a group in step with a Notion database, a Microsoft To Do list, or a private GitHub repository (its own, or one
several groups share, each with its `group:` label; tasks as issues; snoozes, reminders and the rest as labels like `snooze:2026-10-20T14:30Z`; the repositories are made for you
with the GitHub CLI). You can even keep your tasks only on GitHub, without a tasks folder. Nothing is ever deleted on
either side. See [connectors.md](connectors.md).

## Hooks: your own automations

Run a script or call a webhook when a task is done, a reminder goes off, a break starts… Add them in Settings › Hooks
or with `ot hooks add`; an AI agent can add them too (you're asked to allow each one). Extensions can follow every
event at `GET /api/events`. See [hooks.md](hooks.md).

## Linux

Get `onething-linux-x64.tar.gz` from the Releases page (CI builds it too, as the **linux-tray** artifact; no .NET
needed). Unpack it and run `./install.sh`
(add `--autostart` to start it with your session): it puts One Thing in your app menu, and `onething-tray` (the app) and
the `onething` and `ot` commands in `~/.local/bin`. The icon sits in the tray; on GNOME, tray icons need the
AppIndicator extension. A second start opens the running one's window.

## The iPhone, iPad and Mac app

The window has the same views as the full app. On an iPad (in either orientation) and a Mac, a sidebar lists them
(**Today**, **Board**, **Tasks**, **Done**, **Reports**, **Plan**), your groups with how many tasks each has now,
**Search** and **Settings**; the button at the top left hides it. Tap a task and its details open beside the view, like
an inspector; *Close* (or the details button in the bar) puts them away. On an iPhone (or an iPad in a narrow Split View
or Slide Over) the views are tabs at the bottom, the group is picked from the menu at the top left, and a task's details
open as a sheet.

Today works like everywhere else. On an iPad and a Mac it has two columns, like the web app: the Do this now card and
Do now on the left; Workstreams, Coming up (what waits for later), Done today (with when each was done) and Recent notes
on the right. With less room (an iPhone, or an iPad beside another app) it's one column, the one thing first. The Do
this now card has **Mark done**, **Later**, **Focus** and **⋯** (Add a note, Start the timer, Skip when there's more to
do, Open details and the rest). While you're timing the task, a **Stop timer** button stays on the card. Tap the
circle in front of a task to mark it done (a task with open subtasks asks first). Drag a task in Do now above another to do it first.

* **Timers:** the task you're timing and the focus timer share one small strip: in the bar at the top on an iPad and a
  Mac, and above the tabs on an iPhone (only while one runs; Today also has the focus timer's play button). Tap the
  task's name to open it, ■ to stop timing, ⏸ or ▶ for the focus timer, and ⋯ to skip, reset, or switch full-screen
  breaks.
* **Swipe a task** (Today, Tasks, Done) from the left to mark it done (*Now* brings back a waiting one, *Reopen* a
  finished one), or from the right for *Later* (pick when) and *More* (add a note, focus, time it, open it, copy its
  link). The card at the top keeps its own buttons.

* **Board:** your tasks as cards in Inbox, Next, Doing and Done. Drag a card to another column or place. The card you
  picked shows its buttons (time it, mark it done, ⇆ move it); every card has them in its menu. Doing is kept to three on purpose: with more, it says so. Done finishes a card; out of Done opens it again.
  Starting a timer moves a card to Doing. Type in the box under a column to add a card there.
* **Tasks:** every task as a tree. With all groups shown, each group is a row of its own (its color, how many tasks are
  left, its progress, and **+** to add a task to it) that stays at the top while you scroll its tasks; click or tap it
  to open or close it, and drop a task on it to put it first in that group. A task with subtasks shows how many of
  them are done (`2/17`) with a thin bar. Long titles take two lines, and a subtask doesn't repeat its parent's name
  (renaming shows the whole title) or its parent's tags. ⤢ **zooms** into a task: you see only what's under it, with the path above (a part
  goes there, the last one opens the task); Escape, or Back on an iPhone, goes up one level, then out (Option-Return
  zooms into the selected task). **Show** narrows a zoom without leaving it. **Show** picks *To do*, *Can
  do now*, *Waiting* or *Everything* (finished tasks too), and **Open to** opens the tree to *Groups*, *Tasks*,
  *Subtasks* or *All*. Tap the selected task's title (or press Return) to rename it; Return again adds the next task
  below it. Tab and Shift-Tab put a task under the one above it and back out; Option-up and down move it; Space marks
  it done. Drag a row onto another to put it inside, or use its ⋯ menu. In a task's details, **Show in tree** takes
  you to it here.
* **Done:** what you finished, day by day, with Reopen and Archive; the Archive tab brings tasks back.
* **Every task** has the same menu on a right-click or a long press (a card on the Board, a row anywhere): Mark done,
  Bring back now (when it waits), Later, Start the timer, Focus on this, Add a note, Open details, Open in New Window
  (iPad and Mac), Move to (a column, up or down within it, or a group), Copy link, Archive and Delete. Drag a task onto a group in the sidebar
  to move it there. With a trackpad or a mouse, rows and cards light up under the pointer.
* **With a keyboard** (iPad or Mac; hold ⌘ on an iPad to see them): ⌘N new task, ⌘F search, ⌘1 to ⌘6 the views, ⌘↩
  mark done, ⌘L later (in an hour; ⇧⌘L tomorrow morning), ⌘I the task's details, the arrow keys pick a task, Space marks
  the picked one done and Return opens it (Today, Tasks and the Board), Option and the arrows move a card on the Board.
  On a Mac, ⇧⌘N opens another window.

* **Task details** (tap a title): change the title, details, priority, deadline (or clear it), repeat rule (type it in
  words or pick one; if a rule isn't understood, you're told why), energy and group. From there you can also snooze it
  (*Later…*), set a reminder (*Remind me…*, with an optional message), mark it done or reopen it, time it, and add notes.
* **Subtasks** show at every depth with done and reopen buttons; tap one to open it, *Back* to return. A subtask shows
  *Part of …*, which opens its parent. *Steps in order* and *Hours between steps* can be changed any time.
* **Waiting tasks say why** ("Waits for “X” and snoozed until Fri 9:00"), with *Do now* and *Open parent*.
* **Archive** a finished task to put it away; *Unarchive* brings it back. *Delete* asks first.
* **Groups:** long-press (or right-click) a group in the sidebar, or a group tab on an iPhone (or ⋯ next to the tabs),
  to rename it, change its color, or delete it. Its tasks move to the group you pick; they're never deleted.
* **Search** (magnifying glass): the same words and filters as the other apps (`group:`, `is:done`, `is:archived`,
  quotes).
* **Settings** (in the sidebar, the gear on an iPhone, or One Thing › Settings on a Mac): light or dark, energy in a day, focus timer lengths and full-screen breaks, and **Labels** (rename one, change its color, or remove it from every task: you're asked first, and the tasks stay); on iPhone and iPad
  also where your tasks are and **Sync** (below). What's switched off in Extras (Plan, Energy, the focus timer,
  Feedback) leaves the Mac too.
* **On a Mac, Settings also has** **Your tasks** (the folder, **Show in Finder**, **Open in Obsidian**) and **More
  settings**: Connected apps, Sync, Hooks, Extras, Connect AI apps, Browser extension and Ask AI. Each opens in the
  **One Thing window**: the full app, inside the Mac app and signed in as you (also **File › Open the Full App**, ⇧⌘O).
  When an AI agent adds a hook, the Mac asks you: it shows everything the hook would run; **Allow** and **Don't
  allow** need a click, and Return or Escape means **Later**. In the background its Dock icon asks for your attention
  instead of jumping in front.
* **Command line tool** (Mac: Settings, or **One Thing › Install Command Line Tool…**): says whether `ot` and
  `onething` work in Terminal and which file they run, and **Install** links both into `~/.local/bin` (it asks before
  replacing a file that isn't One Thing's, and keeps it). See [ai-connectors.md](ai-connectors.md#get-ot).
* **Task details** also have the task's **Board** column, **Move…** (another group, under another task, or on its
  own), and **Look, tags and labels**: an icon, its own color, tags, and labels to switch on or add. Attachments, the
  rich version and version history are on the computers (on a Mac, in the One Thing window).
* **Not done after all** on a repeating task puts it back as it was: the subtasks you'd done stay done and its
  reminders come back.
* **Plan** (a week as a time grid; a day at a time on iPhone): drag a task from *Not planned* onto a time to plan a block
  of work on it, drag a block to move it (on a touch screen, hold it first), drag its bottom edge to make it longer or
  shorter (a quarter of an hour at a time). Tap a block to open its task. Without dragging: the calendar button on a
  task (*Plan…*), a tap on an empty time, or a block's menu (earlier, later, longer, shorter, *Take off the plan*); with a
  keyboard, the arrow keys move a selected block, Shift with up and down changes its length, Return opens it and Delete
  takes it off the plan. While a block is on, its task is the thing to do now. Each day shows its deadlines, what comes
  back that day, and its energy (⚡ planned against what there is in a day; red when it's more). *Work hours* or *Full
  day*, and the gear sets work hours, work days and the day a week starts on, for each group on this device. On a Mac,
  planning goes to the computer's tasks like every other change.
* **Reports**: time tracked, focus sessions, tasks done and your longest streak for 7 days, 4 weeks, 3 months, a year or
  dates you pick; time per day (focus and other time), by group, the tasks that took the most time, when you work
  (weekday × hour), active days (for 3 months or more), and the **Timeline**: a row per task with bars for its work, a
  line from when it was made to when it was done (or is due), ◆ due and ● done. Tap a task to open it. The numbers are
  the same as on your computer's Reports.

### Widgets on iPhone, iPad and Mac

Two widgets keep the one thing to do now in sight:

* **Now** (small or medium): the one thing to do now and its group, with **Done**. The medium one also lists the next
  few and how many more there are today. On an iPhone or iPad it also fits the Lock Screen.
* **Today** (large): your list for today, each with **Done**, then what comes back later today and when.

To add one on an iPhone or iPad, touch and hold the home screen, tap **Edit** › **Add Widget**, and pick the app. On a
Mac, right-click the desktop and choose **Edit Widgets**, or open Notification Center and click **Edit Widgets**.

Tap a task to open it in the app. **Done** takes the task off the widget at once and opens the app, which marks it done
the way **Mark done** does: on this device, or through your tasks folder on a Mac. A task with subtasks still to do shows
**Open** instead. Snoozed tasks come back on the widgets on time, even with the app closed. The widgets get only the
titles and groups of your tasks, never their details or notes.

### Sync an iPhone or iPad with your other devices

The iPhone and iPad app keeps its tasks in a tasks folder on the device, the same files your computers keep. It can
sync them with your computers and other phones on its own, with no computer running: open **Settings › Sync › Sync with
your other devices** and pick one place.

* **iCloud Drive:** choose **Choose the folder in iCloud Drive…** and pick **iCloud Drive › Apps › OneThingSync**,
  the folder your Mac and Windows computers sync through. If it isn't there yet (your computers use OneDrive, or none
  synced yet), pick iCloud Drive and choose **Create it here**. To meet a Windows computer, it needs iCloud for Windows.
* **A private GitHub gist:** choose **Make a token on GitHub…**, make a token with the **gist** scope, copy it, paste
  it and choose **Sync through a gist**. The token stays in the device's Keychain. Turn on GitHub gist sync on your
  computers too.
* **Library:** devices with the same name sync together. It's **One Thing** unless you changed it, the same as your
  computers' tasks folder.

The first sync brings everything from your other devices in before anything of this device goes out, so your tasks
from before are added to theirs, never copied twice. Then it syncs when you open the app, a few seconds after a change,
every minute while it's open, when you pull the list down, and now and then in the background. The Sync screen shows when it last synced (and
**Sync now**), your **other devices** (**Forget** one you no longer use), problems (say, changes iCloud hasn't
downloaded yet: they come in on a later sync), and tasks **changed on both** (both versions stay in the task; open it
on a computer to choose one). **Turn sync off** keeps your tasks on the device as they are. More in
[sync.md](sync.md#iphone-and-ipad).

Settings › Your tasks says whether the device is **syncing on its own** or keeps its tasks **only on this device**;
nothing is deleted either way.

When you update from an earlier version, the tasks the app kept move into the tasks folder by themselves (the old file
stays, as `board.json.migrated`).

**Reminders on iPhone, iPad and Mac** are notifications, so they need your permission, and a Focus or a muted device can keep
one quiet. The app sets up the next 60 at a time (iOS keeps 64) and refills them while it's open. One you set on another
device rings here only once this device has synced.

## Apple TV

The Apple TV app is the one thing to do now, seen from across the room: no lists to scroll, nothing to type once it's
set up. It has four tabs along the top.

* **Now:** the task to do now in huge type on the brand gradient, with its group, when it's due and any reminder that
  went off. The focus timer shows big beside it while it runs, the time tracker at the top when a task is being timed,
  how many you've done today at the top right, and **Up next**: the next few tasks.
* **Board:** Inbox, Next, Doing and Done side by side, every group together. It's for looking: select a card to read
  its details (steps, reminders, notes); move cards on your phone or computer.
* **Done:** today's count in big, a cheer, and what you finished today and in the last two weeks.
* **Sync:** where it syncs, when it last did, and your other devices.

With the Siri Remote:

* **Select** on the task marks it done. It asks first (**Mark done** or **Not yet**; a task with open subtasks asks
  whether to mark them done too); then a short celebration plays and the next thing comes up. If it couldn't be
  marked done, the TV says why and the task stays.
* **Swipe** down to Up next and left or right through it; select one to read it, and mark it done from there.
* **Play/Pause** starts a focus session on the task shown, pauses it, and carries on.
* **Menu** goes back: it closes a task's details, then takes you to the tabs, then out of the app.

Every change the TV makes is yours (it carries you as the actor, the same as the phone app), so the timeline on your
other devices shows it.

### Set up sync on the Apple TV

The TV doesn't keep tasks of its own: tvOS gives apps no lasting storage, so the TV keeps only a copy and syncs it with
your other devices through the same **private GitHub gist** your iPhone or Android phone can use (see
[Sync an iPhone or iPad](#sync-an-iphone-or-ipad-with-your-other-devices)). Your computers need GitHub gist sync turned
on too.

1. Open the **Sync** tab. Scan the code with your phone: it opens GitHub's page to make a token that can only use
   gists. Make one (or use the token your phone already syncs with).
2. Select **GitHub token** and type it, or paste it: when a nearby iPhone is signed in to the same Apple Account, it
   offers its keyboard, so you can paste the token there.
3. Leave **Library** as **OneThing** unless your other devices use another name, and choose **Connect**.

The first sync brings everything in before anything of the TV goes out. Then it syncs when you open the app, a few
seconds after a change and every minute while it's open. The token stays in the TV's Keychain; **Turn off sync**
forgets it. If tvOS clears the TV's copy to make room, the TV simply joins again and brings everything back in: the
tasks live on your other devices. Only a change made on the TV that hadn't synced yet would be gone.

## Android TV and Google TV

The Android app runs on TVs too (Android TV, Google TV): it's the same app, and on a TV it opens the living-room screens
the [Apple TV](#apple-tv) has, with the same four tabs: **Now**, **Board**, **Done** and **Sync**. It's in the TV's
list of apps as **One Thing**.

With the remote:

* **Select** on the task marks it done. It asks first (**Mark done** or **Not yet**; a task with open subtasks asks
  whether to mark them done too); then a short celebration plays and the next thing comes up.
* **Down** goes to the focus timer's button and to Up next; select a task there to read it, and mark it done from there.
  Tasks opened from the Board or Done are for reading.
* **Play/Pause** on the **Now** tab starts a focus session on the task shown, pauses it, and carries on. With a task from
  there open to read, it does the same for that task. Many Google TV remotes don't have that button: the one on the
  screen, just above Up next, does the same.
* **Up** goes to the tabs; moving along them shows each one.
* **Back** closes a task's details, then takes you to the tabs, then out of the app.

The TV doesn't notify you: a reminder that went off shows on the task, and your phone tells you about it.

### Set up sync on an Android TV

1. Open the **Sync** tab. Scan the code with your phone: it opens GitHub's page to make a token that can only use
   gists. Make one (or use the token your phone already syncs with).
2. Select **GitHub token** and type it. If your phone is the TV's remote (the Google TV app), you can paste it from the
   phone's keyboard.
3. Leave **Library** as **OneThing** unless your other devices use another name, and choose **Connect**.

The first sync brings everything in before anything of the TV goes out. Then it syncs when you open the app, a few
seconds after a change, every minute while it's open, and every 15 minutes or so when it's closed. The token is kept
encrypted on the TV; **Turn off sync** forgets it, and the tasks stay.

## The server on its own, and the Apple apps from source

```bash
# Web dashboard / API / MCP without the WPF shell (any OS)
dotnet run --project src/OneThing.Web -- --port 5317 --data ./data

# macOS / iOS / Apple TV (on a Mac with Xcode)
cd apple/OneThingKit && swift test
cd apple && brew install xcodegen && xcodegen generate && open OneThing.xcodeproj
# The Apple TV app in the simulator on a made-up board (debug builds only; nothing is saved or synced)
SIMCTL_CHILD_ONETHING_DEMO=1 SIMCTL_CHILD_ONETHING_TAB=board xcrun simctl launch booted app.awesomehq.onething
```

