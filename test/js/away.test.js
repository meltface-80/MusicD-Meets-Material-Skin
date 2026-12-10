// Away from home, Material lists only the phone's own player (MaterialSkin/HTML/material/html/js/musicd-away.js).
const test = require("node:test");
const assert = require("node:assert");
const { musicdAwayOnly, musicdAwayKeeps } = require("../../MaterialSkin/HTML/material/html/js/musicd-away.js");

const phone = "02:4d:e4:fd:f8:c2", zone = "00:04:20:12:34:56";

test("at home, or in a browser, every player is listed", () => {
  assert.strictEqual(musicdAwayKeeps(zone, { awayOnly: () => "" }), true);
  assert.strictEqual(musicdAwayKeeps(zone, undefined), true);
  assert.strictEqual(musicdAwayKeeps(zone, {}), true);
});

test("away, only the phone's own player", () => {
  const away = { awayOnly: () => phone };
  assert.strictEqual(musicdAwayOnly(away), phone);
  assert.strictEqual(musicdAwayKeeps(phone, away), true);
  assert.strictEqual(musicdAwayKeeps(zone, away), false);
});

test("an app that fails to answer hides nothing", () => {
  assert.strictEqual(musicdAwayKeeps(zone, { awayOnly: () => { throw new Error("gone"); } }), true);
  assert.strictEqual(musicdAwayKeeps(zone, { awayOnly: () => null }), true);
});
