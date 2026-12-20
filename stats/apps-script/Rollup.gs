/**
 * The nightly rollup: dedupes plays, rebuilds `daily` and the Dashboard tab, and warns when the spreadsheet grows.
 * Shares one global scope with Code.gs (Apps Script loads every .gs file of a project together).
 *
 * The Dashboard holds values, never formulas: every table on it is worked out here, in memory, from the raw tabs,
 * and its charts read those tables. Lab puzzles (ids starting "test-") are left out of `daily` and every table but
 * the last.
 *
 * Windows: "last 30 days" and "last 90 days" count back from the rollup's date (Australia/Sydney) by the player's
 * own `played` date; reports and crashes by the date they were received (UTC).
 */

var RESULT_RANK = { abandoned: 1, lost: 2, solved: 3 };
var BOOL_COLUMNS = ['first', 'three', 'shared', 'dark', 'reducedMotion', 'reminder'];
var MIN_SAMPLE = 5;          // plays (or solves) a tier needs before the tier ladder compares it
var SPIKE_MIN_PLAYS = 5;     // board spikes: plays a board needs
var SPIKE_FACTOR = 2;        // ... its abandon rate over the puzzle-tier's 30-day rate, at least this many times
var SPIKE_POINTS = 20;       // ... and at least this many percentage points above it
var CHART_ROWS = 18;         // a panel with a chart takes at least this many rows, so charts never overlap
var CHART_COLS = 9;          // spare columns right of the tables, where the charts sit
var PATTERNS = ['tier ladder', 'puzzle sweep', "Today's three only", 'one favourite', 'levels', 'mixed',
  'too few boards'];

function rollup() {
  rollupAt_(today_());
}

/** The rollup as of `today` (YYYY-MM-DD). Separate from rollup() so tests can pin the date. */
function rollupAt_(today) {
  var ss = SpreadsheetApp.getActiveSpreadsheet();
  var games = dedupePlays_(readRows_(ss, 'plays'));
  var main = games.filter(function (g) { return !isLab_(g.puzzle); });
  var lab = games.filter(function (g) { return isLab_(g.puzzle); });
  var daily = dailyRows_(main);
  writeTable_(ensureTab_(ss, 'daily'), TABS.daily.headers, daily);
  var panels = dashboardPanels_(today, main, lab, readRows_(ss, 'ui'), readRows_(ss, 'sends'),
    readRows_(ss, 'errors'));
  writeDashboard_(ss, panels, today);
  warnIfLarge_(ss, today);
}

function isLab_(puzzle) { return String(puzzle).indexOf(LAB_PREFIX) === 0; }

// --- reading --------------------------------------------------------------------------------------------------

/** A tab's rows as objects keyed by its headers, typed: text, numbers and booleans. Blank rows are skipped. */
function readRows_(ss, name) {
  var sheet = ss.getSheetByName(name);
  if (!sheet || sheet.getLastRow() < 2) return [];
  var values = sheet.getRange(1, 1, sheet.getLastRow(), sheet.getLastColumn()).getValues();
  var headers = values[0].map(String);
  var text = TABS[name].text;
  var out = [];
  for (var r = 1; r < values.length; r++) {
    var row = values[r];
    if (row.every(function (v) { return v === '' || v === null; })) continue;
    var o = {};
    for (var c = 0; c < headers.length; c++) {
      var h = headers[c];
      var v = row[c];
      if (BOOL_COLUMNS.indexOf(h) >= 0) o[h] = v === true || String(v).toUpperCase() === 'TRUE';
      else if (text.indexOf(h) >= 0) o[h] = cellText_(v);
      else o[h] = Number(v) || 0;
    }
    out.push(o);
  }
  return out;
}

/** Text from a cell; a date Sheets made of a text cell anyway goes back to YYYY-MM-DD. */
function cellText_(v) {
  if (Object.prototype.toString.call(v) === '[object Date]') {
    return Utilities.formatDate(v, Session.getScriptTimeZone(), 'yyyy-MM-dd');
  }
  return v === null || v === undefined ? '' : String(v);
}

/**
 * One row per game: the best result it reached (solved over lost over abandoned), and of equal results the one
 * received last. So a board abandoned in one report and solved in a later one counts once, as solved, and a row
 * sent twice counts once.
 */
function dedupePlays_(plays) {
  var best = Object.create(null);
  var order = [];
  plays.forEach(function (p) {
    if (!p.game) return;
    var b = best[p.game];
    if (!b) {
      best[p.game] = p;
      order.push(p.game);
      return;
    }
    var rp = RESULT_RANK[p.result] || 0;
    var rb = RESULT_RANK[b.result] || 0;
    if (rp > rb || (rp === rb && p.received > b.received)) best[p.game] = p;
  });
  return order.map(function (g) { return best[g]; });
}

// --- daily ----------------------------------------------------------------------------------------------------

