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

## 2. Tags and releases: only when asked

- Never auto-tag. No workflow, hook or script creates a tag or GitHub release
  on an ordinary commit or merge.
- When the owner asks for a release: write `dist/release.json` (tags, titles,
  notes in `dist/notes/`, files with their sha256, one marked latest) in a pull
  request of its own; merging it to `main` is what publishes (the Publish
  release workflow). `node tools/release/release.js check` must pass. The
  signed APK sits in `dist/` beside the plugin's zip; the previous one is
  removed when the next goes in.
- A plugin release is `MaterialSkin/install.xml`'s version (keep the `100.`
  prefix, docs/DETAILS.md explains why), then `python3 build.py`, committing
  `MaterialSkin/`, `dist/` and `repo.xml` together.

## 3. Commits

- Messages say *what* and *why*, no chatter. What each change does goes in
  `CHANGELOG.md` under `## Unreleased`.

## 4. Quality gates (machine-enforced)

- **`npm run check` is green before every push**: the gates (`npm run gates`:
  file length) and the whole suite (`npm test`: Perl tests under `test/perl`,
  the tools' own tests). The Android `:core` tests run with
  `cd android && ./gradlew :core:test`; CI runs all of it and builds the APK.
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
