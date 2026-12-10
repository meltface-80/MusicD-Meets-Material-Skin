/**
 * AWAY FROM HOME, THE PLAYERS MATERIAL LISTS (owner, 10 Dec: Mallard drops the home zones when away). The MusicD app
 * says, through window.NativeReceiver.awayOnly(), the one player to list while the phone is away from home: its own
 * (the zones at home can't be heard from there). At home, in a browser, or with no player of the phone's own, it says
 * nothing and every player is listed. material.min.js asks musicdAwayKeeps() for each player in Lyrion's list, and
 * leaves out players on other servers while away (musicdAwayOnly()).
 */
"use strict";

/** The only player to list while away (its id), or "" for all of them. */
function musicdAwayOnly(receiver) {
  var r = receiver !== undefined ? receiver : (typeof window !== "undefined" ? window.NativeReceiver : undefined);
  try {
    return r && r.awayOnly ? String(r.awayOnly() || "") : "";
  } catch (e) {
    return "";
  }
}

/** Whether the player [id] is listed now. */
function musicdAwayKeeps(id, receiver) {
  var only = musicdAwayOnly(receiver);
  return !only || only === id;
}

if (typeof module !== "undefined") module.exports = { musicdAwayOnly: musicdAwayOnly, musicdAwayKeeps: musicdAwayKeeps };
