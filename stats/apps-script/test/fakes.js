// Small fakes of the Apps Script services the scripts use, and a loader that runs Code.gs and Rollup.gs in a vm
// context with them. The spreadsheet fake keeps real cells and throws where Apps Script throws (a range outside the
// sheet, setValues of the wrong shape, deleting every row below the frozen ones), so the tests catch those too.
'use strict';

const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

/** An object whose every method returns itself, for builders whose output the tests don't read. */
function chain(record) {
  const calls = [];
  const proxy = new Proxy({}, {
    get(_, name) {
      if (name === 'calls') return calls;
      if (name === 'build') return () => ({ calls: calls.slice(), kind: record });
      return (...args) => { calls.push([name, ...args]); return proxy; };
    },
  });
  return proxy;
}

class FakeRange {
  constructor(sheet, row, col, rows, cols) {
    Object.assign(this, { sheet, row, col, rows, cols });
    const proxy = new Proxy(this, {
      get(target, name) {
        if (name in target) return target[name];
        // Formatting (setFontWeight, setBackground...): recorded, no effect.
        return (...args) => { target.sheet.styleCalls.push([name, ...args]); return proxy; };
      },
    });
    return proxy;
  }
  checkShape(values) {
    if (values.length !== this.rows || values.some((r) => r.length !== this.cols)) {
      throw new Error(`shape ${values.length}x${values[0] && values[0].length} into ${this.rows}x${this.cols}`);
    }
  }
  getValues() {
    const out = [];
    for (let r = 0; r < this.rows; r++) {
      const row = [];
      for (let c = 0; c < this.cols; c++) {
        const v = (this.sheet.data[this.row - 1 + r] || [])[this.col - 1 + c];
        row.push(v === undefined ? '' : v);
      }
      out.push(row);
    }
    return out;
  }
  setValues(values) {
    this.checkShape(values);
    values.forEach((row, r) => row.forEach((v, c) => this.sheet.set(this.row + r, this.col + c, v)));
    return this;
  }
  setNumberFormats(formats) {
    this.checkShape(formats);
    formats.forEach((row, r) => row.forEach((f, c) => { this.sheet.formats[`${this.row + r},${this.col + c}`] = f; }));
    return this;
  }
  setNumberFormat(f) {
    for (let r = 0; r < this.rows; r++) {
      for (let c = 0; c < this.cols; c++) this.sheet.formats[`${this.row + r},${this.col + c}`] = f;
    }
    return this;
  }
  clearContent() {
    for (let r = 0; r < this.rows; r++) {
      for (let c = 0; c < this.cols; c++) this.sheet.set(this.row + r, this.col + c, '');
    }
    return this;
  }
}

class FakeSheet {
  constructor(name) {
    this.name = name;
    this.maxRows = 1000;
    this.maxCols = 26;
    this.data = [];
    this.formats = {};
    this.charts = [];
    this.frozen = 0;
    this.rules = [];
    this.styleCalls = [];
  }
  set(r, c, v) {
    while (this.data.length < r) this.data.push([]);
    this.data[r - 1][c - 1] = v;
  }
  getName() { return this.name; }
  getMaxRows() { return this.maxRows; }
  getMaxColumns() { return this.maxCols; }
  getLastRow() {
    for (let r = this.data.length; r > 0; r--) {
      if ((this.data[r - 1] || []).some((v) => v !== '' && v !== undefined)) return r;
    }
    return 0;
  }
  getLastColumn() {
    let last = 0;
    this.data.forEach((row) => row.forEach((v, c) => { if (v !== '' && v !== undefined) last = Math.max(last, c + 1); }));
    return last;
  }
  getRange(row, col, rows = 1, cols = 1) {
    if (row < 1 || col < 1 || rows < 1 || cols < 1 || row + rows - 1 > this.maxRows || col + cols - 1 > this.maxCols) {
      throw new Error(`range ${row},${col} ${rows}x${cols} outside ${this.name} ${this.maxRows}x${this.maxCols}`);
    }
    return new FakeRange(this, row, col, rows, cols);
  }
  getDataRange() { return this.getRange(1, 1, Math.max(1, this.getLastRow()), Math.max(1, this.getLastColumn())); }
  insertRowsAfter(after, n) {
    if (after > this.maxRows) throw new Error('insertRowsAfter past the end');
    const fill = Array.from({ length: n }, () => []);
    while (this.data.length < after) this.data.push([]);
    this.data.splice(after, 0, ...fill);
    this.maxRows += n;
  }
  insertColumnsAfter(after, n) { this.maxCols += n; }
  deleteRows(start, n) {
    if (start < 1 || start + n - 1 > this.maxRows) throw new Error('deleteRows outside the sheet');
    if (this.maxRows - n <= this.frozen) throw new Error('cannot delete every non-frozen row');
    this.data.splice(start - 1, n);
    this.maxRows -= n;
  }
  deleteColumns(start, n) {
    if (start + n - 1 > this.maxCols || this.maxCols - n < 1) throw new Error('deleteColumns outside the sheet');
    this.data.forEach((row) => row.splice(start - 1, n));
    this.maxCols -= n;
  }
  setFrozenRows(n) { this.frozen = n; }
  getFrozenRows() { return this.frozen; }
  clear() { this.data = []; this.formats = {}; }
  getCharts() { return this.charts.slice(); }
  removeChart(c) { this.charts = this.charts.filter((x) => x !== c); }
  insertChart(c) { this.charts.push(c); }
  newChart() { return chain('chart'); }
  setConditionalFormatRules(rules) { this.rules = rules; }
  /** Rows below the header as arrays, blank trailing rows dropped. */
  rowsBelowHeader() { return this.getRange(1, 1, Math.max(1, this.getLastRow()), this.maxCols).getValues().slice(1); }
}