/** One row per (played date, puzzle, tier, mode, store), in TABS.daily.headers order. */
function dailyRows_(games) {
  var groups = groupBy_(games, function (g) { return [g.played, g.puzzle, g.tier, g.mode, g.store].join('|'); });
  var keys = Object.keys(groups).sort(function (a, b) { return compareDailyKeys_(a.split('|'), b.split('|')); });
  return keys.map(function (k) {
    var list = groups[k];
    var parts = k.split('|');
    var solvedSeconds = list.filter(isSolved_).map(function (g) { return g.seconds; });
    return [parts[0], parts[1], parts[2], parts[3], parts[4],
      list.length,
      countIf_(list, isSolved_),
      countIf_(list, function (g) { return g.result === 'abandoned'; }),
      countIf_(list, function (g) { return g.result === 'lost'; }),
      distinct_(list.map(function (g) { return g.install; })).length,
      blankIfNull_(median_(solvedSeconds)),
      blankIfNull_(percentile_(solvedSeconds, 0.9)),
      round_(sum_(list, 'hints') / list.length, 3),
      round_(sum_(list, 'fallbacks') / list.length, 3),
      countIf_(list, function (g) { return g.first; }),
      countIf_(list, function (g) { return g.walkthrough === 'finished'; }),
      countIf_(list, function (g) { return g.walkthrough === 'skipped'; }),
      countIf_(list, function (g) { return g.three; })];
  });
}

function compareDailyKeys_(a, b) {
  if (a[0] !== b[0]) return a[0] < b[0] ? -1 : 1;
  var orders = [PUZZLE_IDS, TIERS, MODES, STORES];
  for (var i = 0; i < orders.length; i++) {
    var d = orders[i].indexOf(a[i + 1]) - orders[i].indexOf(b[i + 1]);
    if (d) return d;
  }
  return 0;
}

/** Replaces a tab's rows below the header, and cuts the tab to fit. */
function writeTable_(sheet, headers, rows) {
  fitSheet_(sheet, Math.max(rows.length + 1, 2), headers.length);
  sheet.getRange(1, 1, sheet.getMaxRows(), headers.length).clearContent();
  sheet.getRange(1, 1, 1, headers.length).setValues([headers]);
  if (rows.length) {
    var range = sheet.getRange(2, 1, rows.length, headers.length);
    range.setNumberFormats(cellFormats_(rows));
    range.setValues(rows);
  }
}

/** Plain text for every string cell, so Sheets never reads "2026-12-07" or "1.0" as a date or a number. */
function cellFormats_(grid) {
  return grid.map(function (row) {
    return row.map(function (v) { return typeof v === 'string' ? '@' : 'General'; });
  });
}

// --- small helpers --------------------------------------------------------------------------------------------

function isSolved_(g) { return g.result === 'solved'; }
function countIf_(list, f) { var n = 0; list.forEach(function (x) { if (f(x)) n++; }); return n; }
function sum_(list, field) { var n = 0; list.forEach(function (x) { n += x[field] || 0; }); return n; }
function distinct_(list) {
  var seen = Object.create(null);
  var out = [];
  list.forEach(function (v) { if (!seen[v]) { seen[v] = true; out.push(v); } });
  return out;
}
function groupBy_(list, keyOf) {
  var groups = Object.create(null);
  list.forEach(function (x) { var k = keyOf(x); (groups[k] = groups[k] || []).push(x); });
  return groups;
}
function round_(x, places) { var f = Math.pow(10, places); return Math.round(x * f) / f; }
function pct_(a, b) { return b ? round_(100 * a / b, 1) : ''; }
function blankIfNull_(v) { return v === null ? '' : v; }
function sortedNumbers_(list) { return list.slice().sort(function (a, b) { return a - b; }); }
/** The middle value, or the mean of the two middle values. */
function median_(list) {
  if (!list.length) return null;
  var s = sortedNumbers_(list);
  var m = Math.floor(s.length / 2);
  return s.length % 2 ? s[m] : (s[m - 1] + s[m]) / 2;
}
/** Nearest rank: the smallest value with at least p of the list at or below it. */
function percentile_(list, p) {
  if (!list.length) return null;
  var s = sortedNumbers_(list);
  return s[Math.max(0, Math.ceil(p * s.length) - 1)];
}
function mainPuzzles_() { return PUZZLE_IDS.filter(function (id) { return !isLab_(id); }); }
function since_(games, today, days) {
  var from = addDays_(today, -(days - 1));
  return games.filter(function (g) { return g.played >= from; });
}
function receivedSince_(rows, today, days) {
  var from = addDays_(today, -(days - 1));
  return rows.filter(function (r) { return r.received.slice(0, 10) >= from; });
}
function tierIndex_(t) { return TIERS.indexOf(t); }
function compareVersions_(a, b) {
  var x = String(a).split('.').map(Number);
  var y = String(b).split('.').map(Number);
  for (var i = 0; i < Math.max(x.length, y.length); i++) {
    var d = (x[i] || 0) - (y[i] || 0);
    if (d) return d;
  }
  return 0;
}

// --- play patterns --------------------------------------------------------------------------------------------

