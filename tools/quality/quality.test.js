// @ts-check
"use strict";
/* The gates' own tests: the file-length counting and edit arithmetic, and the Perl gate finding a module that doesn't compile. */
const test = require("node:test");
const assert = require("node:assert");
const fs = require("fs");
const os = require("os");
const path = require("path");
const { countLines, lengthAfter, globToRegExp } = require("./file-length.js");
const { compileErrors } = require("./perl-syntax.js");

test("lines are counted as an editor counts them", () => {
  assert.strictEqual(countLines(""), 0);
  assert.strictEqual(countLines("a"), 1);
  assert.strictEqual(countLines("a\n"), 1);
  assert.strictEqual(countLines("a\nb"), 2);
});

test("an edit's length is worked out before it is made", () => {
  assert.strictEqual(lengthAfter({ content: "a\nb\nc\n" }, ""), 3);
  assert.strictEqual(lengthAfter({ old_string: "b", new_string: "b\nb2" }, "a\nb\n"), 3);
  assert.strictEqual(lengthAfter({}, "a"), null);
});

test("globs", () => {
  assert.ok(globToRegExp("MaterialSkin/**/*.pm").test("MaterialSkin/Away/Helper.pm"));
  assert.ok(globToRegExp("MaterialSkin/**/*.pm").test("MaterialSkin/Plugin.pm"));
  assert.ok(!globToRegExp("android/**/*.kt").test("android/x.kts"));
});

test("the Perl gate finds a module that doesn't compile, and passes one that does", () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), "perlgate-"));
  const bad = path.join(dir, "Bad.pm"), good = path.join(dir, "Good.pm");
  fs.writeFileSync(bad, "package Bad;\nsub x { \n1;\n");
  fs.writeFileSync(good, "package Good;\nuse strict;\nsub x { 1 }\n1;\n");
  assert.ok(compileErrors(bad), "a missing brace is found");
  assert.strictEqual(compileErrors(good), null);
  fs.rmSync(dir, { recursive: true });
});