class FakeSpreadsheet {
  constructor() { this.sheets = [new FakeSheet('Sheet1')]; }
  getSheetByName(name) { return this.sheets.find((s) => s.name === name) || null; }
  insertSheet(name) {
    if (this.getSheetByName(name)) throw new Error('exists: ' + name);
    const s = new FakeSheet(name);
    this.sheets.push(s);
    return s;
  }
  deleteSheet(s) { this.sheets = this.sheets.filter((x) => x !== s); }
  getSheets() { return this.sheets.slice(); }
  getUrl() { return 'https://docs.google.com/spreadsheets/d/fake'; }
}

/** Loads the scripts into a fresh context. Returns the context (the scripts' globals) and the fakes' state. */
function load() {
  const ss = new FakeSpreadsheet();
  const state = { ss, mails: [], props: {}, triggers: [], locks: 0, released: 0 };
  const context = {
    console: { log() {}, error() {} },
    SpreadsheetApp: {
      getActiveSpreadsheet: () => ss,
      newConditionalFormatRule: () => chain('rule'),
      InterpolationType: { NUMBER: 'NUMBER' },
    },
    Charts: { ChartType: { BAR: 'BAR', COLUMN: 'COLUMN', PIE: 'PIE', LINE: 'LINE' } },
    LockService: {
      getScriptLock: () => ({ waitLock() { state.locks++; }, releaseLock() { state.released++; } }),
    },
    ContentService: { createTextOutput: (text) => ({ text, getContent: () => text }) },
    PropertiesService: {
      getScriptProperties: () => ({
        getProperty: (k) => (k in state.props ? state.props[k] : null),
        setProperty: (k, v) => { state.props[k] = String(v); },
        deleteProperty: (k) => { delete state.props[k]; },
      }),
    },
    MailApp: { sendEmail: (to, subject, body) => state.mails.push({ to, subject, body }) },
    Session: {
      getEffectiveUser: () => ({ getEmail: () => 'owner@example.com' }),
      getScriptTimeZone: () => 'Australia/Sydney',
    },
    Utilities: { formatDate: (d) => d.toISOString().slice(0, 10) },
    ScriptApp: {
      getProjectTriggers: () => state.triggers.slice(),
      deleteTrigger: (t) => { state.triggers.splice(state.triggers.indexOf(t), 1); },
      newTrigger: (handler) => {
        const t = { handler, getHandlerFunction: () => handler };
        const b = {
          timeBased: () => b, everyDays: (n) => { t.everyDays = n; return b; }, everyHours: (n) => { t.everyHours = n; return b; }, atHour: (h) => { t.hour = h; return b; },
          create: () => { state.triggers.push(t); return t; },
        };
        return b;
      },
    },
  };
  vm.createContext(context);
  const dir = path.join(__dirname, '..');
  for (const file of ['Code.gs', 'Rollup.gs']) {
    vm.runInContext(fs.readFileSync(path.join(dir, file), 'utf8'), context, { filename: file });
  }
  return { gs: context, state, ss };
}

module.exports = { load };
