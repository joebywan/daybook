'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { load } = require('./fakes');

const INSTALL = '0b6c5e2a-1f2d-4c3b-9a8e-7d6c5b4a3f2e';
const OTHER = '11111111-2222-4333-8444-555555555555';

// The column orders the receiver must write, copied from the agreed contract, not from the script.
const PLAYS = ['received', 'install', 'seq', 'game', 'app', 'platform', 'store', 'puzzle', 'tier', 'mode', 'board',
  'played', 'hour', 'result', 'seconds', 'moves', 'hints', 'fallbacks', 'taught', 'undos', 'restarts', 'first',
  'walkthrough', 'three', 'from', 'next', 'shared'];
const UI = ['received', 'install', 'date', 'event', 'count'];
const SENDS = ['received', 'install', 'app', 'platform', 'store', 'plays', 'language', 'screen', 'look', 'dark',
  'reducedMotion', 'fontScale', 'reminder', 'streak', 'levels', 'trainingPassed'];
const ERRORS = ['received', 'install', 'app', 'platform', 'at', 'puzzle', 'trace'];

function play(over = {}) {
  return {
    game: '5f1c9a20d3e4b7a1', seq: 214, puzzle: 'mambo', tier: 'HARD', mode: 'daily', board: '2026-12-07',
    played: '2026-12-07', hour: 21, result: 'solved', seconds: 402, moves: 61, hints: 3, fallbacks: 1,
    taught: 'quota,quota,what-if', undos: 4, restarts: 0, first: true, walkthrough: 'finished', three: true,
    from: 'three', next: 'next-puzzle', shared: false, ...over,
  };
}

function report(over = {}) {
  return {
    schema: 1, install: INSTALL, app: '1.54.412', platform: 'android', store: 'play',
    send: {
      language: 'en', screen: 'phone', look: 'arcade', dark: false, reducedMotion: true, fontScale: '1.3',
      reminder: true, streak: 12, levels: 7, trainingPassed: 3,
    },
    plays: [play(), play({ game: '0000000000000001', seq: 215, puzzle: 'words', tier: 'EXPERT', mode: 'level',
      board: '12', result: 'abandoned', taught: '', first: false, walkthrough: 'none', three: false, from: 'level',
      next: '', hour: 0 })],
    ui: [{ date: '2026-12-07', event: 'tier-swipe', count: 4 }, { date: '2026-12-06', event: 'hint', count: 1 }],
    errors: [{ at: '2026-12-07T09:14:03Z', puzzle: 'sudoku', trace: 'java.lang.IllegalStateException: x\n\tat a.b' }],
    ...over,
  };
}

function post(gs, body) {
  const out = gs.doPost({ postData: { contents: typeof body === 'string' ? body : JSON.stringify(body) } });
  return out.getContent();
}

function fresh() {
  const env = load();
  env.gs.setup();
  return env;
}

function tab(ss, name) { return ss.getSheetByName(name).rowsBelowHeader(); }
function header(ss, name) { return ss.getSheetByName(name).getRange(1, 1, 1, ss.getSheetByName(name).getLastColumn()).getValues()[0]; }

test('setup makes the tabs with the contract headers, once', () => {
  const { gs, ss, state } = load();
  gs.setup();
  gs.setup();
  assert.deepEqual(ss.getSheets().map((s) => s.getName()).sort(),
    ['Dashboard', 'daily', 'errors', 'plays', 'sends', 'ui']);
  assert.deepEqual(header(ss, 'plays'), PLAYS);
  assert.deepEqual(header(ss, 'ui'), UI);
  assert.deepEqual(header(ss, 'sends'), SENDS);
  assert.deepEqual(header(ss, 'errors'), ERRORS);
  assert.equal(ss.getSheetByName('plays').getFrozenRows(), 1);
  assert.equal(ss.getSheetByName('plays').getMaxColumns(), PLAYS.length);
  assert.equal(state.triggers.length, 2);
  assert.equal(state.triggers[0].handler, 'rollup');
  assert.equal(state.triggers[0].everyDays, 1);
  assert.equal(state.triggers[1].handler, 'errorAlert');
  assert.equal(state.triggers[1].everyHours, 1);
});

