// The share card's layout (MaterialSkin/HTML/material/html/js/musicd-sharecard.js), measured without a canvas: a
// stand-in font whose letters are each 0.55 of the size wide.
const test = require("node:test");
const assert = require("node:assert");
const C = require("../../MaterialSkin/HTML/material/html/js/musicd-sharecard.js");

const width = (t, weight, size) => String(t).length * size * 0.55;
const card = (over) => C.measure(width, Object.assign({ title: "Kokopelli", artist: "Kosheen", year: "2003", genres: [], source: null }, over));

test("a Material track: album, album artist, year, genres, service", () => {
  const d = C.fromTrack({ album: "Kokopelli (2003)", title: "Wasting My Time", albumartist: "Kosheen", artist: "Sian Evans",
    year: 2003, genres: "Electronic, Trip Hop", url: "qobuz://1234.flac" });
  assert.deepStrictEqual(d, { title: "Kokopelli", artist: "Kosheen", year: "2003", genres: ["Electronic", "Trip Hop"], source: "qobuz" });
  assert.strictEqual(C.fromTrack({ title: "A stream", artist: "X", url: "tidal://9" }).source, "tidal");
  assert.strictEqual(C.fromTrack({ title: "A file", url: "file:///music/a.flac", genre: "Rock" }).source, null);
  assert.deepStrictEqual(C.fromTrack({ genre: "Rock" }).genres, ["Rock"]);
});

test("the plain card is 1200 by 600, the cover inset on the left, the words beside it", () => {
  const l = card();
  assert.strictEqual(l.cardH, C.MIN_H);
  assert.strictEqual(l.artY, (C.MIN_H - C.ART) / 2);
  assert.ok(C.TEXT_X > C.ART_X + C.ART);
  assert.strictEqual(l.metaText, "Released 2003");
  assert.deepStrictEqual(l.title.lines, ["Kokopelli"]);
  assert.deepStrictEqual(l.artist.lines, ["by Kosheen"]);
});

test("the MusicD pill sits in the bottom-right corner, tight round the logo", () => {
  const l = card();
  assert.strictEqual(l.pill.x + l.pill.w, C.CARD_W - C.PILL_EDGE);
  assert.strictEqual(l.pill.y + l.pill.h, l.cardH - C.PILL_EDGE);
  // the logo keeps its proportions (564 x 266) and fills most of the pill
  assert.ok(Math.abs(C.PILL_LOGO_W / C.PILL_LOGO_H - 564 / 266) < 0.02);
  assert.ok(C.PILL_LOGO_H / C.PILL_H >= 0.6);
  assert.ok(C.PILL_W - C.PILL_LOGO_W <= C.PILL_H);
});

test("the service's mark is on the cover's top right, only for Qobuz and TIDAL", () => {
  const q = card({ source: "qobuz" }).badge;
  assert.strictEqual(q.x + C.BADGE, C.ART_X + C.ART - C.BADGE_INSET);
  assert.strictEqual(q.y, card().artY + C.BADGE_INSET);
  assert.ok(card({ source: "tidal" }).badge);
  assert.strictEqual(card({ source: null }).badge, null);
  assert.strictEqual(card({ source: "spotify" }).badge, null);
});

test("genre chips go under the artist, stop short of the pill's column, two rows at most", () => {
  const l = card({ genres: ["Electronic", "Trip Hop", "Drum & Bass", "Breakbeat", "Ambient"] });
  assert.ok(l.chips.length >= 1 && l.chips.length <= 4);
  for (const c of l.chips) assert.ok(c.x + c.w <= C.TEXT_X + C.GENRE_W, c.text);
  assert.ok(l.chips.every((c) => c.y < 2 * (C.CHIP_H + 14)));
  assert.ok(l.genreY > l.textY);
  assert.deepStrictEqual(card({ genres: ["Rock", "Rock", " "] }).chips.map((c) => c.text), ["Rock"]);
});

test("a long title shrinks before it is cut, and the words never run into the pill", () => {
  const long = card({ title: "The Rise and Fall of Ziggy Stardust and the Spiders from Mars (2012 Remaster, Deluxe Edition)", genres: ["Glam Rock", "Art Rock", "Proto-Punk"] });
  assert.ok(long.title.size < 56);
  assert.ok(!long.title.lines.join(" ").endsWith("…"));
  const huge = card({ title: "word ".repeat(60).trim(), artist: "name ".repeat(30).trim(), genres: ["Electronic", "Trip Hop", "Downtempo"] });
  assert.ok(huge.title.lines[huge.title.lines.length - 1].endsWith("…"));
  for (const l of [long, huge]) {
    const last = l.chips.length ? l.genreY + l.chips[l.chips.length - 1].y + C.CHIP_H
      : l.textY + (l.metaText ? 54 : 0) + l.title.lines.length * l.title.lh + 18 + l.artist.lines.length * l.artist.lh;
    assert.ok(last <= l.pill.y - C.PILL_GAP || l.cardH === C.MAX_H, `words end ${last}, pill at ${l.pill.y}`);
    assert.ok(l.cardH >= C.MIN_H && l.cardH <= C.MAX_H);
  }
});

test("Copy over plain http says no, and never copies the card as HTML", async () => {
  const copied = [];
  global.window = {};
  global.navigator = {};
  global.document = { execCommand: (c) => { copied.push(c); return true; } };
  try {
    await assert.rejects(C.copy("data:image/png;base64,AA", "MusicD.png", {}));
    assert.deepStrictEqual(copied, []);
    const sent = [];
    global.window = { NativeReceiver: { npShare: (png, name, how) => sent.push([name, how]) } };
    global.NativeReceiver = global.window.NativeReceiver;
    await C.copy("data:image/png;base64,AA", "MusicD.png", { nativeNpShareC: 1 });
    assert.deepStrictEqual(sent, [["MusicD.png", "C"]]);
  } finally {
    delete global.window; delete global.navigator; delete global.document; delete global.NativeReceiver;
  }
});
