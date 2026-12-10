# CLAUDE.md — working rules for this repo

MusicD meets Material: a visual fork of LMS-Material for Lyrion Music Server
(`MaterialSkin/`, Perl namespace `Plugins::MaterialSkin`, kept so third-party
home-screen integrations still work), plus the **MusicD Material** Android app
(`android/`) with Mallard's away-from-home playback (the phone as a Lyrion
player of its own, over Tailscale).

The habits are Mandarin's and Mallard's (meltface-80/Mandarin,
meltface-80/MusicD-LMS-Remote `CLAUDE.md`), adapted here. Keep the habits,
avoid bloat: no accidental tags, no automatic releases, no cluttered history.

## 1. Branches

- **`main`** is what installs run (`repo.xml` and `dist/` are served from it).
- Work happens on a branch and is merged to `main` as it is finished and
  green (owner, 9 Dec: "merge to main as you go"). Fast-forward or squash; one
  cohesive commit per piece of work, never a "fix typo" trail.

## 2. Update releases: after each piece of work, asked for; always this way

Mandarin's rules (meltface-80/mandarin `CLAUDE.md`, sections 2 to 4) hold here:
never auto-tag, no tag or GitHub release on an ordinary commit or merge,
squash-clean history, the version bumped only when the owner says. Adapted to
this repository (owner, 10 Dec: "This is what you will do from now on for
update releases"):

1. Day-to-day work is merged to `main` as it is finished (section 1), with
   what it changes under `## Unreleased` in CHANGELOG.md. No version change.
   **When the work the owner gave is all finished, it needs a release** of the
   plugin and the app (owner, 10 Dec: "When you complete work like the last
   items I gave you, you'll need to create a new release for the plugin and
   app. If I don't tell you then you must ask."): if the owner has said to
   release, do it (step 2 on); if not, ask them in the report on the finished
   work. Never release unasked, never leave finished work unreleased without
   asking. The signing key is not kept in a session: ask for it with the
   release (step 2), unless the repository's secrets hold it (they do).
2. When the owner asks for a release, it is done on one branch of its own,
   `claude/release-<version>`, cut from `main`:
   - the version everywhere it is shown: `MaterialSkin/install.xml` (keep the
     `100.` prefix, docs/DETAILS.md says why), the app's `versionName` and
     `versionCode` in `android/app/build.gradle.kts` (the same x.y.z), the
     README; `## Unreleased` renamed to the version; README and docs/ brought
     up to date with everything since the last release;
   - `python3 build.py` (the zip in `dist/`, `repo.xml`);
   - the signed APK as `dist/MusicD-Material-<version>.apk`, the previous APK
     removed: built by the **Android release** workflow on the release branch
     (dispatched: `gh api -X POST …/actions/workflows/<id>/dispatches -f
     ref=claude/release-<version>`), signed there with the owner's key from
     the repository's secrets (owner, 10 Dec: all four added), which commits
     it to the release branch (an artifact can't be fetched from a session;
     git can). The key never comes into a session; only if the
     secrets can't be used, the owner gives it for that release and it is
     deleted once the APK is built. Its certificate checked against the last
     release's (`apksigner verify --print-certs`), so it installs over the top;
   - the notes in `dist/notes/` and `dist/release.json`: the app's release
     (`app-v<version>`) first, then the plugin's (`v100.<version>`), marked
     latest; `node tools/release/release.js check` passes.
3. `npm run check` and `cd android && ./gradlew :core:test :app:lintDebug :app:assembleRelease`
   green, then a pull request into `main` that you open, and merge yourself
   once its CI is green (squash).
4. The merge runs **Publish release**: it waits for CI on the merged commit
   (`.github/wait-for-ci.sh`, Mandarin's), then makes the tags and releases
   the request names. Confirm both are up (the app's Settings → App update
   reads them), then tell the owner how to update: the plugin from Lyrion's
   plugin manager and a restart, the app from App update.

## 3. Commits

- Messages say *what* and *why*, no chatter. What each change does goes in
  `CHANGELOG.md` under `## Unreleased`.

## 4. Quality gates (machine-enforced)

- **`npm run check` is green before every push**: the gates (`npm run gates`:
  file length) and the whole suite (`npm test`: Perl tests under `test/perl`,
  the tools' own tests). The Android `:core` tests run with
  `cd android && ./gradlew :core:test :app:lintDebug` (lint errors fail it); CI runs all of it and builds the APK.
  The tests run on a desktop JVM, which is not Android: what differs there (an API Android lacks below 13, the
  loopback being `::1`) is caught by lint and by core's own tests, never assumed.
  The pre-commit hook (`.githooks/`, turned on by the SessionStart hook in
  `.claude/settings.json`) runs the gates. Never `--no-verify`.
- **Files stay under 400 lines** (the watch line; 500 is the cap, 800 for
  tests). A file over the watch line needs an allowance entry in
  `tools/quality/allowance.json`, written by the tool
  (`node tools/quality/file-length.js accept <file>`), never by hand, and that
  entry only ever comes down. Upstream Material's `Plugin.pm` is exempt from
  the cap and shrinks only: new code goes in modules of its own.
- **Never loosen a rule to get green.** A test is never skipped, disabled or
  loosened; find the cause.
- **A test proves something:** break the code once and watch it fail before
  trusting it.

## 5. Lyrion's single thread

Lyrion runs every plugin on ONE thread. Nothing in `MaterialSkin/` may block
it: no `system`, backticks, `waitpid` without `WNOHANG`, blocking socket
reads, `sleep`, or big loops over the library inside a request.

- Work that takes time (transcoding, fetching tracks, the Tailscale engine,
  file hashing) runs in a **helper process**: a `.pl` script under
  `MaterialSkin/Away/Helpers/`, started with `Proc::Background` (Lyrion's own)
  and talked to only through files or a socket Lyrion watches with
  `Slim::Networking::Select` / async HTTP. See `Away/Helper.pm`.
- **No races.** A helper writes its result to `<name>.tmp` and renames it into
  place (rename is atomic), so Lyrion never reads half a file. Each job has
  one owner: a job id is handed out once, a second start for the same key
  reuses the running job instead of starting another, and a stale result
  (from a job that was superseded) is dropped by comparing its job id.
  Timers that can overlap are killed (`Slim::Utils::Timers::killTimers`)
  before they are set again.

## 6. Phone only (owner, 9 Dec)

- The Android app is for phones, and the web page is the phone layout on every screen: Material's desktop layout is
  switched off (`setLayout` in `material.min.js` always picks mobile; the "Application layout" setting is hidden).
- Every UI change is made for the app and the phone web page only. No tablet, desktop or large-screen work until the
  owner asks for another screen size.