test('a valid report appends each row in the contract column order', () => {
  const { gs, ss, state } = fresh();
  assert.equal(post(gs, report()), 'ok');
  assert.equal(state.locks, 1);
  assert.equal(state.released, 1);

  const plays = tab(ss, 'plays');
  assert.equal(plays.length, 2);
  const row = Object.fromEntries(PLAYS.map((h, i) => [h, plays[0][i]]));
  assert.match(row.received, /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z$/);
  assert.deepEqual({ ...row, received: 'x' }, {
    received: 'x', install: INSTALL, seq: 214, game: '5f1c9a20d3e4b7a1', app: '1.54.412', platform: 'android',
    store: 'play', puzzle: 'mambo', tier: 'HARD', mode: 'daily', board: '2026-12-07', played: '2026-12-07', hour: 21,
    result: 'solved', seconds: 402, moves: 61, hints: 3, fallbacks: 1, taught: 'quota,quota,what-if', undos: 4,
    restarts: 0, first: true, walkthrough: 'finished', three: true, from: 'three', next: 'next-puzzle', shared: false,
  });
  assert.equal(plays[1][PLAYS.indexOf('board')], '12');
  assert.equal(plays[1][PLAYS.indexOf('result')], 'abandoned');

  // Every text column is plain text, so Sheets never reads a date or a version as something else.
  const sheet = ss.getSheetByName('plays');
  for (const h of ['board', 'played', 'game', 'received', 'app']) {
    assert.equal(sheet.formats[`2,${PLAYS.indexOf(h) + 1}`], '@', h);
  }
  assert.equal(sheet.formats[`2,${PLAYS.indexOf('seconds') + 1}`], 'General');

  assert.deepEqual(tab(ss, 'ui').map((r) => r.slice(1)),
    [[INSTALL, '2026-12-07', 'tier-swipe', 4], [INSTALL, '2026-12-06', 'hint', 1]]);
  assert.deepEqual(tab(ss, 'sends').map((r) => r.slice(1)),
    [[INSTALL, '1.54.412', 'android', 'play', 2, 'en', 'phone', 'arcade', false, true, '1.3', true, 12, 7, 3]]);
  assert.equal(ss.getSheetByName('sends').formats[`2,${SENDS.indexOf('fontScale') + 1}`], '@');
  assert.deepEqual(tab(ss, 'errors').map((r) => r.slice(1)),
    [[INSTALL, '1.54.412', 'android', '2026-12-07T09:14:03Z', 'sudoku', 'java.lang.IllegalStateException: x\n\tat a.b']]);
  // The same time on every tab of one report.
  assert.equal(tab(ss, 'ui')[0][0], plays[0][0]);
  assert.equal(tab(ss, 'sends')[0][0], plays[0][0]);
});

test('reports append below each other, growing the sheet', () => {
  const { gs, ss } = fresh();
  for (let i = 0; i < 3; i++) post(gs, report());
  assert.equal(tab(ss, 'plays').length, 6);
  assert.equal(tab(ss, 'sends').length, 3);
  assert.ok(ss.getSheetByName('plays').getMaxRows() >= 7);
});

test('plays, ui and errors may be empty or absent; a send row is still written', () => {
  const { gs, ss } = fresh();
  post(gs, report({ plays: [], ui: undefined, errors: undefined }));
  assert.equal(tab(ss, 'plays').length, 0);
  assert.equal(tab(ss, 'ui').length, 0);
  assert.equal(tab(ss, 'sends').length, 1);
  assert.equal(tab(ss, 'sends')[0][SENDS.indexOf('plays')], 0);
});

test('a lab puzzle and a blank error puzzle are accepted', () => {
  const { gs, ss } = fresh();
  post(gs, report({ plays: [play({ puzzle: 'test-quartets' })], errors: [{ at: '2026-12-07T00:00:00Z', puzzle: '', trace: '=cmd' }] }));
  assert.equal(tab(ss, 'plays')[0][PLAYS.indexOf('puzzle')], 'test-quartets');
  assert.equal(tab(ss, 'errors')[0][ERRORS.indexOf('trace')], "'=cmd", 'a trace never becomes a formula');
});

