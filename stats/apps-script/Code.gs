/**
 * Daybook analytics: the receiver, the nightly rollup and the dashboard, in one Apps Script bound to the analytics
 * spreadsheet. Design: docs/stats-reporting.md. Deploy steps: stats/apps-script/README.md.
 *
 * doPost(e)          appends one report's rows to plays, ui, sends and errors. Anything invalid is dropped whole and
 *                    still answered "ok": a caller is never told why.
 * setup()            makes the tabs, headers, formats and the nightly trigger. Safe to run again.
 * errorAlert()       the hourly trigger: emails the owner the error rows (crash traces, diagnostics screens) that
 *                    arrived since its last email, if any.
 * rollup()           the nightly trigger: rebuilds `daily` and the Dashboard, and warns by email when the
 *                    spreadsheet grows past CELL_WARNING cells.
 * deleteInstall(id)  removes every row an install sent (a player's deletion request). Also on the sheet's
 *                    "Daybook" menu, which asks for the id.
 *
 * Plain V8 Apps Script, no libraries. Top-level values are `var` so the Node tests (test/) can read them.
 */

// ---------------------------------------------------------------------------------------------------------------
// BEGIN CONSTANTS. The app's tests read the marked lists; keep one item per line, in double quotes.

// Every `id` in PuzzleRegistry.all, then PuzzleRegistry.lab (lab ids start with "test-").
// BEGIN PUZZLE IDS
var PUZZLE_IDS = [
  "sudoku",
  "kings",
  "mambo",
  "pipes",
  "shikaku",
  "mosaic",
  "sets",
  "atoms",
  "snap",
  "lits",
  "tower",
  "words",
  "nonogram",
  "inequality",
  "chess",
  "tents",
  "regions",
  "cages",
  "target",
  "cipher",
  "wordwheel",
  "tally",
  "sand",
  "pointers",
  "dominoes",
  "mines",
  "lamps",
  "codeword",
  "pearls",
  "whoswho",
  "mini",
  "hexwords",
  "dwindle",
  "loop",
  "thermometers",
  "unblock",
  "equation",
  "links",
  "reckon",
  "test-whoswho-table",
  "test-quartets",
];
// END PUZZLE IDS

// BEGIN UI EVENTS
var UI_EVENTS = [
  "mode-daily",
  "mode-random",
  "mode-levels",
  "mode-training",
  "tier-tap",
  "tier-swipe",
  "archive",
  "stats",
  "techniques",
  "settings",
  "rules-sheet",
  "guide-link",
  "hint",
  "show-me",
  "walkthrough-replay",
  "training-start",
  "training-pass",
  "levels-screen",
  "reminder-opened",
];
// END UI EVENTS

var LAB_PREFIX = 'test-';
var SCHEMA = 1;
var TIERS = ['STANDARD', 'HARD', 'EXPERT'];
var TIER_NAMES = ['Standard', 'Hard', 'Expert'];
var MODES = ['daily', 'archive', 'random', 'level'];
var RESULTS = ['solved', 'abandoned', 'lost'];
var PLATFORMS = ['android', 'web'];
var STORES = ['play', 'fdroid', 'web'];
var SCREENS = ['phone', 'tablet', 'wide'];
var LOOKS = ['classic', 'arcade'];
var FONT_SCALES = ['1.0', '1.3', 'larger'];
var WALKTHROUGHS = ['finished', 'skipped', 'none'];
var FROM_VALUES = ['home', 'three', 'next-puzzle', 'easier-daily', 'harder-daily', 'random', 'another', 'easier',
  'harder', 'archive', 'level', 'next-in-level', 'calendar', 'resume'];
var NEXT_VALUES = ['next-puzzle', 'easier-daily', 'harder-daily', 'random', 'another', 'easier', 'harder',
  'next-in-level', 'next-level', 'done', 'home', 'left', ''];

var MAX_BODY_BYTES = 64 * 1024;
var MAX_PLAYS = 200;
var MAX_UI = 200;
var MAX_ERRORS = 5;
var MAX_TRACE = 8000;
var MAX_INT = 1000000000;