/**
 * Sorts one player's boards (any order; sorted here by `seq`) into a pattern. The rules, first match wins:
 *   too few boards      fewer than 3 boards
 *   levels              at least half the boards are level boards
 *   Today's three only  every board was one of that day's three
 *   tier ladder         at least 2 steps, and at least 40% of steps, go one tier up on the same puzzle
 *                       (Standard then Hard, Hard then Expert)
 *   puzzle sweep        at least 60% of steps move to another puzzle on the same tier, over 3 or more puzzles
 *   one favourite       one puzzle is at least 60% of the boards
 *   mixed               anything else
 * A step is a board and the next one the player started.
 */
function playPattern_(boards) {
  var list = boards.slice().sort(function (a, b) { return a.seq - b.seq; });
  var n = list.length;
  if (n < 3) return 'too few boards';
  if (countIf_(list, function (g) { return g.mode === 'level'; }) * 2 >= n) return 'levels';
  if (list.every(function (g) { return g.three; })) return "Today's three only";
  var steps = n - 1;
  var ladder = 0;
  var sweep = 0;
  for (var i = 1; i < n; i++) {
    var a = list[i - 1];
    var b = list[i];
    if (a.puzzle === b.puzzle && tierIndex_(b.tier) === tierIndex_(a.tier) + 1) ladder++;
    if (a.puzzle !== b.puzzle && a.tier === b.tier) sweep++;
  }
  if (ladder >= 2 && ladder / steps >= 0.4) return 'tier ladder';
  var puzzles = groupBy_(list, function (g) { return g.puzzle; });
  var counts = Object.keys(puzzles).map(function (p) { return puzzles[p].length; });
  if (sweep / steps >= 0.6 && counts.length >= 3) return 'puzzle sweep';
  if (Math.max.apply(null, counts) / n >= 0.6) return 'one favourite';
  return 'mixed';
}

// --- the Dashboard's tables -----------------------------------------------------------------------------------

/**
 * Each panel: title, an optional note, header, rows, and optionally chart {type, cols, stacked}, redColumn (an
 * index whose text is drawn red) and gradient [first, last] (columns shaded white to red, 0 to 100).
 */
function dashboardPanels_(today, games, lab, ui, sends, errors) {
  var g30 = since_(games, today, 30);
  var g90 = since_(games, today, 90);
  var ui30 = ui.filter(function (u) { return u.date >= addDays_(today, -29); });
  return [
    headlinePanel_(games, sends, today),
    popularityPanel_(g30),
    tierLadderPanel_(g90),
    heatMapPanel_(g30),
    spikesPanel_(games, today),
    hintsPanel_(g90),
    newPlayersPanel_(games),
    retentionPanel_(sends, today),
    levelsPanel_(games),
    settingsPanel_(receivedSince_(sends, today, 30)),
    errorsPanel_(errors, today),
    threePanel_(g30),
    threeByPuzzlePanel_(g30),
    modesPanel_(g30, games, ui30),
    afterSolvePanel_(g30),
    fromPanel_(g30),
    transitionsPanel_(g30),
    patternsPanel_(g30),
    uiPanel_(ui30),
    labPanel_(lab),
  ];
}

function headlinePanel_(games, sends, today) {
  function column(days) {
    var g = since_(games, today, days);
    var share = function (f) { return pct_(countIf_(g, f), g.length); };
    return [
      g.length,
      share(isSolved_),
      distinct_(g.map(function (x) { return x.install; })).length,
      receivedSince_(sends, today, days).length,
      share(function (x) { return x.store === 'play'; }),
      share(function (x) { return x.store === 'fdroid'; }),
      share(function (x) { return x.platform === 'android'; }),
      share(function (x) { return x.platform === 'web'; }),
    ];
  }
  var labels = ['Plays', 'Solve rate %', 'Players active', 'Reports received', 'Plays from Play %',
    'Plays from F-Droid or elsewhere %', 'Plays on Android %', 'Plays on the web %'];
  var seven = column(7);
  var thirty = column(30);
  return {
    title: '1. Headline',
    header: ['', 'Last 7 days', 'Last 30 days'],
    rows: labels.map(function (l, i) { return [l, seven[i], thirty[i]]; }),
  };
}

function popularityPanel_(g30) {
  var rows = mainPuzzles_().map(function (id) {
    var mine = g30.filter(function (g) { return g.puzzle === id; });
    var byMode = MODES.map(function (m) { return countIf_(mine, function (g) { return g.mode === m; }); });
    return [id].concat(byMode, [mine.length]);
  });
  rows.sort(function (a, b) { return b[5] - a[5]; });
  return {
    title: '2. Popularity: plays by puzzle and mode, last 30 days',
    header: ['puzzle', 'daily', 'archive', 'random', 'level', 'total'],
    rows: rows,
    chart: { type: 'BAR', cols: 5, stacked: true },
  };
}

function tierStats_(list) {
  var solved = list.filter(isSolved_);
  return {
    plays: list.length,
    solveRate: pct_(solved.length, list.length),
    solved: solved.length,
    median: median_(solved.map(function (g) { return g.seconds; })),
  };
}