const invalid = {
  'not JSON': () => '{"schema": 1,',
  'an empty body': () => '',
  'a JSON array': () => '[]',
  'schema 2': () => report({ schema: 2 }),
  'schema as a string': () => report({ schema: '1' }),
  'no send': () => report({ send: undefined }),
  'an unknown puzzle': () => report({ plays: [play({ puzzle: 'minesweeper' })] }),
  'an unknown lab puzzle': () => report({ plays: [play({ puzzle: 'test-nothing' })] }),
  'an unknown error puzzle': () => report({ errors: [{ at: '2026-12-07T00:00:00Z', puzzle: 'nope', trace: '' }] }),
  'a bad tier': () => report({ plays: [play({ tier: 'Hard' })] }),
  'a bad mode': () => report({ plays: [play({ mode: 'training' })] }),
  'a bad result': () => report({ plays: [play({ result: 'won' })] }),
  'a bad from': () => report({ plays: [play({ from: 'nowhere' })] }),
  'a bad next': () => report({ plays: [play({ next: 'left ' })] }),
  'a bad walkthrough': () => report({ plays: [play({ walkthrough: 'done' })] }),
  'a bad ui event': () => report({ ui: [{ date: '2026-12-07', event: 'mode-lab', count: 1 }] }),
  'a ui count of 0': () => report({ ui: [{ date: '2026-12-07', event: 'hint', count: 0 }] }),
  'a bad platform': () => report({ platform: 'ios' }),
  'a bad store': () => report({ store: 'amazon' }),
  'a bad screen': () => report({ send: { ...report().send, screen: 'watch' } }),
  'a bad font scale': () => report({ send: { ...report().send, fontScale: '2.0' } }),
  'dark as a string': () => report({ send: { ...report().send, dark: 'true' } }),
  'a negative streak': () => report({ send: { ...report().send, streak: -1 } }),
  'an uppercase uuid': () => report({ install: INSTALL.toUpperCase() }),
  'a version 1 uuid': () => report({ install: '0b6c5e2a-1f2d-1c3b-9a8e-7d6c5b4a3f2e' }),
  'a short uuid': () => report({ install: '0b6c5e2a-1f2d-4c3b-9a8e' }),
  'a bad game id': () => report({ plays: [play({ game: '5F1C9A20D3E4B7A1' })] }),
  'a bad app version': () => report({ app: '1.54' }),
  'a fractional count': () => report({ plays: [play({ seconds: 1.5 })] }),
  'a count as a string': () => report({ plays: [play({ moves: '61' })] }),
  'hour 24': () => report({ plays: [play({ hour: 24 })] }),
  'a bad taught list': () => report({ plays: [play({ taught: 'quota,,pair' })] }),
  'first as a number': () => report({ plays: [play({ first: 1 })] }),
  'a played date that does not exist': () => report({ plays: [play({ played: '2026-02-30' })] }),
  'a played date not zero-padded': () => report({ plays: [play({ played: '2026-12-7' })] }),
  'a board month 13': () => report({ plays: [play({ board: '2026-13-01' })] }),
  'a board level 0': () => report({ plays: [play({ board: '0' })] }),
  'a ui date with a time': () => report({ ui: [{ date: '2026-12-07T00:00:00Z', event: 'hint', count: 1 }] }),
  'an error time without Z': () => report({ errors: [{ at: '2026-12-07T09:14:03', puzzle: '', trace: '' }] }),
  'an error time at 25h': () => report({ errors: [{ at: '2026-12-07T25:14:03Z', puzzle: '', trace: '' }] }),
  'a trace over 8000 characters': () => report({ errors: [{ at: '2026-12-07T09:14:03Z', puzzle: '', trace: 'x'.repeat(8001) }] }),
  'a body over 64 KB': () => report({ padding: 'x'.repeat(64 * 1024) }),
  '201 plays': () => report({ plays: Array.from({ length: 201 }, () => play()) }),
  '201 ui rows': () => report({ ui: Array.from({ length: 201 }, () => ({ date: '2026-12-07', event: 'hint', count: 1 })) }),
  '6 errors': () => report({ errors: Array.from({ length: 6 }, () => ({ at: '2026-12-07T09:14:03Z', puzzle: '', trace: '' })) }),
  'plays not a list': () => report({ plays: play() }),
  'one bad row among good ones': () => report({ plays: [play(), play(), play({ tier: 'EASY' })] }),
};