var CELL_WARNING = 2000000;
var WARN_EVERY_DAYS = 7;
var ROLLUP_HOUR = 3;
var ALERT_LINES = 20; // errors rows an alert email lists one by one

// END CONSTANTS
// ---------------------------------------------------------------------------------------------------------------

// Tabs. `text` lists the columns stored as plain text, so Sheets never turns "2026-12-07", "1.0" or a game id
// like "1234e567..." into a date or a number.
var TABS = {
  plays: {
    headers: ['received', 'install', 'seq', 'game', 'app', 'platform', 'store', 'puzzle', 'tier', 'mode', 'board',
      'played', 'hour', 'result', 'seconds', 'moves', 'hints', 'fallbacks', 'taught', 'undos', 'restarts', 'first',
      'walkthrough', 'three', 'from', 'next', 'shared'],
    text: ['received', 'install', 'game', 'app', 'platform', 'store', 'puzzle', 'tier', 'mode', 'board', 'played',
      'result', 'taught', 'walkthrough', 'from', 'next'],
  },
  ui: {
    headers: ['received', 'install', 'date', 'event', 'count'],
    text: ['received', 'install', 'date', 'event'],
  },
  sends: {
    headers: ['received', 'install', 'app', 'platform', 'store', 'plays', 'language', 'screen', 'look', 'dark',
      'reducedMotion', 'fontScale', 'reminder', 'streak', 'levels', 'trainingPassed'],
    text: ['received', 'install', 'app', 'platform', 'store', 'language', 'screen', 'look', 'fontScale'],
  },
  errors: {
    headers: ['received', 'install', 'app', 'platform', 'at', 'puzzle', 'trace'],
    text: ['received', 'install', 'app', 'platform', 'at', 'puzzle', 'trace'],
  },
  daily: {
    headers: ['date', 'puzzle', 'tier', 'mode', 'store', 'plays', 'solved', 'abandoned', 'lost', 'installs',
      'medianSecondsSolved', 'p90SecondsSolved', 'hintsPerPlay', 'fallbacksPerPlay', 'firstBoards',
      'walkthroughsFinished', 'walkthroughsSkipped', 'threeBoards'],
    text: ['date', 'puzzle', 'tier', 'mode', 'store'],
  },
};
var RAW_TABS = ['plays', 'ui', 'sends', 'errors'];
var DASHBOARD = 'Dashboard';

// ===============================================================================================================
// Receiving

function doPost(e) {
  try {
    var body = e && e.postData ? e.postData.contents : null;
    var rows = parseReport_(body, nowIso_());
    if (rows) {
      var lock = LockService.getScriptLock();
      lock.waitLock(20000);
      try {
        appendReport_(SpreadsheetApp.getActiveSpreadsheet(), rows);
      } finally {
        lock.releaseLock();
      }
    }
  } catch (err) {
    console.error('doPost: ' + err);
  }
  return ContentService.createTextOutput('ok');
}

/** A browser opening the URL sees the same answer as a caller: nothing to learn here. */
function doGet() {
  return ContentService.createTextOutput('ok');
}

/**
 * Checks a report and turns it into rows, one array per tab in its header order, or null if anything in it is
 * invalid (the whole report is then dropped).
 */