function tierLadderPanel_(g90) {
  var rows = [];
  mainPuzzles_().forEach(function (id) {
    var mine = g90.filter(function (g) { return g.puzzle === id; });
    if (!mine.length) return;
    var t = TIERS.map(function (tier) { return tierStats_(mine.filter(function (g) { return g.tier === tier; })); });
    var flags = [];
    for (var i = 1; i < TIERS.length; i++) {
      var lo = t[i - 1];
      var hi = t[i];
      if (lo.plays >= MIN_SAMPLE && hi.plays >= MIN_SAMPLE && hi.solveRate > lo.solveRate) {
        flags.push(TIER_NAMES[i] + ' solved more often than ' + TIER_NAMES[i - 1]);
      }
      if (lo.solved >= MIN_SAMPLE && hi.solved >= MIN_SAMPLE && hi.median < lo.median) {
        flags.push(TIER_NAMES[i] + ' quicker than ' + TIER_NAMES[i - 1]);
      }
    }
    rows.push([id].concat(
      t.map(function (x) { return x.plays; }),
      t.map(function (x) { return x.solveRate; }),
      t.map(function (x) { return blankIfNull_(x.median); }),
      [flags.join('; ')]));
  });
  return {
    title: '3. Tier ladder, last 90 days',
    note: 'Median seconds are over solved boards. Flagged where a harder tier is solved more often or quicker than ' +
      'the one below it, once each has ' + MIN_SAMPLE + ' plays (or solves, for time).',
    header: ['puzzle', 'Standard plays', 'Hard plays', 'Expert plays', 'Standard solve %', 'Hard solve %',
      'Expert solve %', 'Standard median s', 'Hard median s', 'Expert median s', 'flag'],
    rows: rows,
    redColumn: 10,
  };
}

function abandonRate_(list) {
  var solved = countIf_(list, isSolved_);
  var abandoned = countIf_(list, function (g) { return g.result === 'abandoned'; });
  return pct_(abandoned, solved + abandoned);
}

function heatMapPanel_(g30) {
  var rows = [];
  mainPuzzles_().forEach(function (id) {
    var mine = g30.filter(function (g) { return g.puzzle === id; });
    if (!mine.length) return;
    rows.push([id].concat(TIERS.map(function (tier) {
      return abandonRate_(mine.filter(function (g) { return g.tier === tier; }));
    })));
  });
  return {
    title: '4. Abandon heat map: abandoned / (solved + abandoned) %, last 30 days',
    header: ['puzzle', 'Standard', 'Hard', 'Expert'],
    rows: rows,
    gradient: [1, 3],
  };
}

function spikesPanel_(games, today) {
  var from = addDays_(today, -29);
  var daily = games.filter(function (g) {
    return (g.mode === 'daily' || g.mode === 'archive') && isDate_(g.board) && g.board >= from;
  });
  var base = groupBy_(daily, function (g) { return g.puzzle + '|' + g.tier; });
  var boards = groupBy_(daily, function (g) { return g.board + '|' + g.puzzle + '|' + g.tier; });
  var rows = [];
  Object.keys(boards).forEach(function (k) {
    var list = boards[k];
    if (list.length < SPIKE_MIN_PLAYS) return;
    var parts = k.split('|');
    var rate = abandonRate_(list) || 0;
    var baseRate = abandonRate_(base[parts[1] + '|' + parts[2]]) || 0;
    if (rate > SPIKE_FACTOR * baseRate && rate - baseRate >= SPIKE_POINTS) {
      rows.push([parts[0], parts[1], parts[2], list.length,
        countIf_(list, function (g) { return g.result === 'abandoned'; }), rate, baseRate]);
    }
  });
  rows.sort(function (a, b) { return a[0] === b[0] ? b[5] - a[5] : (a[0] < b[0] ? 1 : -1); });
  return {
    title: '5. Board spikes: daily boards of the last 30 days given up on far more than usual',
    note: 'At least ' + SPIKE_MIN_PLAYS + ' plays, an abandon rate over ' + SPIKE_FACTOR + 'x the puzzle and ' +
      "tier's rate over the same 30 days and at least " + SPIKE_POINTS + ' points above it. Archive plays of a ' +
      'daily board count. Regenerate the board from its date.',
    header: ['board', 'puzzle', 'tier', 'plays', 'abandoned', 'abandon %', 'puzzle-tier 30-day %'],
    rows: rows,
  };
}

function hintsPanel_(g90) {
  var rows = [];
  mainPuzzles_().forEach(function (id) {
    TIERS.forEach(function (tier) {
      var list = g90.filter(function (g) { return g.puzzle === id && g.tier === tier; });
      if (!list.length) return;
      var solved = list.filter(isSolved_);
      var hints = sum_(list, 'hints');
      var taught = Object.create(null);
      list.forEach(function (g) {
        if (g.taught) g.taught.split(',').forEach(function (t) { taught[t] = (taught[t] || 0) + 1; });
      });
      var top = Object.keys(taught).sort(function (a, b) { return taught[b] - taught[a] || (a < b ? -1 : 1); })
        .slice(0, 3).map(function (t) { return t + ' x' + taught[t]; }).join(', ');
      rows.push([id, tier, list.length, solved.length,
        solved.length ? round_(sum_(solved, 'hints') / solved.length, 2) : '',
        round_(hints / list.length, 2), pct_(sum_(list, 'fallbacks'), hints), top]);
    });
  });
  return {
    title: '6. Hints, last 90 days',
    note: 'Fallback % is of hints. Compare with the rates docs/TEACHING.md measures on synthetic walks.',
    header: ['puzzle', 'tier', 'plays', 'solved', 'hints per solve', 'hints per play', 'fallback %',
      'techniques hinted most'],
    rows: rows,
  };
}

