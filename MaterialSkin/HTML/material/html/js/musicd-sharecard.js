/*
 * musicd-sharecard.js — the Now Playing share card, drawn as a PNG.
 *
 * Mallard's card (meltface-80/MusicD-LMS-Remote public/sharecard-layout.js and sharecard.js) in MusicD meets
 * Material's words: the same layout, with this skin's fonts and text colours, and the MusicD pill in the corner.
 *
 *   +--------------------------------------------------------+
 *   | +-----[Q]+   RELEASED 2003                             |   [Q]: the service's mark (Qobuz, TIDAL) on the
 *   | | cover  |   Album Title                               |   cover's top right; the ground is the cover again,
 *   | | 464px  |   by Artist                                 |   softened, under a dark pane that is the whole card
 *   | |        |   [Electronic] [Trip Hop]                   |   the genres: chips under the artist, two rows at most
 *   | +--------+                                 ( MusicD )  |   the MusicD pill: always the bottom-right corner
 *   +--------------------------------------------------------+
 *
 * 1200 wide, 600 tall unless the words need more. Drawn at twice that, so the card and the pill's lettering stay
 * sharp when the picture is pasted and viewed full size. measure() and fromTrack() need no canvas: they are tested in
 * Node (test/js/sharecard.test.js). Loaded by index.html before Material's deferred code, which calls render() for
 * its "Now Playing" share dialog and copy() for that dialog's Copy button.
 */