for (const [name, make] of Object.entries(invalid)) {
  test(`drops a report with ${name}, appending nothing and answering ok`, () => {
    const { gs, ss } = fresh();
    const body = make();
    // Refused by the checks, not by a crash on the way.
    assert.equal(gs.parseReport_(typeof body === 'string' ? body : JSON.stringify(body), 'now'), null);
    assert.equal(post(gs, body), 'ok');
    for (const t of ['plays', 'ui', 'sends', 'errors']) assert.equal(tab(ss, t).length, 0, t);
  });
}

test('the limits themselves are accepted: 200 ui rows, 5 errors of 8000 characters', () => {
  const { gs, ss } = fresh();
  post(gs, report({
    ui: Array.from({ length: 200 }, () => ({ date: '2026-12-07', event: 'hint', count: 1 })),
    errors: Array.from({ length: 5 }, () => ({ at: '2026-12-07T09:14:03Z', puzzle: '', trace: 'y'.repeat(8000) })),
  }));
  assert.equal(tab(ss, 'ui').length, 200);
  assert.equal(tab(ss, 'errors').length, 5);
});

test('200 plays are accepted while the body is within 64 KB', () => {
  // A play row is about 380 bytes of JSON, so 200 of them pass 64 KB: the sender has to cap a batch by size too.
  const { gs, ss } = fresh();
  const plays = Array.from({ length: 200 }, (_, i) => play({ game: i.toString(16).padStart(16, '0'), taught: '' }));
  const body = JSON.stringify(report({ plays, ui: [], errors: [] }));
  if (Buffer.byteLength(body) <= 64 * 1024) {
    post(gs, body);
    assert.equal(tab(ss, 'plays').length, 200);
  }
  const fits = plays.slice(0, 120);
  assert.ok(Buffer.byteLength(JSON.stringify(report({ plays: fits }))) <= 64 * 1024);
  post(gs, report({ plays: fits }));
  assert.ok(tab(ss, 'plays').length >= 120);
});

test('no post data at all answers ok', () => {
  const { gs, ss } = fresh();
  assert.equal(gs.doPost({}).getContent(), 'ok');
  assert.equal(gs.doPost(undefined).getContent(), 'ok');
  assert.equal(tab(ss, 'sends').length, 0);
});

test('deleteInstall removes every row of that install and keeps the rest in order', () => {
  const { gs, ss } = fresh();
  post(gs, report());
  post(gs, report({ install: OTHER, plays: [play({ game: 'aaaaaaaaaaaaaaaa' })] }));
  post(gs, report());
  post(gs, report({ install: OTHER, plays: [play({ game: 'bbbbbbbbbbbbbbbb' })] }));
  const summary = gs.deleteInstall(INSTALL.toUpperCase());
  assert.match(summary, /plays 4, ui 4, sends 2, errors 2/);
  assert.deepEqual(tab(ss, 'plays').map((r) => r[PLAYS.indexOf('game')]), ['aaaaaaaaaaaaaaaa', 'bbbbbbbbbbbbbbbb']);
  for (const t of ['plays', 'ui', 'sends', 'errors']) {
    assert.ok(tab(ss, t).every((r) => r[1] === OTHER), t);
  }
  // Deleting the last install empties the tabs, and they still take new rows.
  gs.deleteInstall(OTHER);
  for (const t of ['plays', 'ui', 'sends', 'errors']) assert.equal(tab(ss, t).length, 0, t);
  post(gs, report());
  assert.equal(tab(ss, 'plays').length, 2);
  assert.match(gs.deleteInstall('not-an-id'), /Not an install ID/);
});

test('the puzzle id list matches the app\'s puzzles', (t) => {
  const dir = path.join(__dirname, '../../../app/src/main/java/com/joebywan/daybook/puzzles');
  if (!fs.existsSync(dir)) return t.skip('app sources not here');
  const ids = new Set();
  for (const f of fs.readdirSync(dir)) {
    for (const m of fs.readFileSync(path.join(dir, f), 'utf8').matchAll(/override val id(?:: String)? = "([^"]+)"/g)) ids.add(m[1]);
  }
  const code = fs.readFileSync(path.join(__dirname, '../Code.gs'), 'utf8');
  const block = code.split('// BEGIN PUZZLE IDS')[1].split('// END PUZZLE IDS')[0];
  const listed = [...block.matchAll(/^\s*"([^"]+)",$/gm)].map((m) => m[1]);
  assert.deepEqual([...listed].sort(), [...ids].sort());
  assert.equal(new Set(listed).size, listed.length);
});
