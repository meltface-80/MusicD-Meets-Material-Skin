// @ts-check
"use strict";
/* The release request's checks (release.js), on made-up files. The repository's own is checked by the Publish release workflow. */
const test = require("node:test");
const assert = require("node:assert");
const crypto = require("crypto");
const { problems } = require("./release.js");

const apk = Buffer.from("an apk"), zip = Buffer.from("a zip");
const sha = (/** @type {Buffer} */ b) => crypto.createHash("sha256").update(b).digest("hex");
const files = /** @type {Record<string, Buffer>} */ ({
  "dist/MusicD-Material-1.2.3.apk": apk, "dist/MusicD-meets-Material-v100.1.2.3.zip": zip, "dist/notes/a.md": Buffer.from("notes"),
});
const read = (/** @type {string} */ p) => files[p] || null;
const good = () => ({ releases: [
  { tag: "app-v1.2.3", title: "App", notes: "dist/notes/a.md", latest: false, files: [{ path: "dist/MusicD-Material-1.2.3.apk", sha256: sha(apk) }] },
  { tag: "v100.1.2.3", title: "Plugin", notes: "dist/notes/a.md", latest: true, files: [{ path: "dist/MusicD-meets-Material-v100.1.2.3.zip", sha256: sha(zip) }] },
] });
const check = (/** @type {any} */ req) => problems(req, read, "100.1.2.3", "1.2.3");

test("a request for the app and the plugin, the plugin latest, passes", () => {
  assert.deepStrictEqual(check(good()), []);
});

test("a file that isn't the one its sha256 names is refused", () => {
  const r = good();
  r.releases[0].files[0].sha256 = sha(Buffer.from("something else"));
  assert.match(check(r).join("\n"), /isn't the file its sha256 names/);
});

test("versions must be the ones the repository builds", () => {
  assert.match(problems(good(), read, "100.1.2.4", "1.2.3").join("\n"), /isn't the plugin's version/);
  assert.match(problems(good(), read, "100.1.2.3", "1.2.4").join("\n"), /isn't the app's version/);
});

test("exactly one latest, tags once each, every file there and named as the updater expects", () => {
  const two = good(); two.releases[0].latest = true;
  assert.match(check(two).join("\n"), /exactly one release is marked latest \(2/);
  const twice = good(); twice.releases[1].tag = "app-v1.2.3";
  assert.match(check(twice).join("\n"), /listed twice/);
  const gone = good(); gone.releases[0].files[0].path = "dist/MusicD-Material-9.9.9.apk";
  assert.match(check(gone).join("\n"), /isn't there/);
  files["dist/app.apk"] = apk;
  const named = good(); named.releases[0].files[0].path = "dist/app.apk";
  assert.match(check(named).join("\n"), /neither the app's APK nor the plugin's zip/);
  assert.deepStrictEqual(check({ releases: [] }), ["no releases listed"]);
});
