// Plugins' custom actions in Material's own bundles (upstream 6.4.4-6.5.0, ported into MusicD's 6.4.2 Material): the
// functions are taken out of the shipped material.min.js / material-deferred.min.js and run here on stand-ins.
const test = require("node:test");
const assert = require("node:assert");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");

const JS = path.join(__dirname, "../../MaterialSkin/HTML/material/html/js");
const MAIN = fs.readFileSync(path.join(JS, "material.min.js"), "utf8");
const DEFERRED = fs.readFileSync(path.join(JS, "material-deferred.min.js"), "utf8");

// The source of [start] up to its closing brace (or, for a var, its semicolon), skipping strings and comments.
function cut(src, start) {
  const at = src.indexOf(start);
  assert.notStrictEqual(at, -1, "not in the bundle: " + start);
  if (start.startsWith("var ")) {
    return src.slice(at, src.indexOf(";", at) + 1);
  }
  let depth = 0, quote = null;
  for (let k = src.indexOf("{", at); k < src.length; k++) {
    const c = src[k];
    if (quote) {
      if (c === "\\") { k++; } else if (c === quote) { quote = null; }
    } else if (c === "/" && src[k + 1] === "/") {
      k = src.indexOf("\n", k);
    } else if (c === "/" && src[k + 1] === "*") {
      k = src.indexOf("*/", k) + 1;
    } else if (c === '"' || c === "'" || c === "`") {
      quote = c;
    } else if (c === "{") {
      depth++;
    } else if (c === "}" && --depth === 0) {
      return src.slice(at, k + 1);
    }
  }
  throw new Error("unclosed: " + start);
}

// Values made in the page (its arrays aren't this file's Array), as plain ones; and data made inside the page.
const plain = (v) => JSON.parse(JSON.stringify(v));
const inPage = (p, v) => vm.runInContext("(" + JSON.stringify(v) + ")", p);

function page({ file, plugins } = {}) {
  const emitted = [];
  const ctx = {
    lmsOptions: { lang: "en" }, location: { hostname: "192.168.1.2" }, window: { location: { hostname: "192.168.1.2" }, console },
    bus: { $emit: (e) => emitted.push(e) }, emitted, LMS_MATERIAL_REVISION: "1",
    STD_ITEM_ONLINE_ARTIST: 300, STD_ITEM_ONLINE_ALBUM: 301, DIVIDER: "divider", CUSTOM_ACTIONS: "custom",
    originalId: (id) => id,
  };
  vm.createContext(ctx);
  for (const part of ["var customActions", "function translate(", "function initCustomActions(", "function getSectionActions(",
                      "var NO_ALL_PLAYER_ACTIONS", "function getCustomActions(", "var ACTION_KEYS", "function doReplacements("]) {
    vm.runInContext(cut(MAIN, part), ctx);
  }
  for (const part of ["function addDivider(", "function browseRespOnlineCustomActions("]) {
    vm.runInContext(cut(DEFERRED, part), ctx);
  }
  vm.runInContext("var itemCustomActs = {" + cut(MAIN, "itemCustomActs:function(") + "}.itemCustomActs;", ctx);
  ctx.customActions = file && inPage(ctx, file);
  ctx.pluginCustomActions = plugins && inPage(ctx, plugins);
  return ctx;
}

const LISTEN = { title: "Add to Listen Later", icon: "playlist_add", lmscommand: ["listenlater", "addctx", "name:$ALBUMNAME", "artist:$ARTISTNAME", "svc:$SERVICE"] };
const WISH = { title: "Add to Wish List", svg: "cart", lmscommand: ["listenlater", "addctx", "list:wish"] };

test("a plugin's registered actions are offered, after the user's own and without repeating a title", () => {
  const mine = { title: "Search Discogs", weblink: "https://www.discogs.com/search?q=$ALBUMNAME" };
  const p = page({ file: { "online-album": [mine, { title: "Add to Listen Later", icon: "x" }] }, plugins: { "online-album": [LISTEN, WISH] } });
  const got = p.getCustomActions("online-album", false, undefined, true);
  assert.deepStrictEqual(plain(got.map((a) => a.title)), ["Search Discogs", "Add to Listen Later", "Add to Wish List"]);
  assert.strictEqual(got[1].icon, "x", "the user's file wins");
});

test("with no actions.json at all, a plugin's actions still come", () => {
  const p = page({ plugins: { "online-album": [LISTEN] } });
  assert.deepStrictEqual(plain(p.getCustomActions("online-album", false).map((a) => a.title)), ["Add to Listen Later"]);
});