function newPlayersPanel_(games) {
  var rows = [];
  mainPuzzles_().forEach(function (id) {
    var first = games.filter(function (g) { return g.puzzle === id && g.first; });
    if (!first.length) return;
    var wt = function (w) { return countIf_(first, function (g) { return g.walkthrough === w; }); };
    rows.push([id, first.length, pct_(countIf_(first, isSolved_), first.length), wt('finished'), wt('skipped'),
      wt('none')]);
  });
  return {
    title: '7. New players: first boards, all time',
    header: ['puzzle', 'first boards', 'first board solved %', 'walkthrough finished', 'walkthrough skipped',
      'no walkthrough'],
    rows: rows,
  };
}

function retentionPanel_(sends, today) {
  var days = Object.create(null);
  sends.forEach(function (s) {
    if (!s.install) return;
    (days[s.install] = days[s.install] || []).push(s.received.slice(0, 10));
  });
  var cohorts = Object.create(null);
  Object.keys(days).forEach(function (install) {
    var first = days[install].slice().sort()[0];
    (cohorts[weekOf_(first)] = cohorts[weekOf_(first)] || []).push(install);
  });
  var rows = Object.keys(cohorts).sort().slice(-26).map(function (week) {
    var members = cohorts[week];
    var row = [week, members.length];
    for (var k = 1; k <= 8; k++) {
      var start = addDays_(week, 7 * k);
      var end = addDays_(start, 6);
      if (start > today) { row.push(''); continue; }
      row.push(pct_(countIf_(members, function (i) {
        return days[i].some(function (d) { return d >= start && d <= end; });
      }), members.length));
    }
    return row;
  });
  return {
    title: '8. Retention: weekly cohorts by first report, % still sending',
    note: 'A cohort is the Monday-to-Sunday week of an install\'s first report (UTC). Week n is the nth week after it.',
    header: ['cohort week', 'installs', 'week 1', 'week 2', 'week 3', 'week 4', 'week 5', 'week 6', 'week 7',
      'week 8'],
    rows: rows,
    gradient: [2, 9],
    gradientReversed: true,
  };
}

function levelsPanel_(games) {
  var byInstall = Object.create(null);
  games.forEach(function (g) {
    if (g.mode !== 'level' || !/^\d+$/.test(g.board)) return;
    (byInstall[g.install] = byInstall[g.install] || []).push(Number(g.board));
  });
  var installs = Object.keys(byInstall);
  var top = 0;
  installs.forEach(function (i) { top = Math.max(top, Math.max.apply(null, byInstall[i])); });
  var rows = [];
  for (var n = 1; n <= top; n++) {
    rows.push(['Level ' + n,
      countIf_(installs, function (i) { return byInstall[i].indexOf(n) >= 0; }),
      countIf_(installs, function (i) { return Math.max.apply(null, byInstall[i]) === n; })]);
  }
  return {
    title: '9. Levels: players who played a board of each level, and whose furthest level it is',
    header: ['level', 'players reaching', 'players stopped here'],
    rows: rows,
    chart: { type: 'COLUMN', cols: 3 },
  };
}

function settingsPanel_(sends30) {
  var latest = Object.create(null);
  sends30.forEach(function (s) {
    if (s.install && (!latest[s.install] || s.received > latest[s.install].received)) latest[s.install] = s;
  });
  var list = Object.keys(latest).map(function (i) { return latest[i]; });
  var settings = [['Look', 'look'], ['Dark', 'dark'], ['Reduced motion', 'reducedMotion'], ['Font scale', 'fontScale'],
    ['Language', 'language'], ['Screen', 'screen'], ['Reminder on', 'reminder'], ['App version', 'app'],
    ['Store', 'store'], ['Platform', 'platform']];
  var rows = [];
  settings.forEach(function (s) {
    var groups = groupBy_(list, function (x) { return String(x[s[1]]); });
    var values = Object.keys(groups);
    values.sort(function (a, b) {
      return groups[b].length - groups[a].length || (s[1] === 'app' ? compareVersions_(b, a) : (a < b ? -1 : 1));
    });
    values.forEach(function (v) { rows.push([s[0], v, groups[v].length, pct_(groups[v].length, list.length)]); });
  });
  return {
    title: '10. Settings and devices: players who reported in the last 30 days, as of their latest report',
    header: ['setting', 'value', 'players', 'share %'],
    rows: rows,
  };
}

