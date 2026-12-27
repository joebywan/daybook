# Analytics receiver (Google Apps Script)

The receiver, nightly rollup and dashboard for the app's analytics reports, as designed in
`docs/stats-reporting.md`. It runs as an Apps Script bound to one Google Sheet owned by the owner's account,
deployed by hand as a web app. Nothing here is built or deployed by CI.

| File | What it is |
|---|---|
| `Code.gs` | The constants (puzzle ids, enums, limits), `doPost` (validate, append), `setup`, `deleteInstall` |
| `Rollup.gs` | `rollup`: dedupes plays, rebuilds `daily` and the `Dashboard` tab, warns past 2 million cells |
| `appsscript.json` | The manifest: time zone, V8, the web app settings and the scopes |
| `test/` | Node tests with small fakes of the Apps Script services |

## Tests

No dependencies, Node 18 or later:

```bash
cd stats/apps-script
node --test
```

## Deploying

1. **Create the Sheet.** In Google Drive (the owner's account), New > Google Sheets > Blank spreadsheet. Name it
   "Daybook analytics".
2. **Open the script editor.** In the Sheet, Extensions > Apps Script. Name the project "Daybook analytics".
3. **Show the manifest.** Project Settings (the gear on the left) > tick "Show "appsscript.json" manifest file in
   editor".
4. **Paste the files.** Back in the Editor (`<>` on the left):
   - Open `Code.gs`, select everything, and paste this folder's `Code.gs` over it.
   - Files `+` > Script, name it `Rollup` (the editor adds `.gs`), and paste this folder's `Rollup.gs`.
   - Open `appsscript.json` and paste this folder's `appsscript.json` over it.
   - Save (Ctrl/Cmd+S).
5. **Run `setup()` once.** Choose `setup` in the function list at the top of the editor and press Run. Google asks for
   permission: Review permissions > the owner's account > Advanced > Go to Daybook analytics (unsafe) > Allow. (The
   warning is Google's for any script not verified by Google; this one is ours.) It asks for: this spreadsheet only,
   triggers, sending email as you (the size warning), the menu, and your email address (where the warning goes).
   `setup` makes the tabs `plays`, `ui`, `sends`, `errors`, `daily` and `Dashboard`, removes the empty `Sheet1`, and adds
   a daily trigger that runs `rollup` between 3 and 4 am Sydney time. Running it again changes nothing.
6. **Deploy the web app.** Deploy > New deployment > the gear next to "Select type" > Web app.
   - Description: `v1`
   - Execute as: **Me**
   - Who has access: **Anyone**
   - Deploy, and authorise again if asked.
7. **Copy the URL.** The deployment shows a Web app URL ending in `/exec`. That is the address the app sends to.
   (Never the `/dev` URL: it only works for the owner.)
8. **Check it.** Opening the `/exec` URL in a browser shows `ok`. From a terminal, a valid report should add a row to
   `sends` (and one to `plays`):

   ```bash
   curl -sL -H 'Content-Type: text/plain' --data '{"schema":1,"install":"0b6c5e2a-1f2d-4c3b-9a8e-7d6c5b4a3f2e","app":"1.54.412","platform":"web","store":"web","send":{"language":"en","screen":"phone","look":"arcade","dark":false,"reducedMotion":false,"fontScale":"1.0","reminder":false,"streak":0,"levels":0,"trainingPassed":0},"plays":[{"game":"0000000000000001","seq":1,"puzzle":"sudoku","tier":"STANDARD","mode":"daily","board":"2026-12-07","played":"2026-12-07","hour":9,"result":"solved","seconds":300,"moves":50,"hints":0,"fallbacks":0,"taught":"","undos":0,"restarts":0,"first":true,"walkthrough":"finished","three":true,"from":"home","next":"done","shared":false}]}' '<the /exec URL>'
   ```

   It answers `ok` whatever happens; look at the Sheet to see whether the rows arrived. Delete the test rows after
   (`deleteInstall('0b6c5e2a-1f2d-4c3b-9a8e-7d6c5b4a3f2e')`, below).
9. **Build the dashboard once** to see it without waiting for the night: reload the Sheet, then Daybook > Rebuild daily
   and Dashboard now (or run `rollup` in the editor).

### Updating the script

Paste the changed files, save, then Deploy > Manage deployments > the pencil on the existing deployment > Version:
**New version** > Deploy. The `/exec` URL stays the same. (Deploy > New deployment would make a new URL, which the
app does not know.) A change to `rollup` alone needs no new deployment: triggers and menu items always run the saved
code. A change that adds a trigger needs `setup` run once more after saving.

A new puzzle or UI event needs its id added to the lists at the top of `Code.gs` (the app's tests compare the puzzle
list with `PuzzleRegistry`), then a new version deployed **before** the app release that sends it: until then, every
report holding it is dropped whole.

## Running it

- **Deleting a player's data:** reload the Sheet, Daybook > Delete an install's rows..., and paste the install ID the
  player quoted (Settings shows it). Or in the editor, a scratch function `function del() { deleteInstall('<id>'); }`,
  Run, then remove it. It removes every row with that install in `plays`, `ui`, `sends` and `errors`; the next rollup
  takes them out of `daily` and the Dashboard (run `rollup` to do it now).
- **Size:** the nightly rollup emails the owner, at most once a week, once the spreadsheet passes 2,000,000 cells
  (a spreadsheet holds 10 million). Then it is time for the rotation `docs/stats-reporting.md` describes under
  "Sheet size".
- **Errors:** nothing emails the owner about new `errors` rows. An hourly email did from 20 to 27 December 2026 and was
  taken out (one known crash filled the inbox); the owner's daily "Daybook repo grooming" scheduled task reads the tab
  and says so only when something needs doing. A deployment from those days still has the hourly trigger: once this
  code is pasted and saved, the trigger's next run removes it (`errorAlert` does nothing else now), as does `setup`.
- **Failures:** Apps Script emails the owner when a trigger fails (the default notification), and Executions (left
  bar) lists every `doPost` and `rollup` run with its log. `doPost` logs any exception it swallowed as `doPost: ...`.
  If the web app cannot open the spreadsheet under the narrow `spreadsheets.currentonly` scope (the log says so), change
  that line of `appsscript.json` to `https://www.googleapis.com/auth/spreadsheets`, save, run `setup` to authorise
  again, and deploy a new version.

## What the receiver accepts

The payload contract is in `docs/stats-reporting.md` and the constants at the top of `Code.gs`. A report is dropped
whole, and still answered `ok`, if it is over 64 KB (UTF-8), not JSON, not `schema: 1`, has a malformed install UUID
(lowercase, version 4), app version, date (a real `YYYY-MM-DD`), time (`YYYY-MM-DDTHH:MM:SSZ`), count (a whole number
0 to 10^9) or boolean, an unknown puzzle id, tier or other enum value, more than 200 plays, 200 UI rows or 5 errors,
or a trace over 8,000 characters. `board` may be a date, a level number or blank for any mode.

**A batch must fit 64 KB as well as 200 rows**: a play row is about 380 bytes of JSON, so 200 plays come to about
76 KB, and such a report is dropped. The sender caps a batch by its size too.

## The rollup

`rollup()` reads the four raw tabs once and writes values only (no formulas over the raw tabs):

- **Dedupe:** one row per `game`: solved beats lost beats abandoned, and of equal results the one received last. A
  board abandoned in one report and solved in a later one counts once, as solved; a row sent twice counts once.
- **`daily`:** one row per (played date, puzzle, tier, mode, store): plays, solved, abandoned, lost, distinct
  installs, median and 90th-percentile seconds **of solved boards** (nearest rank), hints and fallbacks per play,
  first boards, walkthroughs finished and skipped, Today's three boards. Lab puzzles (`test-` ids) are left out.
- **`Dashboard`:** rebuilt from scratch each night: the design's 16 panels as tables of values, with Sheets charts on
  the right for popularity, Levels, Today's three, modes and play patterns, a red flag column on the tier ladder, and
  colour scales on the abandon heat map and retention. Then a table of taps off the board, and the lab puzzles' own
  table, the only place they appear. Windows count back from the rollup's date (Sydney): plays by the player's
  `played` date, reports and crashes by the date received (UTC).
- **Board spikes:** daily boards (daily or archive plays of a dated board) of the last 30 days with at least 5 plays,
  whose abandon rate, abandoned / (solved + abandoned), is over twice the puzzle and tier's rate over the same 30
  days and at least 20 points above it.
- **Play patterns** (each player's last 30 days, boards in `seq` order, first rule that matches):
  fewer than 3 boards: *too few boards*; at least half level boards: *levels*; every board one of the day's three:
  *Today's three only*; at least 2 steps, and 40% of steps, one tier up on the same puzzle: *tier ladder*; at least
  60% of steps to another puzzle on the same tier, over 3 or more puzzles: *puzzle sweep*; one puzzle at least 60% of
  boards: *one favourite*; else *mixed*. In `playPattern_`.

## What Sheets could not do as designed

- **Panel 6** cannot set real players' fallback rates beside `docs/TEACHING.md`'s synthetic ones: that table is prose
  in a doc. The panel shows the real rates; compare by eye.
- **Panel 12**'s "which slot is skipped most": a play row does not say which slot of Today's three a board filled, and a
  board never opened sends nothing. The panel shows the three's boards that were opened, by puzzle, instead.
- **Panel 8** counts a week as retained when the install sent a report that week; the app sends only when it has rows,
  so it is "played that week".
- Charts are Sheets' embedded charts over the Dashboard's own tables, so they have no filters (by store, by date range);
  Looker Studio (D5) would add those.
