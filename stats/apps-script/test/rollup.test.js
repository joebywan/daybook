'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const { load } = require('./fakes');

/** Values made in the scripts' context, copied into this one so deepEqual compares them by value alone. */
const plain = (x) => JSON.parse(JSON.stringify(x));

const PLAYS = ['received', 'install', 'seq', 'game', 'app', 'platform', 'store', 'puzzle', 'tier', 'mode', 'board',
  'played', 'hour', 'result', 'seconds', 'moves', 'hints', 'fallbacks', 'taught', 'undos', 'restarts', 'first',
  'walkthrough', 'three', 'from', 'next', 'shared'];
const DAILY = ['date', 'puzzle', 'tier', 'mode', 'store', 'plays', 'solved', 'abandoned', 'lost', 'installs',
  'medianSecondsSolved', 'p90SecondsSolved', 'hintsPerPlay', 'fallbacksPerPlay', 'firstBoards',
  'walkthroughsFinished', 'walkthroughsSkipped', 'threeBoards'];

let seq = 0;
/** A plays row in the contract's column order. */
function row(over) {
  const r = {
    received: '2026-12-02T00:00:00Z', install: 'A', seq: ++seq, game: '', app: '1.54.412', platform: 'android',
    store: 'play', puzzle: 'sudoku', tier: 'STANDARD', mode: 'daily', board: '2026-12-01', played: '2026-12-01',
    hour: 9, result: 'solved', seconds: 0, moves: 10, hints: 0, fallbacks: 0, taught: '', undos: 0, restarts: 0,
    first: false, walkthrough: 'none', three: false, from: 'home', next: '', shared: false, ...over,
  };
  return PLAYS.map((h) => r[h]);
}

function withPlays(rows) {
  const env = load();
  env.gs.setup();
  const sheet = env.ss.getSheetByName('plays');
  sheet.insertRowsAfter(sheet.getMaxRows(), rows.length);
  sheet.getRange(2, 1, rows.length, PLAYS.length).setValues(rows);
  return env;
}

function dailyTab(ss) {
  const sheet = ss.getSheetByName('daily');
  return sheet.getRange(1, 1, sheet.getLastRow(), DAILY.length).getValues();
}

test('a game abandoned then solved, or sent twice, counts once, as solved', () => {
  const { gs } = load();
  const games = gs.dedupePlays_([
    { game: 'g1', result: 'abandoned', received: '2026-12-01T10:00:00Z', seconds: 30 },
    { game: 'g1', result: 'solved', received: '2026-12-02T10:00:00Z', seconds: 90 },
    { game: 'g1', result: 'solved', received: '2026-12-02T10:00:05Z', seconds: 90 },
    { game: 'g2', result: 'solved', received: '2026-12-01T10:00:00Z', seconds: 50 },
    { game: 'g2', result: 'abandoned', received: '2026-12-03T10:00:00Z', seconds: 60 }, // late duplicate, loses
    { game: 'g3', result: 'abandoned', received: '2026-12-01T10:00:00Z', seconds: 5 },
    { game: 'g3', result: 'abandoned', received: '2026-12-01T10:00:00Z', seconds: 5 },
    { game: 'g4', result: 'abandoned', received: '2026-12-01T10:00:00Z', seconds: 5 },
    { game: 'g4', result: 'lost', received: '2026-12-02T10:00:00Z', seconds: 8 },
  ]);
  assert.deepEqual(plain(games.map((g) => [g.game, g.result, g.seconds])),
    [['g1', 'solved', 90], ['g2', 'solved', 50], ['g3', 'abandoned', 5], ['g4', 'lost', 8]]);
});

