# Privacy

One Thing keeps your tasks on your devices: markdown files in a folder you own. There's no account and no telemetry.
The apps only talk to the services you switch on (sync, connectors, an AI model you add) and, when you choose to
send a note, to our feedback relay. The same words are on the website at
<https://onething.awesomehq.app/privacy>.

## Your tasks

Your tasks, notes and pictures stay in your tasks folder and in the app's data folder on your computer or phone.
Nothing from them is sent to us, unless you type it into a feedback note yourself. Sync, connectors and AI apps only see
what you connect them to. On a computer, sync is on by itself when OneDrive or iCloud Drive is there (it uses your own
account); everything else, and sync on a phone or a TV, is off until you switch it on.

Sync through GitHub uses a gist that GitHub calls *secret*: it isn't listed or searchable, but anyone who has its link can open it,
and it isn't encrypted there. One Thing asks GitHub right before each write and stops when it says the gist is public; one made public in
that very moment can still get that write, and One Thing then says so. Turning that sync off on a computer takes that computer's
tasks out of the gist. If the gist can't be reached then, One Thing says so and tries again while it runs; what it can't reach stays
there. On a phone or a TV, turning it off only forgets the token. GitHub keeps a gist's earlier versions until you delete the gist,
so to be sure that nothing is left there, delete it on GitHub.

## Send feedback

**Send feedback** (Settings, the menus, a shake on a phone; the **Send feedback** extra) sends a note to the people
who make One Thing. It's only sent when you press **Send**.

What's sent:

* **Your note** and the kind you picked (Bug, Idea or Other).
* **Your email, only if you type one**, so we can reply. You don't need to, and it's posted publicly with your note.
* **Coarse facts about the app**: the platform (iOS, iPadOS, Android, macOS, Windows, Linux), the app version, the
  system version, the device model (for example `iPhone17,1` or `Pixel 9`; in the Mac app, the Mac's model such as
  `Mac15,3`; elsewhere on a computer, the processor type such as `arm64`), your language, the screen size (not from the
  Mac app's own sheet), and how you opened the sheet: `button` (a button or a menu), `shake` (a
  shake on a phone), `page` (a link on a web page) or `qr` (a QR code).

What's never sent: your tasks or anything in them, your name, any user, install or advertising id, your IP address as
data, your location, screenshots or logs.

Where it goes: the note goes to `issues.awesomehq.app`, a small relay that files it as an issue on One Thing's GitHub
repository ([shahabmokhtari/todo-tracker](https://github.com/shahabmokhtari/todo-tracker/issues)). **That repository
is public: anyone can read your note there, and your email if you added one, with the kind of note, the platform, the app
version, how you opened the sheet and a reference number.** The issue's title has your note's first line in it. The sheet says so before you
send. Leave out anything private: what you write in the note itself is posted as you wrote it, an email address or a name
included.

A public email can be seen, copied and written to by anyone, search engines and spammers included. If you don't want that, leave it
empty: your note is read all the same. To ask us to take down a note or an email you sent, use
[Support](https://awesomehq.app/support/?app=one-thing); copies others made before then are out of our hands.

Your system version, device model, language and screen size are not posted. They go to the relay in a separate part that is
never put in the issue.

The relay keeps your IP address only in memory, to limit how many notes can be sent a minute. It deletes its own copy of the
note, with your email if you added one, 30 days after filing it (90 days if it couldn't be filed); backups of its database
that our hosting provider keeps can hold them for a limited time after that. The issue stays on GitHub until it's deleted there. The web app and the Windows and Linux apps send the note through One Thing on your computer;
the phone and Mac apps send it themselves. None of them use a GitHub account or token.

What it's used for: support (reading your note and, if you gave an email, replying) and making the app work better.
It's not used for tracking or advertising. The note isn't tied to an account or an id; if you type your email, it's
kept with that note and those facts, so together they can say who you are.

Don't want it at all? Nothing is sent unless you write a note and press **Send**. On the web and desktop apps you can
also turn off **Send feedback** in **Settings › Extras**, which takes it out of every window. On a phone, **Shake to
send feedback** in Settings only stops a shake from opening the sheet; the **Send feedback** button stays.

## Store privacy labels

What the store forms should say, from the above (One Thing collects nothing else):

| Store | Answer |
| --- | --- |
| **App Store** (App Privacy) | *Data Linked to You* (all three: a typed email arrives with the note and the facts, and Apple asks for one answer per type): **Contact Info › Email Address** (optional), **User Content › Customer Support** (the feedback note) and **Diagnostics › Other Diagnostic Data** (app and system version, device model, language, screen size). Purpose: App Functionality only (it includes customer support). Not used for tracking. The email and the note are posted publicly, which the sheet says before **Send**. The app's `PrivacyInfo.xcprivacy` says the same. |
| **Google Play** (Data safety) | Collected, not shared (the person sends the note and the email themselves, after the sheet says that both are posted publicly): **Personal info › Email address** (optional; App functionality) and **App activity › Other user-generated content** (the note; App functionality), plus **App info and performance › Diagnostics** (App functionality). Sent over HTTPS. Users can choose not to send any (and to leave the email out). |