function parseReport_(body, received) {
  if (typeof body !== 'string' || utf8Length_(body) > MAX_BODY_BYTES) return null;
  var p;
  try {
    p = JSON.parse(body);
  } catch (err) {
    return null;
  }
  if (!isObject_(p) || p.schema !== SCHEMA) return null;
  if (!isUuid_(p.install) || !isAppVersion_(p.app) || !oneOf_(p.platform, PLATFORMS) || !oneOf_(p.store, STORES)) {
    return null;
  }
  var s = p.send;
  if (!isObject_(s)) return null;
  if (!isLanguage_(s.language) || !oneOf_(s.screen, SCREENS) || !oneOf_(s.look, LOOKS) || !isBool_(s.dark) ||
      !isBool_(s.reducedMotion) || !oneOf_(s.fontScale, FONT_SCALES) || !isBool_(s.reminder) ||
      !isCount_(s.streak) || !isCount_(s.levels) || !isCount_(s.trainingPassed)) {
    return null;
  }
  var plays = listOf_(p.plays, MAX_PLAYS);
  var ui = listOf_(p.ui, MAX_UI);
  var errors = listOf_(p.errors, MAX_ERRORS);
  if (!plays || !ui || !errors) return null;

  var out = { plays: [], ui: [], sends: [], errors: [] };
  for (var i = 0; i < plays.length; i++) {
    var r = plays[i];
    if (!isObject_(r) || !isGameId_(r.game) || !isCount_(r.seq) || !oneOf_(r.puzzle, PUZZLE_IDS) ||
        !oneOf_(r.tier, TIERS) || !oneOf_(r.mode, MODES) || !isBoard_(r.board) || !isDate_(r.played) ||
        !isHour_(r.hour) || !oneOf_(r.result, RESULTS) || !isCount_(r.seconds) || !isCount_(r.moves) ||
        !isCount_(r.hints) || !isCount_(r.fallbacks) || !isTaught_(r.taught) || !isCount_(r.undos) ||
        !isCount_(r.restarts) || !isBool_(r.first) || !oneOf_(r.walkthrough, WALKTHROUGHS) || !isBool_(r.three) ||
        !oneOf_(r.from, FROM_VALUES) || !oneOf_(r.next, NEXT_VALUES) || !isBool_(r.shared)) {
      return null;
    }
    out.plays.push([received, p.install, r.seq, r.game, p.app, p.platform, p.store, r.puzzle, r.tier, r.mode,
      r.board, r.played, r.hour, r.result, r.seconds, r.moves, r.hints, r.fallbacks, r.taught, r.undos, r.restarts,
      r.first, r.walkthrough, r.three, r.from, r.next, r.shared]);
  }
  for (var j = 0; j < ui.length; j++) {
    var u = ui[j];
    if (!isObject_(u) || !isDate_(u.date) || !oneOf_(u.event, UI_EVENTS) || !isCount_(u.count) || u.count < 1) {
      return null;
    }
    out.ui.push([received, p.install, u.date, u.event, u.count]);
  }
  for (var k = 0; k < errors.length; k++) {
    var x = errors[k];
    if (!isObject_(x) || !isInstant_(x.at) || !(x.puzzle === '' || oneOf_(x.puzzle, PUZZLE_IDS)) ||
        typeof x.trace !== 'string' || x.trace.length > MAX_TRACE) {
      return null;
    }
    out.errors.push([received, p.install, p.app, p.platform, x.at, x.puzzle, plainText_(x.trace)]);
  }
  out.sends.push([received, p.install, p.app, p.platform, p.store, out.plays.length, s.language, s.screen, s.look,
    s.dark, s.reducedMotion, s.fontScale, s.reminder, s.streak, s.levels, s.trainingPassed]);
  return out;
}

function appendReport_(ss, rows) {
  for (var i = 0; i < RAW_TABS.length; i++) {
    var name = RAW_TABS[i];
    if (rows[name].length) appendRows_(ensureTab_(ss, name), TABS[name], rows[name]);
  }
}

/** One setNumberFormats and one setValues per tab. */
function appendRows_(sheet, tab, rows) {
  var start = sheet.getLastRow() + 1;
  var short = start + rows.length - 1 - sheet.getMaxRows();
  if (short > 0) sheet.insertRowsAfter(sheet.getMaxRows(), short);
  var formatRow = tab.headers.map(function (h) { return tab.text.indexOf(h) >= 0 ? '@' : 'General'; });
  var formats = rows.map(function () { return formatRow; });
  var range = sheet.getRange(start, 1, rows.length, tab.headers.length);
  range.setNumberFormats(formats);
  range.setValues(rows);
}

// --- checks ---------------------------------------------------------------------------------------------------

