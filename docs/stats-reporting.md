# Analytics: design

Status: **proposal, for the owner's agreement.** Nothing here is built. It replaces the earlier design (a "Send stats"
button handing a report to the browser, received by a Cloudflare Worker into D1): the owner decided on 2026-12-07 to
give the app the `INTERNET` permission, keep "works totally offline" as the promise, and receive reports in a Google
Sheet through an Apps Script web app. The Cloudflare receiver (`stats/`, `stats.yml`) is retired with it.

Decisions still open are marked **Decide:** and gathered at the end.

## What it is for

Product direction. The questions, in the order they matter:

- Which puzzles and tiers get played, finished, abandoned and come back to.
- Whether the tiers are really ordered (Hard slower and less often finished than Standard, Expert than Hard) on real
  players, not on the hints' synthetic walks.
- **Which daily boards are abandoned by players who usually finish that puzzle**: a difficulty spike in a generator,
  or a technique the walkthrough and hints don't teach. A daily board is `hash(date, puzzle, tier)`, so the dashboard
  can regenerate the exact board.
- Where hints are needed most, and where they fall back on the answer.
- Whether new players get through the walkthrough and their first boards.
- How the look (Classic or Arcade), Levels and Training are used.

## Who reports, and how consent works

| Where the app came from | Default | The player can |
|---|---|---|
| Google Play, new install | **On**, said on the welcome screen | Turn it off in Settings |
| Web build, new player | **On**, said on the welcome screen | Turn it off in Settings |
| F-Droid (any client), a downloaded APK, unknown | **Ask once** (a card on Home after the first solve, the reminder offer's pattern) | Answer yes or no; change it in Settings |
| Anyone who already played before this release, any store | **Ask once** | As above |

- **Read once, stored, never escalated.** On the first launch of the analytics build the app works out the mode and
  stores it (`stats_mode`: `on`, `ask`, `yes`, `no`). Only the player moves it towards sending (`ask` to `yes`, or
  turning the switch on). A later change of installer (Play taking over updates of an F-Droid install, possible because
  every store ships the same signed APK) never moves `ask` or `no` to `on`.
- **Installer:** `PackageManager.getInstallSourceInfo` (Android 11+; `getInstallerPackageName` below). Only
  `com.android.vending` counts as Play. Everything else, including no answer, is treated as F-Droid. f-droid.org's own
  website offers the APK as a download, which installs exactly like a GitHub sideload, so a sideload cannot be told
  from F-Droid and is asked.
- **Web:** a new player is one with no progress in storage at first load of the analytics build.
- **The F-Droid listing:** no Tracking anti-feature is expected (no one who got the app outside Play is reported
  without saying yes; no third-party library; the receiver's code is in the repo). Say so in the `fdroiddata` merge
  request for the release, with a link to this document.

**Decide (D1): what a default-on player sends.**
- *(a) Recommended:* default-on players send **anonymous rows**, with no install ID. Saying yes (from `ask`), or
  choosing "Include my history" in Settings, adds the install ID. This keeps a persistent identifier behind consent
  everywhere, which is the safe reading of the EU's ePrivacy rule for EU players, and loses only per-player history
  (retention, "usually finishes") for default-on players.
- *(b)* Everyone who sends includes the install ID. More history, weaker footing for EU players.

## What is sent

Settings shows the last report exactly as sent ("What's sent"), and a Reset ID button.

### The install ID

128 random bits as a UUID (`SecureRandom` on Android, `crypto.getRandomValues` on the web, behind the platform seam),
made on the first send that includes it. Derived from nothing. Reset makes a new one. Android Auto Backup carries it
to a new phone, on purpose.

### The game ID

Every board a player starts gets a random 64-bit `game` id, kept on its saved game, never reused, never linked to the
player. It lets a board that was abandoned in one report and finished in a later one be counted once (the later row
wins). It is not a player identifier, so anonymous rows carry it.

### Rows

A report is a batch of **finished facts**, never running totals: the Sheet only appends, so each fact is sent once
when it can no longer change.

**A play row** is written when a board ends:
- solved, or lost (Pointers, Mines), at that moment;
- abandoned: a board opened and not solved when the local day it was last played on ends (sent with the next report).
  If the player comes back and solves it, a second row with the same `game` and `result = solved` follows.

| Column | Example | Notes |
|---|---|---|
| `received` | 2026-12-08T09:14:03Z | written by the receiver |
| `install` | 0b6c5e2a-… | blank when anonymous (D1) |
| `game` | 5f1c9a20d3e4b7a1 | per board |
| `app` | 1.54.412 | |
| `platform` | android / web | |
| `store` | play / fdroid / web | `fdroid` means "not Play" |
| `puzzle` | mambo | the code id, not the display name |
| `tier` | HARD | |
| `mode` | daily / archive / random / level | |
| `board` | 2026-12-07 | daily and archive: the board's date; level: the level number; random: blank |
| `played` | 2026-12-07 | the player's local date |
| `hour` | 21 | local hour the board ended (**Decide, D2**) |
| `result` | solved / abandoned / lost | |
| `seconds` | 402 | on the clock |
| `moves` | 61 | |
| `hints` | 3 | counted hints |
| `fallbacks` | 1 | hints that fell back on the answer |
| `taught` | quota,quota,what-if | the hinted techniques in order (`SavedGame.taught`) |
| `undos` | 4 | |
| `restarts` | 0 | |
| `first` | true | the player's first board of this puzzle |
| `walkthrough` | finished / skipped / none | for a puzzle's first board |

**A send row**, one per report, describes the device and settings at that moment:
`received`, `install` (or blank), `app`, `platform`, `store`, `plays` (rows in this report), `language`, `screen`
(phone / tablet / wide, by width class), `look` (classic / arcade), `dark` (true / false), `reducedMotion`,
`fontScale` (1.0 / 1.3 / larger), `reminder` (on / off), `streak` (current length), `levels` (current level),
`trainingPassed` (count). Never: device model, OS build, IP address, time zone, contacts, anything typed.

**Training and Levels.** A level board is a play row with `mode = level`. A Training practice is **not sent** in v1;
see D4.

**Lab puzzles** (`test:` in Settings) are left out of everything else the app records. **Decide (D3):** send their
play rows (Quartets and Who's Who table would gain real data), or keep them out.

**Crash reports.** **Decide (D4):** an uncaught-exception handler that stores the stack trace and sends it in the next
report (`errors` tab: `received`, `app`, `platform`, `puzzle` if on a board, the trace). Recommended for v1: it is
small, and the app has no crash data outside Play's vitals.

### Sending

- **When:** when the app opens and after each solve, if the mode allows, there are rows waiting, and nothing was sent
  in the last 10 minutes. Never in the background: nothing wakes the app to send.
- **Android:** `HttpURLConnection` on a background coroutine. No dependency added.
- **Web:** `fetch` with `mode: "no-cors"` and a `text/plain` body. Apps Script answers through a redirect that a
  `no-cors` page cannot read, which doesn't matter: a resolved fetch counts as sent. The CSP's `connect-src` gains
  `https://script.google.com https://script.googleusercontent.com`.
- **Queue:** rows wait in the `KeyValueStore` (so the web build's export/import carries them), at most 500; the oldest
  go first when full. A failed send keeps them. A batch carries at most 200 rows.
- **Duplicates:** Android sees the receiver's answer; the web does not. A row might arrive twice; the nightly rollup
  keeps one row per (`game`, `result`).
- **Offline is untouched:** a send that fails costs nothing and shows nothing.

### What the app has to start recording

Following `docs/REWARDS.md`, figures are derived from records, and every new record loads old saves
(`SaveCompatibilityTest`):

- `game` id, `first`, `walkthrough`, `fallbacks`, `undos` and `restarts` counts on `SavedGame` (defaulted), so an
  abandoned board's row can be built from its save.
- The board-opened marker that makes "abandoned" knowable: the save already exists for every board with a move; a board
  opened and left with no move is recorded as `moves = 0`.
- `stats_mode`, the install ID, the queue, and the last report (for "What's sent").

## Receiver: Apps Script

- **One spreadsheet, owned by the owner's Google account**, tabs `plays`, `sends`, `errors`, `daily`, `Dashboard`.
  The script is a web app deployed "execute as me, anyone can call". The URL can only append; nobody calling it can
  read the Sheet. The script's source is in the repo (`stats/apps-script/`), deployed by hand.
- **`doPost`:** parse the JSON, reject (and drop silently) anything over 64 KB, any schema but 1, an unknown puzzle id or
  tier, a malformed UUID, date or number, or more than 200 rows. Take the script lock, append all rows with one
  `setValues` per tab, return `ok`. Apps Script never sees the caller's IP address, so none is stored.
- **Deletion on request:** a `deleteInstall(id)` function the owner runs from the editor removes every row with that
  install ID. Anonymous rows cannot be tied to anyone, so there is nothing to delete for them.
- **Nightly trigger** (`rollup`): rebuilds `daily` from `plays` (below), and emails the owner if the spreadsheet passes
  2 million cells.

## Sheet size

A spreadsheet holds at most 10 million cells, and gets slow well before that. A play row is 22 cells and is by far
the largest tab. At three boards a day per active player:

| Daily active players | Cells a year in `plays` | Time to 10M cells |
|---|---|---|
| 100 | 2.4M | about 4 years |
| 1,000 | 24M | about 5 months |
| 10,000 | 240M | about 2 weeks |

Today's evidence suggests the first row: about 1,000 GitHub downloads in total across every release, plus Play
(not visible from here) and the web.

So: **the dashboard reads only `daily`** (a few thousand rows a year whatever the player count), built from day one,
and the 2 million cell email gives months of warning at current numbers. Rotation is future work: when the email
comes, the nightly trigger moves `plays` rows older than 90 days to a spreadsheet per quarter ("Daybook plays
2027-Q1") after rolling them up, so the live spreadsheet stays small for good. About 30 lines of Apps Script, written
when needed, not before.

## Dashboard

In the same spreadsheet: a `daily` tab built nightly, and a `Dashboard` tab of charts and tables over it.
**Decide (D5):** Sheets charts (recommended to start: nothing else to set up) or Looker Studio (free, reads the Sheet,
nicer filters, one more thing to maintain).

`daily`: one row per (date, puzzle, tier, mode, store): plays, solved, abandoned, lost, distinct installs (consented
rows), median and 90th-percentile seconds, hints per play, fallbacks per play, first boards, walkthroughs finished and
skipped. Duplicates removed by (`game`, `result`), and a `game` that was abandoned then solved counts once, as solved.

The panels, top to bottom:

1. **Headline, last 7 and 30 days:** plays, solve rate, consented players active, reports received, share by store and
   platform.
2. **Popularity:** plays by puzzle, split by mode (daily, archive, random, level); the 39 puzzles ranked.
3. **Tier ladder:** per puzzle, solve rate and median time on each tier side by side, flagged red where a harder tier
   is quicker or more often solved than the one below it.
4. **Abandon heat map:** puzzle by tier, abandoned ÷ (solved + abandoned), last 30 days.
5. **Board spikes:** daily boards whose abandon rate is well above that puzzle and tier's 30-day rate, with at least
   5 plays, newest first, with the date to regenerate.
6. **Hints:** hints per solve and fallback rate per puzzle and tier, beside the rates `docs/TEACHING.md` measured on
   synthetic walks; the techniques hinted most, per puzzle (from `taught`).
7. **New players:** walkthrough finished vs skipped per puzzle, and the first board's solve rate for each.
8. **Retention (consented installs only):** weekly cohorts by first report, share still sending in weeks 1-8.
9. **Levels:** players reaching each level, and where they stop.
10. **Settings and devices:** Classic vs Arcade, dark mode, reduced motion, font scale, language, screen class,
    reminder on, app version adoption.
11. **Errors** (if D4): crashes per version and puzzle.

## Insights it should give

Each is a question, what answers it, and the decision it feeds.

| Question | From | Feeds |
|---|---|---|
| Which puzzles do people choose, and come back to? | plays by puzzle and mode; repeat plays per consented install | which puzzles get work, which are candidates to drop from Today's three or the home order |
| Are the tiers really ordered? | panel 3 | tier retuning (`TierNotes`, generator gates); the first real check of the measured "tier depth" |
| Which boards are too hard? | panel 5 | a generator fix, or a technique to teach; regenerate the board from its date |
| Which techniques do players need explained? | `taught` counts, hints per solve | walkthrough content, Training courses, guide pages |
| Where do hints give up? | fallbacks per puzzle vs `docs/TEACHING.md` | new teacher rungs; whether the measured fallback table matches real play |
| Do new players get through their first board? | panel 7 | walkthrough changes; `PuzzleOrder.GENTLEST` and the starter three (`TodaysThree.starter`) |
| Do people stay? | panel 8 | whether the daily habit holds; the reminder's value |
| How far do Levels go? | panel 9 | Levels' difficulty curve (`core/LevelSpread.kt`) |
| Classic or Arcade? | panel 10 | issue #418's open question, answered by what players keep |
| Who's Who graph or table? Quartets? | lab plays (if D3) | issue #525; whether Quartets graduates |
| When do people play? | `hour` (if D2) | the reminder's default hour |
| Is it slow or crashing anywhere? | errors and median times by version (if D4) | release regressions |
| Mis-taps and friction | undos and restarts per move, per puzzle | input fixes (drag, double-tap timing) |
| Population solve times | panel 3's medians | baselines `docs/REWARDS.md` says need real data; never shown to players as a percentile, the sample is biased |

**Reading it honestly:** default-on players are almost all from Play and the web; F-Droid players are the ones who
said yes. Compare stores before reading anything as "players". Denominators come from outside: Play Console (installs,
uninstalls, retention, vitals), GitHub release downloads, and request counts on our F-Droid repo if that is ever set
up (below).

## Store download counts (unchanged from the earlier design)

- **Our F-Droid repo:** GitHub Pages keeps no logs. Moving knowhowit.com.au's DNS (afraid.org today) to Cloudflare and
  proxying it would count APK and index requests per path. A change to the whole domain, not this app; not planned.
- **f-droid.org** shows no per-app counts. Its public metrics publish only the most-requested paths per mirror per week,
  and Daybook won't show up there in practice.

## What changes outside the app

All in the release that adds sending, so no published claim is ever wrong:

- `PRIVACY.md`: what is sent (this document's tables), who gets it by default, how to turn it off, Reset ID, that no
  IP address is stored, where it lives (a Google Sheet owned by the developer), how to ask for deletion.
- `fastlane/metadata/android/en-US/full_description.txt` (Play and F-Droid): "collects nothing" becomes what is
  collected and that it can be turned off; "works totally offline" stays.
- README (offline section and the permissions line), the web "Get the app" card (`WebPlatform.kt`), the manifest
  comment, `Notice.kt`'s doc comment, `docs/play/LISTING.md`'s Data safety notes.
- Play Console Data safety (the owner, by hand, before that release reaches Play): app activity and diagnostics
  collected for analytics, not shared, encrypted in transit, deletion on request; whether optional depends on D1.
- The developer notice (`Notice.current`, "Thinking about stats") promised a tap-to-send button and no internet
  access. It is replaced, in the same release, by a notice saying what changed (draft below).
- "What's new" (`changelogs/default.txt`) and the `version.txt` middle number (a new setting).
- CLAUDE.md gains a short Analytics section; `docs/TODO.md`'s stats entry is rewritten.

### Draft notice

> **About stats**
>
> Daybook now sends a few numbers about the puzzles you play: which ones, how long they took, whether you finished,
> and how many hints you used. It's so I can see which puzzles people enjoy and which daily boards are too hard.
>
> There's no name, account or location in it, and nothing you type. You can see exactly what's sent, or turn it off,
> in Settings. The game still works completely offline.
>
> Thanks to everyone who wrote in about the idea. If you have thoughts, I'd still like to hear them.

(For players in `ask` mode the notice is followed by the Home card that asks, so the wording above fits both.)

## Decisions for the owner

| | Question | Recommended |
|---|---|---|
| D1 | Default-on players: anonymous rows, or with the install ID? | Anonymous; the ID only with a yes |
| D2 | Send the hour a board ended? | Yes (reminder hour; harmless) |
| D3 | Send lab puzzles' plays? | Yes, marked `lab`; never in totals |
| D4 | Crash reports in v1? | Yes |
| D5 | Dashboard in Sheets or Looker Studio? | Sheets first |
| D6 | The notice text above | As drafted |
| D7 | Sideloads and unknown installers asked, not defaulted on | Yes (settled 2026-12-07) |
