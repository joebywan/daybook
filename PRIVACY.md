# Daybook privacy policy

Daybook sends a few puzzle stats, and nothing else. You can see exactly what is sent, or turn it off, in Settings.

- There are no accounts, no advertising and no third-party SDKs. Every puzzle is generated on your device and works
  offline.
- Your puzzle progress, streaks and statistics are stored on your own device, and are removed when you uninstall the
  app.

## Puzzle stats

So the developer can see which puzzles people enjoy and which daily boards are too hard, the app sends a small report
now and then (when it opens, and after a solve, at most once every ten minutes). A report holds:

- **The boards you played:** which puzzle and tier, daily, archive, random or level, the board's date or level, the
  date and hour you played it, whether you solved it, left it or lost it, the time on the clock, moves, hints, undos and
  restarts, the techniques the hints named, whether it was your first board of that puzzle and whether you watched its
  walkthrough, how you opened it and which button you pressed after solving it, and whether you opened the share card.
- **Counts of what you used that day**, such as the archive, Settings, the rules sheet or a hint (a number per day,
  not each tap).
- **Your settings:** language, screen size (phone, tablet or wide), look (Classic or Arcade), dark mode, reduced motion,
  text size (in three steps), whether the reminder is on, your current streak, level and number of training passes.
- **Which app:** its version, Android or web, and where it came from (Google Play, another source, or the website).
- **Crash reports:** if the app stops with an error, the error's technical trace and the puzzle that was open.
- **An install ID:** a random number made by the app, linked to nothing else, so reports from one install can be put
  together. **Reset ID** in Settings replaces it, which breaks the link to everything sent before.

It never holds your name, an account, your location, your time zone, your device's model, your contacts or anything
you type. Reports go to a Google Apps Script owned by the developer, which stores them in a Google Sheet; the script
does not see or keep your IP address. They are used only to improve the game, never sold or shared, and kept no longer
than they are useful.

**Who sends them by default:** a new install from Google Play and a new player of the web version send stats unless
they turn them off, and the welcome screen says so. Everyone else (F-Droid, a downloaded APK, and anyone who played
before stats were added) is asked once, and nothing is sent unless they say yes. Turning stats off in Settings stops
sending at once and drops anything waiting to be sent. To have what was sent deleted, email
daybookfeedback@knowhowit.com.au with your install ID (Settings shows it, with a Copy button).

A few links, such as "Read the guide" on a puzzle's rules, open a web page in your browser. The browser's request is
handled like any other visit to that site.

Daily puzzles are generated on your device from the date. They are not downloaded, so the app never
contacts a server to fetch them.

If Android's own backup is enabled on your device, your progress file may be included in that
backup, which is handled by Google under their terms, not by this app.

## Web version

The web version at https://knowhowit.com.au/daybook/ works the same way. Your progress is stored in
your browser's local storage on your own device, and it sends the same puzzle stats as the app, which you can turn off
in Settings. A backup is a file you download yourself. The site is hosted on GitHub Pages, whose servers may keep standard
access logs (such as IP address and browser), as any web host does; that is handled by GitHub under
their terms, not by this game.

Messages from the developer are built into each release and shown once; nothing is fetched. Their "Send feedback"
button opens your own mail app addressed to daybookfeedback@knowhowit.com.au. If you send one, I receive your email
address and what you wrote, and use them only to read and reply to your feedback.

Contact: https://github.com/joebywan/daybook/issues