test('daily: one row per date, puzzle, tier, mode and store, worked out by hand', () => {
  seq = 0;
  const { gs, ss } = withPlays([
    // 2026-12-01, sudoku Standard daily, Play
    row({ game: 'g1', install: 'A', seconds: 100, hints: 2, first: true, walkthrough: 'finished', three: true }),
    row({ game: 'g2', install: 'B', seconds: 300 }),
    row({ game: 'g3', install: 'B', result: 'abandoned', seconds: 50, hints: 1, fallbacks: 1, walkthrough: 'skipped' }),
    row({ game: 'g4', install: 'C', seconds: 200, hints: 3, fallbacks: 1, three: true }),
    row({ game: 'g5', install: 'C', result: 'lost', seconds: 10 }),
    row({ game: 'g6', install: 'A', result: 'abandoned', seconds: 40, hints: 2, fallbacks: 2, received: '2026-12-01T23:00:00Z' }),
    row({ game: 'g6', install: 'A', seconds: 240, hints: 1, received: '2026-12-02T08:00:00Z' }),
    row({ game: 'g6', install: 'A', seconds: 240, hints: 1, received: '2026-12-02T08:00:00Z' }),
    // 2026-12-01, sudoku Hard daily, Play
    row({ game: 'g7', install: 'A', tier: 'HARD', seconds: 500 }),
    row({ game: 'g9', install: 'B', tier: 'HARD', seconds: 300 }),
    row({ game: 'g10', install: 'A', tier: 'HARD', seconds: 100 }),
    // 2026-11-30, kings Standard random, web
    row({ game: 'g8', install: 'D', puzzle: 'kings', mode: 'random', board: '', played: '2026-11-30', store: 'web', platform: 'web', seconds: 60 }),
    // A lab puzzle: never in daily
    row({ game: 'g11', install: 'D', puzzle: 'test-quartets', seconds: 70 }),
  ]);
  gs.rollupAt_('2026-12-07');
  assert.deepEqual(dailyTab(ss), [
    DAILY,
    ['2026-11-30', 'kings', 'STANDARD', 'random', 'web', 1, 1, 0, 0, 1, 60, 60, 0, 0, 0, 0, 0, 0],
    // six games (g6 once, solved): solved 100, 200, 240, 300: median (200 + 240) / 2, 90th by nearest rank 300;
    // hints 2 + 0 + 1 + 3 + 0 + 1 = 7 over 6; fallbacks 0 + 0 + 1 + 1 + 0 + 0 = 2 over 6
    ['2026-12-01', 'sudoku', 'STANDARD', 'daily', 'play', 6, 4, 1, 1, 3, 220, 300, 1.167, 0.333, 1, 1, 1, 2],
    // solved 100, 300, 500: median 300; 90th: rank ceil(2.7) = 3, so 500
    ['2026-12-01', 'sudoku', 'HARD', 'daily', 'play', 3, 3, 0, 0, 2, 300, 500, 0, 0, 0, 0, 0, 0],
  ]);
  assert.equal(ss.getSheetByName('daily').formats['2,1'], '@', 'dates stay text');

  // The Dashboard was built: lab puzzles only in its own table, charts placed.
  const dash = ss.getSheetByName('Dashboard');
  const cells = dash.getRange(1, 1, dash.getLastRow(), dash.getLastColumn()).getValues();
  const labTitle = cells.findIndex((r) => String(r[0]).startsWith('Lab puzzles'));
  assert.ok(labTitle > 0);
  assert.ok(cells.slice(0, labTitle).every((r) => r.every((v) => v !== 'test-quartets')));
  assert.equal(cells[labTitle + 2][0], 'test-quartets');
  assert.ok(dash.getCharts().length >= 4);

  // Running it again replaces everything rather than adding to it.
  gs.rollupAt_('2026-12-07');
  assert.equal(dailyTab(ss).length, 4);
  assert.equal(dash.getCharts().length, ss.getSheetByName('Dashboard').getCharts().length);
});

test('rollup on an empty spreadsheet builds an empty daily and a Dashboard', () => {
  const { gs, ss } = load();
  gs.setup();
  gs.rollupAt_('2026-12-07');
  assert.deepEqual(dailyTab(ss), [DAILY]);
  assert.ok(ss.getSheetByName('Dashboard').getLastRow() > 20);
});

test('board spikes: a board given up on far more than its puzzle and tier', () => {
  const { gs } = load();
  const games = [];
  let n = 0;
  const add = (board, result) => games.push({ game: 'g' + n++, install: 'i' + n, puzzle: 'mines', tier: 'EXPERT',
    mode: n % 2 ? 'daily' : 'archive', board, played: board, result, seq: n });
  for (const board of ['2026-12-01', '2026-12-02', '2026-12-03', '2026-12-04']) for (let i = 0; i < 5; i++) add(board, 'solved');
  add('2026-12-05', 'solved');
  for (let i = 0; i < 4; i++) add('2026-12-05', 'abandoned');
  for (let i = 0; i < 4; i++) add('2026-12-06', 'abandoned'); // 100%, but only 4 plays
  add('2026-10-01', 'abandoned'); // outside the 30 days
  // Over the 30 days: 21 solved, 8 abandoned, so 8 / 29 = 27.6%. The 5th: 4 / 5 = 80%, over twice that and
  // more than 20 points above.
  assert.deepEqual(plain(gs.spikesPanel_(games, '2026-12-07').rows),
    [['2026-12-05', 'mines', 'EXPERT', 5, 4, 80, 27.6]]);
});

function boards(list) {
  return list.map(([puzzle, tier, extra], i) => ({ seq: i, puzzle, tier, mode: 'daily', three: false, ...extra }));
}