function isObject_(v) { return v !== null && typeof v === 'object' && !Array.isArray(v); }
function isBool_(v) { return v === true || v === false; }
function oneOf_(v, list) { return typeof v === 'string' && list.indexOf(v) >= 0; }
function isCount_(v) { return typeof v === 'number' && Number.isInteger(v) && v >= 0 && v <= MAX_INT; }
function isHour_(v) { return isCount_(v) && v <= 23; }
function isUuid_(v) {
  return typeof v === 'string' && /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/.test(v);
}
function isGameId_(v) { return typeof v === 'string' && /^[0-9a-f]{16}$/.test(v); }
function isAppVersion_(v) { return typeof v === 'string' && /^\d{1,4}\.\d{1,4}\.\d{1,7}$/.test(v); }
function isLanguage_(v) { return typeof v === 'string' && v.length <= 35 && /^[A-Za-z]{2,3}([-_][A-Za-z0-9]{1,8})*$/.test(v); }
function isTaught_(v) { return typeof v === 'string' && v.length <= 4000 && /^([a-z0-9_-]+(,[a-z0-9_-]+)*)?$/.test(v); }
/** A daily or archive board's date, a level number, or blank (random). */
function isBoard_(v) { return v === '' || isDate_(v) || (typeof v === 'string' && /^[1-9][0-9]{0,5}$/.test(v)); }

/** A real calendar date, YYYY-MM-DD, 2020 to 2099. */
function isDate_(v) {
  if (typeof v !== 'string' || !/^20[2-9][0-9]-[0-9]{2}-[0-9]{2}$/.test(v)) return false;
  var t = dayNumber_(v);
  return dateOf_(t) === v;
}

/** YYYY-MM-DDTHH:MM:SSZ with a real date and time. */
function isInstant_(v) {
  if (typeof v !== 'string') return false;
  var m = /^(\d{4}-\d{2}-\d{2})T(\d{2}):(\d{2}):(\d{2})Z$/.exec(v);
  return !!m && isDate_(m[1]) && +m[2] <= 23 && +m[3] <= 59 && +m[4] <= 59;
}

function listOf_(v, max) {
  if (v === undefined || v === null) return [];
  return Array.isArray(v) && v.length <= max ? v : null;
}

function utf8Length_(s) {
  var n = 0;
  for (var i = 0; i < s.length; i++) {
    var c = s.charCodeAt(i);
    if (c < 0x80) n += 1;
    else if (c < 0x800) n += 2;
    else if (c >= 0xd800 && c <= 0xdbff) { n += 4; i++; }
    else n += 3;
  }
  return n;
}

/** A trace starting with = + - or @ would be read as a formula; the apostrophe keeps it text. */
function plainText_(s) { return /^[=+\-@]/.test(s) ? "'" + s : s; }

// --- dates (day numbers count days since 1970-01-01, UTC, so no time zone can shift them) ---------------------

function dayNumber_(date) {
  return Math.floor(Date.UTC(+date.slice(0, 4), +date.slice(5, 7) - 1, +date.slice(8, 10)) / 86400000);
}
function dateOf_(day) { return new Date(day * 86400000).toISOString().slice(0, 10); }
function addDays_(date, n) { return dateOf_(dayNumber_(date) + n); }
/** The Monday of the week holding this date. */
function weekOf_(date) {
  var d = dayNumber_(date);
  var weekday = (d + 3) % 7; // 1970-01-01 was a Thursday; Monday is 0
  return dateOf_(d - weekday);
}
function nowIso_() { return new Date().toISOString().replace(/\.\d{3}Z$/, 'Z'); }
function today_() { return Utilities.formatDate(new Date(), Session.getScriptTimeZone(), 'yyyy-MM-dd'); }

// ===============================================================================================================
// Setup

function setup() {
  var ss = SpreadsheetApp.getActiveSpreadsheet();
  RAW_TABS.concat(['daily']).forEach(function (name) { ensureTab_(ss, name); });
  if (!ss.getSheetByName(DASHBOARD)) ss.insertSheet(DASHBOARD);
  var spare = ss.getSheetByName('Sheet1');
  if (spare && spare.getLastRow() === 0 && ss.getSheets().length > 1) ss.deleteSheet(spare);

  var hasTrigger = ScriptApp.getProjectTriggers().some(function (t) { return t.getHandlerFunction() === 'rollup'; });
  if (!hasTrigger) ScriptApp.newTrigger('rollup').timeBased().everyDays(1).atHour(ROLLUP_HOUR).create();
  var hasAlert = ScriptApp.getProjectTriggers().some(function (t) { return t.getHandlerFunction() === 'errorAlert'; });
  if (!hasAlert) ScriptApp.newTrigger('errorAlert').timeBased().everyHours(1).create();
}

