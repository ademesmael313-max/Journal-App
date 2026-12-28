# Ledgerline

A private, **100% offline** Android trading journal. No account, no backend,
no analytics — and no `INTERNET` permission. Your trades never leave the
device unless you explicitly export a backup.

## Features

- **Trade entry** — partial fills (multiple entries/exits), planned vs. actual
  prices, fees, contract multiplier/FX conversion, live P&L + R-multiple
  preview, and a built-in position-size calculator.
- **Journal** — searchable timeline grouped by day, filters, swipe-to-edit /
  swipe-to-delete with Undo.
- **Missed Trades** — long-press the + button → "Log missed trade" to capture
  valid setups you saw but skipped (<15s: symbol, long/short, setup, reason,
  optional screenshot/prices; date/time defaults to now). Missed trades live
  in a separate table (schema v3) and never affect real P&L, win rate, equity,
  drawdown, or rule streaks. Fill the outcome later (hit target / stop /
  neither / unknown) to see labelled hypothetical R. Journal has a Taken /
  Missed segmented filter with dashed missed cards; Insights shows missed
  counts by reason/setup/hour plus winners-missed vs losers-avoided
  hypothetical R. Exported to its own CSV (`ledgerline-missed-trades.csv`);
  included in full backups.
- **Insights** — equity curve (drag to scrub), drawdown chart, 30-day P&L
  calendar, breakdowns by setup/symbol/weekday/hour/emotion, and a dashed
  "what-if excluding symbol" hindsight overlay.
- **P&L calendar** (Insights → P&L calendar) — full month view of daily
  realized P&L by exit day (partial exits count on the day they close, device
  time zone), swipeable months, per-account or single-currency all-accounts,
  $ / R / % of day-start balance toggle, hide-amounts eye, checklist/news
  day markers, weekly totals, and a day sheet with intraday cumulative P&L,
  the daily note, and tap-through to each trade.
