# Design: what the feedback relay posts, and what it doesn't

The apps send a note to `issues.awesomehq.app` (its own repository, `awesomehq-issues`, shared by several apps), which
files it as an issue in this **public** repository. Everything at the top level is public; `private` never is:

```json
{
  "message": "…", "title": "Bug · iOS: …", "contact": "me@example.com", "clientID": "…",
  "labels": ["kind:bug", "platform:ios", "source:button"],
  "metadata": { "Platform": "ios", "App version": "2.0.0 (1)", "Source": "button" },
  "private": { "metadata": { "OS": "iOS 27.0", "Device": "iPhone18,2", "Language": "en-US", "Screen": "440x956" } }
}
```

## The email is public

* **Optional, and said so.** The field is labelled **Email (optional)**. The notice above it and the line under it say that anyone
  can see the email on GitHub. Without one, `contact` is left out.
* **In the issue** it's the `Reply-to` row, so whoever answers sees it there. The relay deletes its own copy 30 days after filing; the
  issue keeps it until someone deletes the issue (an edit leaves it in the issue's edit history).
* **Checked in the app first.** The relay answers `400 bad_contact`, refusing the whole note, for anything that isn't an address
  (or is longer than 254). The apps' rule is a little stricter (`contacts` in `tests/fixtures/feedback.json`), so the person is
  asked to fix it or leave it empty, and nothing is sent until then.
* **Never in a debug build's log**, public or not.

## What isn't posted

* **`private`**: the relay ignores what it doesn't know, so today the device facts are dropped there, neither posted nor kept.
* **What the note's own text says is posted as written.**

## Answers

* A 2xx counts only with a `ref`: a Wi-Fi's sign-in page answers 200 too.
* The relay keeps one note per `clientID`; the apps make a new id once the kind, the text or the email was edited after a try.
  A `409` means that the id is another note's.

## If the relay ever keeps emails private

An earlier design kept the email encrypted on the relay and never posted it. That isn't what the apps say or do now: a relay
that treated `contact` as private would make their words untrue. Change the apps' words, `docs/privacy.md`, the website's privacy
page and the store answers together with it.