/**
 * The tab, made with its header row (frozen, bold) and text columns if it is missing or empty. A new tab is cut to
 * its columns and two rows, so an empty spreadsheet is a few hundred cells, not 26,000 a tab.
 */
function ensureTab_(ss, name) {
  var tab = TABS[name];
  var sheet = ss.getSheetByName(name) || ss.insertSheet(name);
  if (sheet.getLastRow() > 0) return sheet;
  var width = tab.headers.length;
  fitSheet_(sheet, 2, width);
  sheet.getRange(1, 1, 1, width).setValues([tab.headers]).setFontWeight('bold');
  sheet.setFrozenRows(1);
  var formats = [tab.headers.map(function (h) { return tab.text.indexOf(h) >= 0 ? '@' : 'General'; })];
  sheet.getRange(2, 1, 1, width).setNumberFormats(formats);
  return sheet;
}

/** Inserts or deletes rows and columns until the sheet is exactly rows x cols. */
function fitSheet_(sheet, rows, cols) {
  var r = sheet.getMaxRows();
  if (r < rows) sheet.insertRowsAfter(r, rows - r);
  else if (r > rows) sheet.deleteRows(rows + 1, r - rows);
  var c = sheet.getMaxColumns();
  if (c < cols) sheet.insertColumnsAfter(c, cols - c);
  else if (c > cols) sheet.deleteColumns(cols + 1, c - cols);
}

// ===============================================================================================================
// Deletion on request

function onOpen() {
  SpreadsheetApp.getUi().createMenu('Daybook')
    .addItem('Delete an install\'s rows...', 'deleteInstallPrompt')
    .addItem('Rebuild daily and Dashboard now', 'rollup')
    .addToUi();
}

function deleteInstallPrompt() {
  var ui = SpreadsheetApp.getUi();
  var answer = ui.prompt('Delete an install', 'The install ID the player quoted from Settings:', ui.ButtonSet.OK_CANCEL);
  if (answer.getSelectedButton() !== ui.Button.OK) return;
  ui.alert(deleteInstall(answer.getResponseText()));
}

/** Removes every row this install sent from plays, ui, sends and errors. Returns what it removed. */
function deleteInstall(id) {
  var install = String(id || '').trim().toLowerCase();
  if (!isUuid_(install)) return 'Not an install ID: ' + id;
  var ss = SpreadsheetApp.getActiveSpreadsheet();
  var lock = LockService.getScriptLock();
  lock.waitLock(30000);
  var removed = [];
  try {
    RAW_TABS.forEach(function (name) {
      var sheet = ss.getSheetByName(name);
      removed.push(name + ' ' + (sheet ? deleteRowsWhere_(sheet, 'install', install) : 0));
    });
  } finally {
    lock.releaseLock();
  }
  var summary = 'Removed rows for ' + install + ': ' + removed.join(', ') + '. Run rollup() to rebuild the summaries.';
  console.log(summary);
  return summary;
}

/** Deletes rows whose `column` equals `value`, bottom up, one deleteRows per run of neighbouring rows. */
function deleteRowsWhere_(sheet, column, value) {
  var last = sheet.getLastRow();
  if (last < 2) return 0;
  var values = sheet.getRange(1, 1, last, sheet.getLastColumn()).getValues();
  var col = values[0].indexOf(column);
  if (col < 0) return 0;
  var hits = [];
  for (var r = 1; r < values.length; r++) if (String(values[r][col]) === value) hits.push(r + 1);
  if (!hits.length) return 0;
  // A sheet must keep a row below its frozen header.
  if (sheet.getMaxRows() - hits.length <= 1) sheet.insertRowsAfter(sheet.getMaxRows(), 1);
  var i = hits.length - 1;
  while (i >= 0) {
    var end = hits[i];
    var start = end;
    while (i > 0 && hits[i - 1] === start - 1) { start--; i--; }
    sheet.deleteRows(start, end - start + 1);
    i--;
  }
  return hits.length;
}