test('play patterns from hand-built sequences', () => {
  const { gs } = load();
  const S = 'STANDARD';
  const H = 'HARD';
  const E = 'EXPERT';
  const ladder = boards([['sudoku', S], ['sudoku', H], ['sudoku', E], ['kings', S], ['kings', H], ['kings', E]]);
  assert.equal(gs.playPattern_(ladder), 'tier ladder');
  assert.equal(gs.playPattern_(ladder.slice().reverse()), 'tier ladder', 'sorted by seq, whatever the row order');
  assert.equal(gs.playPattern_(boards([['sudoku', S], ['kings', S], ['mambo', S], ['pipes', S]])), 'puzzle sweep');
  assert.equal(gs.playPattern_(boards([['sudoku', S, { three: true }], ['words', H, { three: true }],
    ['mines', S, { three: true }]])), "Today's three only");
  assert.equal(gs.playPattern_(boards([['sudoku', S], ['sudoku', S], ['sudoku', S], ['sudoku', S], ['kings', H]])),
    'one favourite');
  assert.equal(gs.playPattern_(boards([['sudoku', S, { mode: 'level' }], ['kings', H, { mode: 'level' }],
    ['mambo', E]])), 'levels');
  assert.equal(gs.playPattern_(boards([['sudoku', S], ['kings', H]])), 'too few boards');
  assert.equal(gs.playPattern_(boards([['sudoku', S], ['kings', H], ['mambo', E], ['pipes', S], ['lits', H]])),
    'mixed');
  // Down the tiers is not a ladder.
  assert.notEqual(gs.playPattern_(boards([['sudoku', E], ['sudoku', H], ['sudoku', S], ['kings', E], ['kings', H]])),
    'tier ladder');
});

test('a large spreadsheet emails the owner at most once a week', () => {
  const { gs, ss, state } = load();
  gs.setup();
  ss.getSheetByName('plays').maxRows = 100000; // 27 columns: 2.7M cells
  assert.equal(gs.warnIfLarge_(ss, '2026-12-07'), true);
  assert.equal(gs.warnIfLarge_(ss, '2026-12-08'), false);
  assert.equal(gs.warnIfLarge_(ss, '2026-12-13'), false);
  assert.equal(gs.warnIfLarge_(ss, '2026-12-14'), true);
  assert.equal(state.mails.length, 2);
  assert.equal(state.mails[0].to, 'owner@example.com');
  ss.getSheetByName('plays').maxRows = 2;
  assert.equal(gs.warnIfLarge_(ss, '2026-12-30'), false);
});

test('weeks start on Monday', () => {
  const { gs } = load();
  assert.equal(gs.weekOf_('2026-12-07'), '2026-12-07'); // a Monday
  assert.equal(gs.weekOf_('2026-12-13'), '2026-12-07'); // Sunday
  assert.equal(gs.weekOf_('2026-12-14'), '2026-12-14');
});

test('new errors rows email the owner once, hourly, and deleted rows do not confuse it', () => {
  const { gs, ss, state } = load();
  gs.setup();
  assert.deepEqual(state.triggers.map((t) => t.handler).sort(), ['errorAlert', 'rollup']);
  gs.setup();
  assert.equal(state.triggers.length, 2); // run again: no second trigger
  const errors = ss.getSheetByName('errors');
  const add = (trace) => gs.appendRows_(errors, gs.TABS.errors,
    [['2026-12-20T06:00:00Z', '0123abcd-0000-4000-8000-000000000000', '1.55.420', 'web', '2026-12-20T05:59:00Z', '', trace]]);
  assert.equal(gs.alertErrors_(ss), 0);
  add('diagnostics 0123abcd part 1/2\nMozilla/5.0 ...');
  add('kotlin.IllegalStateException: boom');
  assert.equal(gs.alertErrors_(ss), 2);
  assert.equal(state.mails.length, 1);
  assert.match(state.mails[0].subject, /2 new error rows/);
  assert.match(state.mails[0].body, /diagnostics 0123abcd part 1\/2 Mozilla/);
  assert.match(state.mails[0].body, /IllegalStateException: boom/);
  assert.match(state.mails[0].body, /docs\.google\.com/);
  assert.equal(gs.alertErrors_(ss), 0); // nothing new: no email
  assert.equal(state.mails.length, 1);
  add('another');
  assert.equal(gs.alertErrors_(ss), 1);
  assert.match(state.mails[1].subject, /1 new error row$/);
  // A deletion request takes rows away: the next new row is still told of.
  gs.deleteInstall('0123abcd-0000-4000-8000-000000000000');
  assert.equal(gs.alertErrors_(ss), 0);
  add('after deletion');
  assert.equal(gs.alertErrors_(ss), 1);
  assert.match(state.mails[2].body, /after deletion/);
});
