// @ts-check
"use strict";
/*
 * THE RELEASE REQUEST (dist/release.json), checked before the Publish release workflow makes anything of it, and on
 * every `npm test`. A release is made only when the owner asks (CLAUDE.md, "Tags and releases"): the request is written
 * for that release, merged to main in its own pull request, and the workflow publishes what it names, in order.
 *
 *   node tools/release/release.js check      exits 1 with the problems, or prints the plan
 */
const crypto = require("crypto");
const fs = require("fs");
const path = require("path");

const ROOT = path.resolve(__dirname, "..", "..");
const APK = /^dist\/MusicD-Material-(\d+\.\d+\.\d+)\.apk$/;        // the name the app's updater looks for (AppRelease.kt)
const ZIP = /^dist\/MusicD-meets-Material-v(100\.\d+\.\d+\.\d+)\.zip$/;

/**
 * The problems with request [req] (none: an empty list). [read] gives a file's bytes by its path from the repository's
 * root (null: not there); [pluginVersion] is install.xml's; [appVersion] is build.gradle.kts's versionName.
 * @param {any} req @param {(p: string) => Buffer | null} read @param {string} pluginVersion @param {string} appVersion
 */
function problems(req, read, pluginVersion, appVersion) {
  const out = [];
  const list = req && Array.isArray(req.releases) ? req.releases : null;
  if (!list || list.length === 0) return ["no releases listed"];
  const tags = new Set();
  let latest = 0;
  list.forEach((r, i) => {
    const at = `release ${i + 1}${r && r.tag ? ` (${r.tag})` : ""}`;
    if (!r || typeof r.tag !== "string" || !/^[a-z-]*v\d+(\.\d+)+$/.test(r.tag)) { out.push(`${at}: a tag like v1.2.3 or app-v1.2.3`); return; }
    if (tags.has(r.tag)) out.push(`${at}: the tag is listed twice`);
    tags.add(r.tag);
    if (typeof r.title !== "string" || !r.title.trim()) out.push(`${at}: no title`);
    if (typeof r.notes !== "string" || !read(r.notes)) out.push(`${at}: its notes file isn't there`);
    if (r.latest === true) latest++;
    else if (r.latest !== false) out.push(`${at}: latest is true or false`);
    if (!Array.isArray(r.files) || r.files.length === 0) { out.push(`${at}: no files`); return; }
    for (const f of r.files) {
      const data = f && typeof f.path === "string" ? read(f.path) : null;
      if (!data) { out.push(`${at}: ${f && f.path} isn't there`); continue; }
      if (crypto.createHash("sha256").update(data).digest("hex") !== f.sha256) out.push(`${at}: ${f.path} isn't the file its sha256 names`);
      const apk = APK.exec(f.path), zip = ZIP.exec(f.path);
      if (!apk && !zip) out.push(`${at}: ${f.path} is neither the app's APK nor the plugin's zip`);
      if (apk && apk[1] !== appVersion) out.push(`${at}: ${f.path} isn't the app's version (${appVersion})`);
      if (zip && zip[1] !== pluginVersion) out.push(`${at}: ${f.path} isn't the plugin's version (${pluginVersion})`);
    }
  });
  if (latest !== 1) out.push(`exactly one release is marked latest (${latest} are)`);
  return out;
}

/** What the repository says: the request, and the versions it must match. */
function load() {
  const read = (/** @type {string} */ p) => { try { return fs.readFileSync(path.join(ROOT, p)); } catch (e) { return null; } };
  const text = (/** @type {string} */ p) => String(read(p) || "");
  const plugin = (/<version>([^<]+)<\/version>/.exec(text("MaterialSkin/install.xml")) || [])[1] || "";
  const app = (/versionName\s*=\s*"([^"]+)"/.exec(text("android/app/build.gradle.kts")) || [])[1] || "";
  return { req: JSON.parse(text("dist/release.json") || "null"), read, plugin, app };
}

if (require.main === module) {
  const { req, read, plugin, app } = load();
  const bad = problems(req, read, plugin, app);
  if (bad.length) { console.error(bad.map((b) => "release.json: " + b).join("\n")); process.exit(1); }
  for (const r of req.releases) console.log(`${r.tag}${r.latest ? " (latest)" : ""}: ${r.files.map((/** @type {any} */ f) => f.path).join(", ")}`);
}

module.exports = { problems, load };