- **Session tracker** (Today strip → Session tracker) — which market
  sessions are open now and what opens/closes next: a 24-hour dial in
  device time (overlaps highlighted), four session cards with city-local
  times and progress, a draggable timeline preview, and per-session
  performance. Sessions are editable (defaults: Sydney 07:00–16:00,
  Tokyo 09:00–18:00, London 08:00–17:00, New York 08:00–17:00, each in
  its own time zone so daylight saving is automatic); the forex week
  runs Sunday 17:00 to Friday 17:00 New York time, weekends and holidays
  have no sessions. Trades are tagged by entry time — overlapping trades
  count in every session they were entered in. Optional pre-open/pre-close
  alerts with quiet hours (alarms re-arm on reboot and time-zone change;
  exact-alarm permission is explained before it's requested in Settings).
- **Playbook** — define setups with rules checklists and track each setup's
  real win rate / avg R / net P&L; attach example chart screenshots; a tag
  library (emotion, mistake, market condition) auto-seeded with starter tags.
- **Today** — today's P&L, open trades, a daily **loss-limit meter**, and a
  daily review (mood, discipline score, lesson, pre-market checklist).
  Note the two "today" definitions: the Today screen and loss meter count
  whole trades by close date, while the home-screen widget and P&L calendar
  count each exit on the day it closes (partial exits included) — the Today
  card says so under its headline.
- **Rule Streaks** — rewards discipline, not profit: a day is "clean" when
  every trade followed its setup's rules, the loss limit was respected, and
  the daily review was saved. Streak card on Today expands (shared element)
  into a calendar detail with per-day failure reasons and your most-broken
  rule. Rule outcomes are snapshotted onto each trade (schema v2), so editing
  a setup later never rewrites history; pre-feature trades are "not rated".
- **Trade Replay** — open any closed trade (Trade detail → "Replay trade")
  or hit "Replay unreviewed this week" in the Journal. The trade becomes a
  Plan → Entry → Exit → Lesson card story (swipe/tap, segmented progress,
  pinch-to-zoom screenshots, voice notes that only play on tap) with the
  setup checklist snapshot, plan-vs-actual differences, fills, P&L/R,
  holding time, mistake tags, notes, an editable "next time" line, and
  "Mark as reviewed" (schema v4). Any single card can be exported as an
  image via the share sheet with money amounts and account name hidden.
- **Home-screen widget** (Glance) — today's realized P&L with a one-tap add
  button (small), plus remaining daily-loss-limit bar, trades-today and
  open counts (medium). You pick one account when placing the widget
  (amounts never mix currencies); widget P&L attributes each exit to its
  own date, so partial exits count on the day they close. Updates are
  pushed on trade/account/limit changes, at midnight, and on time-zone
  changes (no polling). Settings → Security → "Hide widget amounts" shows
  limit percentages only (on by default when the app lock is enabled).
- **Screenshots** — attach chart images to trades (BEFORE/DURING/AFTER) and
  setups (EXAMPLE) via the system photo picker; stored privately on-device.
- **Backup & restore** — full `.zip` backup (database + screenshots) and
  trades CSV import/export, via the system file picker (Settings → Backup & data).
- **App lock (optional)** — biometric / device-credential gate that re-locks
  when the app is backgrounded (Settings → Security). Never locks you out when
  no authenticator is enrolled.
- **Exact money math** — `BigDecimal` everywhere for prices/P&L; P&L is always
  shown with color **and** sign **and** icon, never color alone.

## Tech stack

Kotlin · Jetpack Compose + Material 3 · single Activity · MVVM/UDF
(StateFlow) · Room (exported schema) · DataStore · Hilt · WorkManager ·
Navigation Compose (type-safe routes) · Gradle Kotlin DSL + version catalog ·
minSdk 26 / targetSdk 35. Room schema v4 (v3→v4 adds replay `next_time_line`/`reviewed_at`; v2→v3 added the `missed_trades`
table; migrations are explicit — no destructive fallback).

## Building

Prerequisites: JDK 17 and the Android SDK (API 35). Easiest path: open the
project in Android Studio and let it sync, or use the Gradle wrapper from a
terminal.

### Debug APK (quickest way to try it)

```bash
./gradlew assembleDebug
# → app/build/outputs/apk/debug/app-debug.apk
```

Install it with Android Studio's Run button, `adb install app/build/outputs/apk/debug/app-debug.apk`,
or copy the APK to a device.

### Signed release APK

1. Generate a keystore **once** (keep it safe — losing it means you can't
   update the app under the same identity):

   ```bash
   keytool -genkeypair -v -keystore ledgerline-release.jks -alias ledgerline \
           -keyalg RSA -keysize 2048 -validity 10000
   ```

2. Copy `keystore.properties.example` to `keystore.properties` (repo root) and
   fill in your passwords. Both `keystore.properties` and `*.jks` are
   git-ignored; never commit them.

3. Build:

   ```bash
   ./gradlew assembleRelease
   # → app/build/outputs/apk/release/app-release.apk
   ```

   The release build has R8 minification + resource shrinking enabled.
   Without `keystore.properties` the release APK builds unsigned (fine for
   local testing).

### Tests

```bash
./gradlew testDebugUnitTest   # BigDecimal calculators + CSV codec
```

## Backup format

The full-backup `.zip` contains `manifest.json` (app/db versions),
`ledgerline.db` (Room database), and `screenshots/*`. Restoring replaces the
current journal and restarts the app. The trades CSV uses one row per trade
with volume-weighted average entry/exit columns; importing creates a single
entry and exit per trade at those averages. Missed trades export to a
separate CSV with columns `symbol,direction,setup,reason,missedAt,entryPrice,
stopPrice,targetPrice,outcome,note,hypotheticalR` (hypothetical R blank when
not computable).

## Privacy

Ledgerline has **no INTERNET permission** in its manifest. Data lives in the
app's private storage; `android:allowBackup="false"` keeps it out of cloud
backups. Exports only happen when you pick a destination in the system file
picker.
