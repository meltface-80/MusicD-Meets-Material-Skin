#!/usr/bin/env node
// @ts-check
"use strict";
/*
 * The Perl gate: every module and helper of this repository's own (MaterialSkin/Away.pm, MaterialSkin/Away/) compiles, against the stand-ins
 * for Lyrion's modules in test/perl/lib, on the perl that runs the tests. Upstream Material's modules need the whole of
 * Lyrion to compile, so they are left to Lyrion; new code goes under Away/, where this gate reaches it.
 *
 *   node tools/quality/perl-syntax.js            check, exit 1 on any failure
 */
const fs = require("fs");
const path = require("path");
const { spawnSync } = require("child_process");

const ROOT = path.resolve(__dirname, "..", "..");
const DIRS = ["MaterialSkin/Away"];
const FILES = ["MaterialSkin/Away.pm"];
const LIB = path.join(ROOT, "test", "perl", "lib");

/** Every .pm and .pl under [dir], sorted. @param {string} dir @returns {string[]} */
function perlFiles(dir) {
  const full = path.join(ROOT, dir);
  if (!fs.existsSync(full)) return [];
  /** @type {string[]} */
  const out = [];
  for (const e of fs.readdirSync(full, { withFileTypes: true })) {
    const rel = path.posix.join(dir, e.name);
    if (e.isDirectory()) out.push(...perlFiles(rel));
    else if (/\.p[ml]$/.test(e.name)) out.push(rel);
  }
  return out.sort();
}

/** The compile errors of [file], or null when it compiles. @param {string} file */
function compileErrors(file) {
  // -I the repository's root parent so Plugins::MaterialSkin::Away::X resolves to MaterialSkin/Away/X.pm.
  const r = spawnSync("perl", ["-I", LIB, "-I", path.join(ROOT, "test", "perl", "inc"), "-c", file], { cwd: ROOT, encoding: "utf8" });
  return r.status === 0 ? null : (r.stderr || r.stdout || `exit ${r.status}`).trim();
}

function main() {
  const files = [...FILES.filter((f) => fs.existsSync(path.join(ROOT, f))), ...DIRS.flatMap(perlFiles)];
  let bad = 0;
  for (const f of files) {
    const err = compileErrors(f);
    if (err) { bad++; console.log(`${f}:\n${err}\n`); }
  }
  if (!bad) return 0;
  console.log(`perl-syntax: ${bad} of ${files.length} files do not compile`);
  return 1;
}

if (require.main === module) process.exitCode = main();

module.exports = { perlFiles, compileErrors };
