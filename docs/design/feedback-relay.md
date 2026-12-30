# Design: what the feedback relay may post, and what it keeps for a reply

The apps send a note to `issues.awesomehq.app` (its own repository, `awesomehq-issues`, shared by several apps), which
files it as an issue in this **public** repository. The email and the device facts go in a separate object:

```json
{
  "message": "…", "title": "Bug · iOS: …", "clientID": "…",
  "labels": ["kind:bug", "platform:ios", "source:button"],
  "metadata": { "Platform": "ios", "App version": "2.0.0 (1)", "Source": "button" },
  "private": {
    "contact": "me@example.com",
    "metadata": { "OS": "iOS 27.0", "Device": "iPhone18,2", "Language": "en-US", "Screen": "440x956" }
  }
}
```

## What the relay does with it

* **Never in an issue:** `private`, and a top-level `contact` from an older app. Metadata an older app sends at the top
  level is shown only for the keys on the app's `publicMetadata` list (here Platform, App version, Source); the rest is
  kept with the private part. No list, or one that can't be read, means none is shown; every key only for an app that says
  `"publicMetadata": "all"`. The issue only says that private details exist. The note's own text is posted as written.
* **Waiting notes keep their terms.** A note is filed only in the repository it was taken for, and shows only metadata that both
  its own list and the app's current one allow. If the app was switched off or points at another repository now, it waits
  (`destination_changed`) until that's put right or the note is 90 days old. Notes taken before migration 0003 show no metadata.
* **Kept encrypted:** AES-256-GCM with the Worker secret `PRIVATE_DETAILS_KEY`, bound to the app and the note's ref, in
  the `private` column. Never logged. What an older relay stored in the clear is encrypted by the scheduled run once the key
  is set (`legacyInClear` in `GET /v1/admin/apps` counts the rest). It can't reach D1's own backups or issues already filed.
* **One note per `clientID`:** the same id with another text, kind or address gets `409 client_id_conflict`, never the first
  note's answer. The apps make a new id once a note was edited, and take a 2xx for an answer only with a `ref`. Filing is at
  least once: a crash between making the issue and storing its number can make a second issue.
* **Answers truthfully:** when an email was sent, `"contact": "kept"` or `"not_kept"` (a bad address, or no key set). The
  note is taken either way. The apps promise nothing unless it says `kept`, so today's relay, which drops `private`,
  makes them say *We couldn’t keep your email, so we can’t reply.*
* **Read by the owner only:** `GET /v1/admin/submissions/{ref}/private` with `ADMIN_TOKEN`; the issue shows the ref. No
  app key can read anything.
* **Deleted** with the relay's copy of the note (30 days after filing, 90 if it was never filed), or at once with
  `DELETE` on the same address.

## Before a release that offers a reply

The relay change is written and tested, not deployed. In this order: set `PRIVATE_DETAILS_KEY`, set `publicMetadata` for
**every** app on the relay (without it their issues lose all metadata), apply migrations 0002 and 0003, deploy, check
that `/v1/health` says `"privateDetails": true` and that this app's `publicMetadata` is set, wait until `legacyInClear` is 0, send one made-up note and
read, then delete, its private part. Only then publish the privacy page and release the apps.

The owner still decides: who may read private details (today the one admin token), how someone asks for theirs to be
deleted, whether 30 days is enough to reply, where the key is backed up, and whether the relay's other apps, which
showed the address in their issues, are fine reading it here instead.