var MusicDCard = (function () {
  "use strict";
  var CARD_W = 1200, MIN_H = 600, MAX_H = 1000, SCALE = 2;
  var PAD = 56, ART = 464, ART_R = 18, ART_X = PAD, TEXT_X = ART_X + ART + 44, TEXT_W = CARD_W - PAD - TEXT_X;
  var META_SIZE = 26, META_H = META_SIZE + 4, META_GAP = 24, BLOCK_GAP = 18;
  var TITLE_WEIGHT = 700, TITLE_SIZES = [56, 48, 42, 36, 31, 27], TITLE_LH = 68 / 56;
  var ARTIST_WEIGHT = 400, ARTIST_SIZES = [37, 32, 28, 24, 21], ARTIST_LH = 48 / 37;
  // The genres: the first four, on translucent chips under the artist, a chip that doesn't fit starting the next row.
  var GENRE_MAX = 4, GENRE_SIZE = 28, GENRE_WEIGHT = 600, GENRE_GAP = 24, GENRE_ROWS = 2;
  var CHIP_H = 48, CHIP_PAD = 18, CHIP_GAP = 14, CHIP_R = 10;
  // The MusicD pill, as the side menu wears it but tighter round the logo and big enough to read.
  var LOGO_IMG_W = 564, LOGO_IMG_H = 266;              // images/musicd-card-logo.png, the side menu's logo cropped
  var PILL_H = 80, PILL_LOGO_H = 54, PILL_PAD_X = 24, PILL_EDGE = 32, PILL_GAP = 24, PILL_LINE = 3;
  var PILL_LOGO_W = Math.round(PILL_LOGO_H * LOGO_IMG_W / LOGO_IMG_H);
  var PILL_W = PILL_LOGO_W + PILL_PAD_X * 2;
  var GENRE_W = CARD_W - PILL_EDGE - PILL_W - PILL_GAP - TEXT_X;   // the chips stop short of the pill's column
  // The service's mark on the cover, as Mallard draws it.
  var BADGE = 47, BADGE_INSET = 14, BADGE_ICON = 27, BADGE_R = 13;
  var MARKS = {
    qobuz: { stroke: ["M39.203 39.203A21.43 21.43 0 0 0 45.5 24c0-11.874-9.626-21.5-21.5-21.5S2.5 12.126 2.5 24S12.126 45.5 24 45.5c4.89 0 9.4-1.633 13.012-4.383",
      "M28.873 24A4.873 4.873 0 1 1 19.127 24A4.873 4.873 0 1 1 28.873 24Z", "M32.944 32.944L45.5 45.5"], width: 3.6 },
    tidal: { fill: "M15.2 10.8L24 19.6L15.2 28.4L6.4 19.6ZM32.8 10.8L41.6 19.6L32.8 28.4L24 19.6ZM24 21.2L32.8 30L24 38.8L15.2 30Z" }
  };
  // MusicD meets Material's words: the card's own font, white titles, its greys.
  var FONT = '"Manrope", sans-serif';
  var GROUND = "#0e1012", META_COLOUR = "#7f868d", TITLE_COLOUR = "#ffffff", ARTIST_COLOUR = "#c0c6cc";
  var CHIP_FILL = "rgba(255,255,255,.14)", CHIP_COLOUR = "#eef1f4";
  var LOGO_URL = "/material/html/images/musicd-card-logo.png";

  /** What the card says about a Material track: album (or title), artist, year, genres, the service. */
  function fromTrack(t) {
    t = t || {};
    var title = String(t.album || t.title || "").replace(/\s*\((?:18|19|20)\d{2}\)\s*$/, "").trim();
    var genres = Array.isArray(t.genres) ? t.genres : (t.genres ? String(t.genres).split(/\s*,\s+/) : (t.genre ? [t.genre] : []));
    var url = String(t.url || "").toLowerCase();
    var source = /^qobuz:/.test(url) || url.indexOf("qobuz") !== -1 ? "qobuz" : (/^(tidal|wimp):/.test(url) ? "tidal" : null);
    return { title: title, artist: t.albumartist || t.artist || "", year: t.year ? String(t.year) : "", genres: genres, source: source };
  }

  /** [text] wrapped to maxWidth in maxLines at most; overflow when it didn't all fit, or a word is wider than the column. */
  function wrap(width, text, maxWidth, maxLines) {
    if (!text) return { lines: [], overflow: false };
    var lines = [], cur = "", overflow = false, words = String(text).split(/\s+/);
    for (var i = 0; i < words.length; i++) {
      var cand = cur ? cur + " " + words[i] : words[i];
      if (width(cand) <= maxWidth) { cur = cand; continue; }
      if (cur) lines.push(cur);
      if (lines.length >= maxLines) { cur = ""; overflow = true; break; }
      cur = words[i];
      if (width(cur) > maxWidth) overflow = true;
    }
    if (cur && lines.length < maxLines) lines.push(cur);
    else if (cur) overflow = true;
    return { lines: lines, overflow: overflow };
  }

  /** [text] fitted: each size tried until it fits; only at the smallest is the last line cut with "…". */
  function fit(measureText, text, maxWidth, maxLines, weight, sizes, lhRatio) {
    var r = { lines: [], overflow: false }, size = sizes[0];
    for (var i = 0; i < sizes.length; i++) {
      size = sizes[i];
      r = wrap(function (t) { return measureText(t, weight, size); }, text, maxWidth, maxLines);
      if (!r.overflow) break;
    }
    var lines = r.lines.slice();
    if (r.overflow && lines.length) {
      var last = lines[lines.length - 1];
      while (last.length && measureText(last + "…", weight, size) > maxWidth) last = last.slice(0, -1);
      lines[lines.length - 1] = last.replace(/\s+$/, "") + "…";
    }
    return { lines: lines, size: size, lh: Math.round(size * lhRatio) };
  }

  /** The genre chips as [{ text, x, y, w }]: x from the card's left, y from the chips' top. Empty with none. */
  function genreChips(measureText, genres) {
    var list = [];
    (genres || []).forEach(function (g) {
      var t = g == null ? "" : String(g).trim();
      if (t && list.indexOf(t) < 0 && list.length < GENRE_MAX) list.push(t);
    });
    var w = function (t) { return Math.ceil(measureText(t, GENRE_WEIGHT, GENRE_SIZE)) + CHIP_PAD * 2; };
    var chips = [], x = TEXT_X, row = 0;
    for (var i = 0; i < list.length; i++) {
      var t = list[i];
      if (w(t) > GENRE_W) {
        if (chips.length) break;
        while (t.length && w(t + "…") > GENRE_W) t = t.slice(0, -1);
        t = t.replace(/\s+$/, "") + "…";
      }
      if (x > TEXT_X && x + w(t) > TEXT_X + GENRE_W) { row++; x = TEXT_X; }
      if (row >= GENRE_ROWS) break;
      chips.push({ text: t, x: x, y: row * (CHIP_H + CHIP_GAP), w: w(t) });
      x += w(t) + CHIP_GAP;
    }
    return chips;
  }

  /**
   * The card measured: measureText(text, weight, size) is a width. The cover and the words are each centred against
   * the taller of the two; the card grows (to MAX_H) when the words would run into the pill.
   */
  function measure(measureText, d) {
    var metaText = d.year ? "Released " + d.year : null;
    var title = fit(measureText, d.title, TEXT_W, 4, TITLE_WEIGHT, TITLE_SIZES, TITLE_LH);
    var artist = fit(measureText, d.artist ? "by " + d.artist : "", TEXT_W, 3, ARTIST_WEIGHT, ARTIST_SIZES, ARTIST_LH);
    var wordsH = (metaText ? META_H + META_GAP : 0) + title.lines.length * title.lh + (artist.lines.length ? BLOCK_GAP + artist.lines.length * artist.lh : 0);
    var chips = genreChips(measureText, d.genres);
    var textH = wordsH + (chips.length ? GENRE_GAP + chips[chips.length - 1].y + CHIP_H : 0);
    var headerH = Math.max(ART, textH);
    var cardH = Math.max(MIN_H, headerH + PAD * 2);
    var bottom = function (h) { return Math.round((h - headerH) / 2) + Math.round((headerH - textH) / 2) + textH; };
    var clash = bottom(cardH) - (cardH - PILL_EDGE - PILL_H - PILL_GAP);
    if (clash > 0) cardH = Math.min(MAX_H, cardH + clash * 2);
    var contentY = Math.round((cardH - headerH) / 2);
    var artY = contentY + Math.round((headerH - ART) / 2);
    var textY = contentY + Math.round((headerH - textH) / 2);
    return {
      cardH: cardH, metaText: metaText, title: title, artist: artist, chips: chips, artY: artY, textY: textY,
      genreY: chips.length ? textY + wordsH + GENRE_GAP : null,
      badge: MARKS[d.source] ? { source: d.source, x: ART_X + ART - BADGE_INSET - BADGE, y: artY + BADGE_INSET } : null,
      pill: { x: CARD_W - PILL_EDGE - PILL_W, y: cardH - PILL_EDGE - PILL_H, w: PILL_W, h: PILL_H }
    };
  }

  function roundRect(ctx, x, y, w, h, r) {
    var rr = Math.min(r, w / 2, h / 2);
    ctx.beginPath();
    ctx.moveTo(x + rr, y);
    ctx.arcTo(x + w, y, x + w, y + h, rr);
    ctx.arcTo(x + w, y + h, x, y + h, rr);
    ctx.arcTo(x, y + h, x, y, rr);
    ctx.arcTo(x, y, x + w, y, rr);
    ctx.closePath();
  }

  /** The middle of the image that fills dw x dh. */
  function drawCover(ctx, img, dx, dy, dw, dh) {
    var ir = img.width / img.height, dr = dw / dh, sx, sy, sw, sh;
    if (ir > dr) { sh = img.height; sw = sh * dr; sx = (img.width - sw) / 2; sy = 0; } else { sw = img.width; sh = sw / dr; sx = 0; sy = (img.height - sh) / 2; }
    ctx.drawImage(img, sx, sy, sw, sh, dx, dy, dw, dh);
  }

  /** The ground: the cover drawn tiny and scaled back up (dependable everywhere, unlike ctx.filter's blur), then darkened. */
  function drawGround(ctx, img, w, h) {
    ctx.fillStyle = GROUND;
    ctx.fillRect(0, 0, w, h);
    if (img) {
      var off = document.createElement("canvas");
      off.width = 24;
      off.height = Math.max(1, Math.round(24 * h / w));
      drawCover(off.getContext("2d"), img, 0, 0, off.width, off.height);
      var over = Math.round(w * 0.06);
      ctx.imageSmoothingEnabled = true;
      ctx.drawImage(off, -over, -over, w + over * 2, h + over * 2);
      var foot = ctx.createLinearGradient(0, h * 0.45, 0, h);
      foot.addColorStop(0, "rgba(8,10,13,0)");
      foot.addColorStop(1, "rgba(8,10,13,.55)");
      ctx.fillStyle = "rgba(14,16,18,.5)";
      ctx.fillRect(0, 0, w, h);
      ctx.fillStyle = foot;
      ctx.fillRect(0, 0, w, h);
    }
    ctx.fillStyle = "rgba(14,16,18,.55)";   // the pane: MusicD's greys stay readable on a white sleeve's ground
    ctx.fillRect(0, 0, w, h);
  }

  function drawBadge(ctx, b) {
    var m = MARKS[b.source], k = BADGE_ICON / 48, off = (BADGE - BADGE_ICON) / 2;
    roundRect(ctx, b.x, b.y, BADGE, BADGE, BADGE_R);
    ctx.fillStyle = "rgba(10,14,20,.62)";
    ctx.fill();
    ctx.save();
    ctx.translate(b.x + off, b.y + off);
    ctx.scale(k, k);
    ctx.fillStyle = ctx.strokeStyle = "rgba(255,255,255,.92)";
    if (m.fill) ctx.fill(new Path2D(m.fill), "evenodd");
    (m.stroke || []).forEach(function (p) {
      ctx.lineWidth = m.width; ctx.lineCap = "round"; ctx.lineJoin = "round";
      ctx.stroke(new Path2D(p));
    });
    ctx.restore();
  }

  /** The MusicD pill: a grey outline round the logo, the logo drawn from its full-size picture so it stays crisp. */
  function drawPill(ctx, logo, p) {
    roundRect(ctx, p.x, p.y, p.w, p.h, p.h / 2);
    ctx.fillStyle = "rgba(14,16,18,.45)";
    ctx.fill();
    roundRect(ctx, p.x + PILL_LINE / 2, p.y + PILL_LINE / 2, p.w - PILL_LINE, p.h - PILL_LINE, (p.h - PILL_LINE) / 2);
    ctx.lineWidth = PILL_LINE;
    ctx.strokeStyle = "rgba(255,255,255,.7)";
    ctx.stroke();
    if (!logo) return;
    ctx.save();
    ctx.imageSmoothingEnabled = true;
    ctx.imageSmoothingQuality = "high";
    ctx.globalAlpha = 0.92;
    ctx.drawImage(logo, p.x + (p.w - PILL_LOGO_W) / 2, p.y + (p.h - PILL_LOGO_H) / 2, PILL_LOGO_W, PILL_LOGO_H);
    ctx.restore();
  }

  var logoLoad = null;
  function loadLogo() {
    if (!logoLoad) {
      logoLoad = new Promise(function (resolve) {
        var img = new Image();
        img.onload = function () { resolve(img); };
        img.onerror = function () { logoLoad = null; resolve(null); };
        img.src = LOGO_URL + (typeof LMS_MATERIAL_REVISION !== "undefined" ? "?r=" + LMS_MATERIAL_REVISION : "");
      });
    }
    return logoLoad;
  }

  /** The card for a Material track and its (loaded) cover, on a canvas twice the card's size. */
  function render(track, cover) {
    return loadLogo().then(function (logo) {
      var canvas = document.createElement("canvas");
      var ctx = canvas.getContext("2d");
      var font = function (weight, size) { return weight + " " + size + "px " + FONT; };
      var l = measure(function (t, w, s) { ctx.font = font(w, s); return ctx.measureText(t).width; }, fromTrack(track));
      // setting the size resets the context, so nothing is drawn before it
      canvas.width = CARD_W * SCALE;
      canvas.height = l.cardH * SCALE;
      ctx = canvas.getContext("2d");
      ctx.scale(SCALE, SCALE);
      ctx.textBaseline = "top";
      ctx.textAlign = "left";
      drawGround(ctx, cover, CARD_W, l.cardH);

      ctx.save();
      roundRect(ctx, ART_X, l.artY, ART, ART, ART_R);
      ctx.clip();
      if (cover) drawCover(ctx, cover, ART_X, l.artY, ART, ART);
      else { ctx.fillStyle = "rgba(255,255,255,.06)"; ctx.fillRect(ART_X, l.artY, ART, ART); }
      ctx.restore();
      roundRect(ctx, ART_X + 0.5, l.artY + 0.5, ART - 1, ART - 1, ART_R);
      ctx.lineWidth = 1;
      ctx.strokeStyle = "rgba(0,0,0,.35)";
      ctx.stroke();
      if (l.badge) drawBadge(ctx, l.badge);

      var y = l.textY;
      if (l.metaText) {
        ctx.fillStyle = META_COLOUR;
        ctx.font = font(600, META_SIZE);
        ctx.fillText(l.metaText.toUpperCase(), TEXT_X, y);
        y += META_H + META_GAP;
      }
      ctx.fillStyle = TITLE_COLOUR;
      ctx.font = font(TITLE_WEIGHT, l.title.size);
      l.title.lines.forEach(function (line, i) { ctx.fillText(line, TEXT_X, y + i * l.title.lh); });
      y += l.title.lines.length * l.title.lh + BLOCK_GAP;
      ctx.fillStyle = ARTIST_COLOUR;
      ctx.font = font(ARTIST_WEIGHT, l.artist.size);
      l.artist.lines.forEach(function (line, i) { ctx.fillText(line, TEXT_X, y + i * l.artist.lh); });

      ctx.font = font(GENRE_WEIGHT, GENRE_SIZE);
      ctx.textAlign = "center";
      l.chips.forEach(function (c) {
        roundRect(ctx, c.x, l.genreY + c.y, c.w, CHIP_H, CHIP_R);
        ctx.fillStyle = CHIP_FILL;
        ctx.fill();
        ctx.fillStyle = CHIP_COLOUR;
        ctx.fillText(c.text, c.x + c.w / 2, l.genreY + c.y + (CHIP_H - GENRE_SIZE) / 2);
      });
      ctx.textAlign = "left";
      drawPill(ctx, logo, l.pill);
      return canvas;
    });
  }

  /**
   * The card (a PNG data URL) put on the clipboard. In the app, the app does it (NativeReceiver.npShare with "C", turned
   * on by nativeNpShareC=1); in a browser, the Clipboard API where the page may use it (https), else the copy command on
   * the picture. Resolves when it is copied, rejects when nothing could copy it.
   */
  function copy(dataUrl, name, query) {
    if (query && 1 == query.nativeNpShareC && window.NativeReceiver && NativeReceiver.npShare) {
      NativeReceiver.npShare(dataUrl, name, "C");
      return Promise.resolve();
    }
    if (navigator.clipboard && window.ClipboardItem) {
      var blob = fetch(dataUrl).then(function (r) { return r.blob(); });
      return navigator.clipboard.write([new ClipboardItem({ "image/png": blob })]);
    }
    return new Promise(function (resolve, reject) {
      var box = document.createElement("div"), img = new Image();
      box.contentEditable = "true";
      box.style.cssText = "position:fixed;left:-9999px;top:0;opacity:0";
      img.src = dataUrl;
      box.appendChild(img);
      document.body.appendChild(box);
      var range = document.createRange(), sel = window.getSelection();
      range.selectNode(img);
      sel.removeAllRanges();
      sel.addRange(range);
      var ok = false;
      try { ok = document.execCommand("copy"); } catch (e) { ok = false; }
      sel.removeAllRanges();
      box.remove();
      if (ok) resolve(); else reject(new Error("copy refused"));
    });
  }

  return {
    fromTrack: fromTrack, measure: measure, wrap: wrap, fit: fit, genreChips: genreChips, render: render, copy: copy,
    CARD_W: CARD_W, MIN_H: MIN_H, MAX_H: MAX_H, SCALE: SCALE, PAD: PAD, ART: ART, ART_X: ART_X, TEXT_X: TEXT_X,
    TEXT_W: TEXT_W, GENRE_W: GENRE_W, CHIP_H: CHIP_H, PILL_W: PILL_W, PILL_H: PILL_H, PILL_EDGE: PILL_EDGE,
    PILL_GAP: PILL_GAP, PILL_LOGO_W: PILL_LOGO_W, PILL_LOGO_H: PILL_LOGO_H, BADGE: BADGE, BADGE_INSET: BADGE_INSET
  };
})();

if (typeof module !== "undefined" && module.exports) module.exports = MusicDCard;
