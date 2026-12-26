# Design: what the feedback relay may post

The apps send a note to `issues.awesomehq.app` (its own repository, shared by several apps), which files it as an issue
in this **public** repository. The relay posts what it finds at the top level of the request: `message`, `title`,
`labels`, every `metadata` row, and `contact` as a **Reply-to** row. So the apps no longer send the email or the device
facts there. They go in a separate object:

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

## Today's relay

It ignores top-level fields it doesn't know (`parseSubmission` in its `src/submit.ts`), so nothing private is posted.
It doesn't keep `private` either: **until it's changed, an email someone types is dropped and nobody can reply.**

## The change it needs (before a release that offers a reply)

1. A migration: `ALTER TABLE submissions ADD COLUMN private TEXT;` (JSON).
2. `parseSubmission`: read `private.contact` and `private.metadata` with the rules `contact` and `metadata` have now
   (but drop a bad address instead of refusing the note), and store them in that column only.
3. `issueFor` never gets them. A test: a request with `private` gives an issue whose title, body and labels hold none of it.
4. An owner-only way to read them by reference, for replies: `GET /v1/admin/submissions/{ref}` behind `ADMIN_TOKEN`.
   The issue already shows the `Ref`.
5. `purge` clears the column with the rest (30 days after filing, 90 if it was never filed).
6. The top-level `contact` keeps working for the relay's other apps; those that file into a public repository publish it.