function errorsPanel_(errors, today) {
  var from = addDays_(today, -29);
  var groups = groupBy_(errors, function (e) { return e.app + '|' + e.puzzle; });
  var rows = Object.keys(groups).map(function (k) {
    var list = groups[k];
    var parts = k.split('|');
    return [parts[0], parts[1] || '(off a board)', list.length,
      countIf_(list, function (e) { return e.received.slice(0, 10) >= from; }),
      distinct_(list.map(function (e) { return e.install; })).length];
  });
  rows.sort(function (a, b) { return compareVersions_(b[0], a[0]) || b[2] - a[2]; });
  return {
    title: '11. Crashes by app version and puzzle',
    note: 'The traces are in the errors tab.',
    header: ['app', 'puzzle', 'crashes', 'last 30 days', 'installs'],
    rows: rows,
  };
}

function threePanel_(g30) {
  var days = groupBy_(g30, function (g) { return g.install + '|' + g.played; });
  var dist = [0, 0, 0, 0];
  var finishedAll = Object.create(null);
  Object.keys(days).forEach(function (k) {
    var n = Math.min(3, countIf_(days[k], function (g) { return g.three && isSolved_(g); }));
    dist[n]++;
    if (n === 3) finishedAll[days[k][0].install] = true;
  });
  var dayCount = Object.keys(days).length;
  var players = distinct_(g30.map(function (g) { return g.install; })).length;
  var all = Object.keys(finishedAll).length;
  return {
    title: "12. Today's three: of each player-day with a play, how many of the three were solved, last 30 days",
    note: 'Of ' + players + ' players active, ' + all + ' (' + (pct_(all, players) || 0) + '%) finished all three on ' +
      'at least one day.',
    header: ['three solved', 'player-days', 'share %'],
    rows: dist.map(function (n, i) { return [String(i), n, pct_(n, dayCount)]; }),
    chart: { type: 'COLUMN', cols: 2 },
  };
}

function threeByPuzzlePanel_(g30) {
  var rows = [];
  mainPuzzles_().forEach(function (id) {
    var list = g30.filter(function (g) { return g.three && g.puzzle === id; });
    if (!list.length) return;
    rows.push([id, list.length, pct_(countIf_(list, isSolved_), list.length),
      countIf_(list, function (g) { return g.result === 'abandoned'; })]);
  });
  return {
    title: "12b. Today's three boards that were opened, by puzzle, last 30 days",
    note: 'A board of the three that was never opened sends no row, so a skipped slot shows here as fewer plays ' +
      'for its puzzles, not as a count.',
    header: ['puzzle', 'opened', 'solved %', 'abandoned'],
    rows: rows,
  };
}

function modesPanel_(g30, games, ui30) {
  var players = distinct_(g30.map(function (g) { return g.install; })).length;
  var taps = function (event) {
    var n = 0;
    ui30.forEach(function (u) { if (u.event === event) n += u.count; });
    return n;
  };
  var tapEvent = { daily: 'mode-daily', random: 'mode-random', level: 'mode-levels' };
  var rows = MODES.map(function (m) {
    var list = g30.filter(function (g) { return g.mode === m; });
    var who = distinct_(list.map(function (g) { return g.install; })).length;
    var ever = distinct_(games.filter(function (g) { return g.mode === m; })
      .map(function (g) { return g.install; })).length;
    return [m, list.length, pct_(list.length, g30.length), who, pct_(who, players), ever,
      tapEvent[m] ? taps(tapEvent[m]) : ''];
  });
  rows.push(['training', 0, '', '', '', '', taps('mode-training')]);
  return {
    title: '13. Modes, last 30 days',
    note: 'Players % is of players active in the period; "ever" is all time. Training practices are not sent as plays.',
    header: ['mode', 'plays', 'plays %', 'players', 'players %', 'players ever', 'mode row taps'],
    rows: rows,
    chart: { type: 'PIE', cols: 2 },
  };
}

function byModeTable_(list, field, values) {
  var rows = values.map(function (v) {
    var counts = MODES.map(function (m) {
      return countIf_(list, function (g) { return g.mode === m && g[field] === v; });
    });
    return [v === '' ? '(blank)' : v].concat(counts, [counts.reduce(function (a, b) { return a + b; }, 0)]);
  });
  return rows.filter(function (r) { return r[r.length - 1] > 0; });
}

function afterSolvePanel_(g30) {
  var solved = g30.filter(isSolved_);
  var rows = byModeTable_(solved, 'next', NEXT_VALUES);
  rows.push(['share card opened %'].concat(MODES.map(function (m) {
    var list = solved.filter(function (g) { return g.mode === m; });
    return pct_(countIf_(list, function (g) { return g.shared; }), list.length);
  }), [pct_(countIf_(solved, function (g) { return g.shared; }), solved.length)]));
  return {
    title: '14. After a solve: the finish-frame button pressed, by mode, last 30 days',
    note: '"left" is leaving by back or closing the app without a button.',
    header: ['next', 'daily', 'archive', 'random', 'level', 'total'],
    rows: rows,
  };
}

