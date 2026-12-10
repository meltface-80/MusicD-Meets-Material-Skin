// Material's page (MaterialSkin/HTML/material/index.html) loads its scripts and styles with a revision in the address,
// and Lyrion lets browsers and the app's WebView keep those files for a long time. A revision kept by hand was not
// bumped in 1.1.8, so phones went on running the old scripts. Every file the page loads must carry the plugin's
// version, which changes with each release.
const test = require("node:test");
const assert = require("node:assert");
const fs = require("node:fs");
const path = require("node:path");

const page = fs.readFileSync(path.join(__dirname, "../../MaterialSkin/HTML/material/index.html"), "utf8");
const VERSIONED = ['?r=$version\\"', '?r="+LMS_MATERIAL_REVISION'];

// Every script, style sheet or font file under html/ that the page names, with what follows its name.
function assets() {
  const found = [];
  const re = /html\/(?:js|css|font|lib)\/[\w./${}-]+?\.(?:js|css)/g;
  let m;
  while ((m = re.exec(page)) !== null) {
    found.push({ name: m[0], after: page.slice(re.lastIndex, re.lastIndex + 40) });
  }
  return found;
}

test("the page loads Material's scripts and the MusicD ones", () => {
  const names = assets().map((a) => a.name);
  for (const want of ["html/js/material.min.js", "html/js/material-deferred.min.js", "html/js/musicd-away.js",
    "html/js/musicd-sharecard.js", "html/css/musicd-np.css", "html/css/lib.min.css", "html/css/lib-deferred.min.css"]) {
    assert.ok(names.includes(want), want + " is loaded");
  }
});

test("every script and style the page loads carries the plugin's version", () => {
  for (const a of assets()) {
    assert.ok(VERSIONED.some((v) => a.after.startsWith(v)), a.name + " is versioned by the plugin, not by hand: " + a.after);
  }
});

test("the version is defined in every block that prints it, and the page's revision is the plugin's version", () => {
  const blocks = page.split("[% PERL %]").slice(1).map((b) => b.split("[% END %]")[0]);
  const using = blocks.filter((b) => b.includes("$version"));
  assert.ok(using.length >= 2, "the head and the scripts are printed with the version");
  for (const b of using) {
    assert.match(b, /my \$version=Plugins::MaterialSkin::Plugin->getPluginVersion\(\);/);
  }
  assert.ok(page.includes('const LMS_MATERIAL_REVISION=\\"$version\\";'), "LMS_MATERIAL_REVISION is the plugin's version");
  assert.ok(page.indexOf("LMS_MATERIAL_REVISION=") < page.indexOf("html/js/material.min.js"), "it is set before the scripts");
});