test("pinned actions are the user's only", () => {
  const p = page({ file: { pinned: [{ title: "Mine" }] }, plugins: { pinned: [{ title: "Plugin's" }] } });
  assert.deepStrictEqual(plain(p.getCustomActions("pinned", false).map((a) => a.title)), ["Mine"]);
});

test("a Qobuz New Releases album gets the actions, with its name, artist and service for the command", () => {
  const p = page({ plugins: { "online-album": [LISTEN, WISH] } });
  const item = { title: "BEAT'EM ALL", subtitle: "SHIBUUYA! (2026)", menu: ["play"], image: "x.jpg" };
  const resp = {};
  const divider = p.browseRespOnlineCustomActions(item, "qobuz", resp, false, true, false, false, false);
  assert.deepStrictEqual(item.menu, ["play", "divider", "custom"]);
  assert.strictEqual(divider, true);
  assert.deepStrictEqual(plain(resp.itemCustomActions.map((a) => a.title)), ["Add to Listen Later", "Add to Wish List"]);
  assert.strictEqual(p.doReplacements(LISTEN.lmscommand.join(" "), undefined, item),
    "listenlater addctx name:BEAT'EM ALL artist:SHIBUUYA! (2026) svc:qobuz");
  assert.strictEqual(p.doReplacements("$SUBTITLE", undefined, item), "SHIBUUYA! (2026)");
});

test("an online album, artist and track take their own kind of actions", () => {
  const p = page({ plugins: { "online-artist": [{ title: "Artist thing" }], "online-track": [{ title: "Track thing" }] } });
  for (const [item, track, want] of [[{ stdItem: 300 }, false, "Artist thing"], [{}, true, "Track thing"]]) {
    const resp = {};
    item.menu = [];
    p.browseRespOnlineCustomActions(item, "qobuz", resp, false, false, track, false, false);
    assert.deepStrictEqual(plain(resp.itemCustomActions.map((a) => a.title)), [want]);
  }
});

test("a plugin's own list can hide the generic actions: an empty <command>-album", () => {
  const p = page({ plugins: { "online-album": [LISTEN], "listenlater-album": [] } });
  const item = { title: "Kept", menu: ["play"] };
  const resp = {};
  p.browseRespOnlineCustomActions(item, "listenlater", resp, false, true, false, false, false);
  assert.deepStrictEqual(item.menu, ["play"]);
  assert.strictEqual(resp.itemCustomActions, undefined);
});

test("no actions on favourites, the apps list, or items that can't be played", () => {
  const p = page({ plugins: { "online-album": [LISTEN] } });
  for (const [played, fav, appsTop] of [[true, true, false], [true, false, true], [false, false, false]]) {
    const item = { title: "x", menu: [] };
    p.browseRespOnlineCustomActions(item, "qobuz", {}, false, played, false, fav, appsTop);
    assert.deepStrictEqual(item.menu, []);
  }
});

test("the plugins' list arriving after actions.json still reaches the page (it emits too)", async () => {
  const p = page();
  let answer;
  p.lmsCommand = () => new Promise((resolve) => { answer = resolve; });
  p.axios = { get: () => Promise.resolve({ data: "({})" }) };
  vm.runInContext("initCustomActions()", p);
  await new Promise((r) => setImmediate(r));
  answer({ data: { result: { actions: JSON.stringify({ track: [LISTEN] }) } } });
  await new Promise((r) => setImmediate(r));
  assert.deepStrictEqual(p.emitted, ["customActions", "customActions"]);
  assert.deepStrictEqual(plain(p.getCustomActions("track", false).map((a) => a.title)), ["Add to Listen Later"]);
});

test("a home screen row takes its list's actions from the list's header", () => {
  const p = page();
  const items = [{ header: true }, { ihe: true }, { header: true, ihe: 1, itemCustomActions: [LISTEN] }, { ihe: true }];
  const view = inPage(p, { itemCustomActions: [], isTop: true, items });
  assert.deepStrictEqual(plain(p.itemCustomActs.call(view, view.items[3], 3)), [LISTEN]);
  assert.strictEqual(p.itemCustomActs.call(view, view.items[1], 1), undefined, "the first list has none");
  const list = inPage(p, { itemCustomActions: [WISH], isTop: false, items });
  assert.deepStrictEqual(plain(p.itemCustomActs.call(list, list.items[3], 3)), [WISH], "a list page uses its own");
});