function fromPanel_(g30) {
  return {
    title: '15. How boards are opened, by mode, last 30 days',
    header: ['from', 'daily', 'archive', 'random', 'level', 'total'],
    rows: byModeTable_(g30, 'from', FROM_VALUES),
  };
}

function transitionsPanel_(g30) {
  var counts = Object.create(null);
  var byInstall = groupBy_(g30, function (g) { return g.install; });
  Object.keys(byInstall).forEach(function (i) {
    var list = byInstall[i].slice().sort(function (a, b) { return a.seq - b.seq; });
    for (var k = 1; k < list.length; k++) {
      var key = (list[k - 1].next || '(none)') + '|' + list[k].from;
      counts[key] = (counts[key] || 0) + 1;
    }
  });
  var rows = Object.keys(counts).map(function (k) { var p = k.split('|'); return [p[0], p[1], counts[k]]; });
  rows.sort(function (a, b) { return b[2] - a[2] || (a[0] + a[1] < b[0] + b[1] ? -1 : 1); });
  return {
    title: '15b. From one board to the next: the button after a board, and how the player\'s next board was opened',
    note: 'Pairs of a player\'s boards in the order they were started (seq), last 30 days; the 30 most common. ' +
      '"(none)" is a board not solved, or left without a button.',
    header: ['after a board', 'next board opened from', 'times'],
    rows: rows.slice(0, 30),
  };
}

function patternsPanel_(g30) {
  var byInstall = groupBy_(g30, function (g) { return g.install; });
  var counts = Object.create(null);
  var installs = Object.keys(byInstall);
  installs.forEach(function (i) {
    var p = playPattern_(byInstall[i]);
    counts[p] = (counts[p] || 0) + 1;
  });
  return {
    title: '16. Play patterns: each player\'s last 30 days, by the order of their boards',
    note: 'Rules (first match wins) are in playPattern_ in Rollup.gs.',
    header: ['pattern', 'players', 'share %'],
    rows: PATTERNS.map(function (p) { return [p, counts[p] || 0, pct_(counts[p] || 0, installs.length)]; }),
    chart: { type: 'PIE', cols: 2 },
  };
}

function uiPanel_(ui30) {
  var rows = UI_EVENTS.map(function (e) {
    var list = ui30.filter(function (u) { return u.event === e; });
    return [e, sum_(list, 'count'), distinct_(list.map(function (u) { return u.install; })).length];
  }).filter(function (r) { return r[1] > 0; });
  rows.sort(function (a, b) { return b[1] - a[1]; });
  return {
    title: 'Taps off the board, last 30 days',
    header: ['event', 'count', 'players'],
    rows: rows,
  };
}

function labPanel_(lab) {
  var rows = [];
  PUZZLE_IDS.filter(isLab_).forEach(function (id) {
    TIERS.forEach(function (tier) {
      var list = lab.filter(function (g) { return g.puzzle === id && g.tier === tier; });
      if (!list.length) return;
      rows.push([id, tier, list.length, countIf_(list, isSolved_),
        countIf_(list, function (g) { return g.result === 'abandoned'; }),
        countIf_(list, function (g) { return g.result === 'lost'; }),
        blankIfNull_(median_(list.filter(isSolved_).map(function (g) { return g.seconds; }))),
        distinct_(list.map(function (g) { return g.install; })).length]);
    });
  });
  return {
    title: 'Lab puzzles (test:), all time, kept out of every table above',
    header: ['puzzle', 'tier', 'plays', 'solved', 'abandoned', 'lost', 'median s solved', 'players'],
    rows: rows,
  };
}

// --- writing the Dashboard ------------------------------------------------------------------------------------

function writeDashboard_(ss, panels, today) {
  var sheet = ss.getSheetByName(DASHBOARD) || ss.insertSheet(DASHBOARD);
  sheet.getCharts().forEach(function (c) { sheet.removeChart(c); });
  sheet.setConditionalFormatRules([]);
  sheet.clear();

  var width = 1;
  panels.forEach(function (p) { width = Math.max(width, p.header.length); });
  var pad = function (cells) {
    var row = cells.slice();
    while (row.length < width) row.push('');
    return row;
  };
  var grid = [
    pad(['Daybook dashboard', 'Built ' + nowIso_() + ' for ' + today]),
    pad(['Rebuilt nightly by rollup() from the daily tab and tables it works out from plays, ui, sends and errors.']),
    pad([]),
  ];
  var placed = [];
  panels.forEach(function (p) {
    var titleRow = grid.length + 1;
    grid.push(pad([p.title]));
    if (p.note) grid.push(pad([p.note]));
    var headerRow = grid.length + 1;
    grid.push(pad(p.header));
    if (p.rows.length) p.rows.forEach(function (r) { grid.push(pad(r)); });
    else grid.push(pad(['(nothing yet)']));
    if (p.chart && p.rows.length) while (grid.length - titleRow + 1 < CHART_ROWS) grid.push(pad([]));
    grid.push(pad([]));
    placed.push({ panel: p, titleRow: titleRow, headerRow: headerRow });
  });

  fitSheet_(sheet, grid.length, width + CHART_COLS);
  var all = sheet.getRange(1, 1, grid.length, width);
  all.setNumberFormats(cellFormats_(grid));
  all.setValues(grid);
  sheet.getRange(1, 1).setFontWeight('bold').setFontSize(14);

  var rules = [];
  placed.forEach(function (x) {
    var p = x.panel;
    sheet.getRange(x.titleRow, 1).setFontWeight('bold').setFontSize(12);
    sheet.getRange(x.headerRow, 1, 1, p.header.length).setFontWeight('bold').setBackground('#eeeeee');
    if (!p.rows.length) return;
    if (p.redColumn !== undefined) {
      sheet.getRange(x.headerRow + 1, p.redColumn + 1, p.rows.length, 1).setFontColor('#cc0000');
    }
    if (p.gradient) {
      var range = sheet.getRange(x.headerRow + 1, p.gradient[0] + 1, p.rows.length, p.gradient[1] - p.gradient[0] + 1);
      var low = p.gradientReversed ? '#e06666' : '#ffffff';
      var high = p.gradientReversed ? '#ffffff' : '#e06666';
      rules.push(SpreadsheetApp.newConditionalFormatRule()
        .setGradientMinpointWithValue(low, SpreadsheetApp.InterpolationType.NUMBER, '0')
        .setGradientMaxpointWithValue(high, SpreadsheetApp.InterpolationType.NUMBER, '100')
        .setRanges([range])
        .build());
    }
    if (p.chart) {
      var builder = sheet.newChart()
        .setChartType(Charts.ChartType[p.chart.type])
        .addRange(sheet.getRange(x.headerRow, 1, p.rows.length + 1, p.chart.cols))
        .setNumHeaders(1)
        .setPosition(x.titleRow, width + 2, 0, 0)
        .setOption('title', p.title)
        .setOption('width', 560)
        .setOption('height', 340);
      if (p.chart.stacked) builder = builder.setOption('isStacked', true);
      sheet.insertChart(builder.build());
    }
  });
  sheet.setConditionalFormatRules(rules);
}

// --- size -----------------------------------------------------------------------------------------------------

/** Emails the owner when the spreadsheet passes CELL_WARNING cells, at most once a week. Returns whether it did. */
function warnIfLarge_(ss, today) {
  var cells = 0;
  ss.getSheets().forEach(function (s) { cells += s.getMaxRows() * s.getMaxColumns(); });
  if (cells <= CELL_WARNING) return false;
  var props = PropertiesService.getScriptProperties();
  var last = props.getProperty('sizeWarnedOn');
  if (last && dayNumber_(today) - dayNumber_(last) < WARN_EVERY_DAYS) return false;
  MailApp.sendEmail(Session.getEffectiveUser().getEmail(), 'Daybook analytics: the spreadsheet has ' + cells +
    ' cells',
    'The Daybook analytics spreadsheet has ' + cells + ' cells (a spreadsheet holds at most 10,000,000). ' +
    'Time to rotate old plays rows out: docs/stats-reporting.md, "Sheet size".');
  props.setProperty('sizeWarnedOn', today);
  return true;
}

// --- errors ---------------------------------------------------------------------------------------------------

/** The hourly trigger (made by setup): see alertErrors_. */
function errorAlert() {
  alertErrors_(SpreadsheetApp.getActiveSpreadsheet());
}

/**
 * Emails the owner the errors rows that arrived since the last email: one line each (when, install, version, puzzle,
 * the start of the trace), at most ALERT_LINES of them, and the sheet's link. A diagnostics screen sent from the web
 * arrives as rows whose trace starts "diagnostics <id> part i/n". Nothing new, no email. The last row emailed is kept in
 * a script property; rows taken away since (deleteInstall) only move it back. Returns how many rows it told of.
 */
function alertErrors_(ss) {
  var sheet = ss.getSheetByName('errors');
  if (!sheet) return 0;
  var props = PropertiesService.getScriptProperties();
  var last = sheet.getLastRow();
  var seen = Number(props.getProperty('errorsAlertedRow') || 1);
  if (seen >= last) {
    if (seen > last) props.setProperty('errorsAlertedRow', Math.max(last, 1));
    return 0;
  }
  var rows = sheet.getRange(seen + 1, 1, last - seen, TABS.errors.headers.length).getValues();
  var lines = rows.slice(0, ALERT_LINES).map(function (r) {
    var trace = String(r[6]).replace(/\s+/g, ' ').slice(0, 240);
    return r[0] + '  ' + String(r[1]).slice(0, 8) + '  ' + r[2] + ' ' + r[3] + (r[5] ? '  ' + r[5] : '') + '\n  ' + trace;
  });
  if (rows.length > ALERT_LINES) lines.push('... and ' + (rows.length - ALERT_LINES) + ' more.');
  MailApp.sendEmail(Session.getEffectiveUser().getEmail(),
    'Daybook: ' + rows.length + ' new error row' + (rows.length === 1 ? '' : 's'),
    lines.join('\n\n') + '\n\nThe errors tab: ' + ss.getUrl());
  props.setProperty('errorsAlertedRow', last);
  return rows.length;
}
