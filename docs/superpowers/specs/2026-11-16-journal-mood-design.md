# Journal + Mood — Design

**Date:** 2026-11-16
**App:** Dayline (proposed; `com.dayline.app`)
**Platform:** Android only

## Intent and why

You have used Writeaday for 5+ years and are paying for plain function. It is buggy
(the Android quick actions do not work, and visiting settings trips the security
lock) and it has no mood charts. This app keeps the parts you liked — the today
feed and the weekly summary — and adds the mood side, without the paywall and
without the bugs. It is local-first: no account, no server, no subscription, no
ads. One-time donations are optional and only cover costs.

## Goals

- Write and reread journal entries. A day holds several entries, each with its own
  time. Plain text, no title, no rich text.
- Mood: five emoji levels (😞 😕 😐 🙂 🤩). Multiple check-ins per day, plus a
  day-level mood used by the calendar and charts. The day-level mood is an explicit
  override; when it is not set, the latest check-in of the day is used.
- Home: a strip of the last 7 days (weekday, mood emoji, entry pips) above today's
  mood and today's entries.
- Calendar: month grid with entry pips and a mood emoji per day, a month pager, and
  tap-a-day to write or backfill a missed day.
- Mood screen: an emoji month grid plus a trend line for the visible month, with a
  pager. No averages.
- Search across entries: one box, no filter row.
- Daily reminder at a time the user picks (time only, no day scheduling).
- App lock using the device credential (biometrics / device PIN-pattern-password).
  Off by default; set from Settings after setup.
- Import a Writeaday `.realm` backup (entries and moods) and export/import a JSON
  backup for moving devices or reinstalling.
- An app shortcut / quick-settings tile that jumps straight into a new entry.
- Built robust enough for anyone, not just the author.

## Non-goals (for now)

- Photos and attachments.
- Server-based sync (Android's own opt-in backup is allowed).
- Tags and streaks.
- Rich text, titles, formatting.
- AI features (therapist, quotes, gratitude prompts).
- A custom PIN pad (the device credential is used instead).
- Multiple journals.

## Anti-goals

- Lock-in: the data must always be exportable to a readable format.
- Paywalling plain function.
- Bugs that block basic flows (the app must not trip the lock on settings; quick
  actions must work).

## Constraints

- Android only.
- Native Kotlin + Jetpack Compose.
- Room for storage; the Realm SDK is used only by the one-shot Writeaday importer.
- No server, no account, no ads, no subscription.
- No custom server syncs or stores entries. Data leaves the device only through the
  user's JSON export, Android's own cloud backup (opt-in, off by default), or
  Android's phone-to-phone transfer.
- Free and open to anyone; optional one-time donations.

## Approaches

### Stack

**Chosen: native Kotlin + Jetpack Compose + Room.** Best integration for the
Android-specific requirements: device-credential lock, notification reminders,
app shortcuts, and the share sheet for export. Flutter was considered and dropped:
it would add a framework layer over biometrics, notifications, and the calendar,
and the app is Android-only today.

### Storage

**Chosen: Room, with the Realm SDK only inside the importer.** Keeping Realm would
make the import a file copy, but it ties the new app to the database being left and
adds weight. Room keeps the app on a supported stack and makes the import explicit.

### Lock

**Chosen: the device credential.** No custom PIN is stored. androidx `BiometricPrompt`
with `DEVICE_CREDENTIAL` reuses the phone's existing lock.

## Data model

- `entries`: `id`, `date` (LocalDate), `time` (LocalTime), `text`, `createdAt`,
  `updatedAt`.
- `mood_checkins`: `id`, `date`, `time`, `level` (1–5), optional `entryId`
  (one-to-one link to an entry).
- `day_moods`: `date`, `level` (nullable; null means "use the latest check-in").
- `settings`: reminder time, lock enabled, theme.

Entry ↔ check-in link is one-to-one: an entry may link to one check-in and a
check-in to one entry. Linking works in both directions: attach an entry to a
check-in, or attach a check-in to an entry.

## Screens

- **Home:** week strip (last 7 days ending today) over today's mood and today's
  entries. Bottom navigation: Today / Calendar / Mood / Settings.
- **Day:** a day-mood card (shows the effective mood, notes whether it is explicit
  or auto, tappable to override or clear), then a chronological timeline of the
  day's check-ins and entries. Linked items show each other's emoji.
- **Editor:** date/time, plain text, and a mood row that links to an existing
  check-in or creates a new check-in linked to the entry.
- **Calendar:** month grid, entry pips and a mood emoji per day, pager, selected
  day's entries below.
- **Mood:** emoji month grid, selected day detail, trend line for the visible
  month, pager.
- **Search:** one box over entry text, results with date, time, and mood.
- **Settings:** daily reminder time, app lock, theme, import, export, version,
  donate.
- **Lock:** a gate that calls the device credential prompt.

## Migration and data portability

- **Writeaday import:** first run and from Settings. The user picks a `.realm`
  file; the app reads it with the Realm SDK, maps entries and moods into Room, and
  shows a count to confirm before writing anything. Writeaday's Realm schema is
  learned from the user's actual file during development. Photos are skipped for
  now.
- **JSON export:** one file containing entries, check-ins, day moods, and a format
  version. Android's share sheet chooses the destination.
- **JSON import:** restores the export file, for a new device or a reinstall.

## Decisions made during brainstorming

- The app replaces Writeaday rather than cloning it: today's feed and the week
  strip are kept; the paywall, dead quick actions, spurious lock, and missing mood
  charts are not.
- Four-tab bottom navigation (Today / Calendar / Mood / Settings). Calendar and
  Mood are both kept even though each shows a month grid: Calendar is for finding
  and backfilling days, Mood is for the emoji grid and the trend.
- The week strip is the last 7 days ending today (not a calendar week), so the
  last week is always reachable.
- Entry counts are shown as pips, not numbers; the strip shows no dates.
- Mood is represented by emoji throughout, including the month grid.
- The trend line spans the visible month; a pager moves between months.
- No search filter row.
- Export is JSON only (Markdown would lose the structure).

## Left to the builder (calls made here)

- Reminder scheduling: WorkManager with an exact daily alarm, re-armed after
  reboot.
- Two independent theme settings: a mode (system, light, dark) and a color theme
  (wallpaper/Material You, or Dayline). Wallpaper is the default on Android 12+;
  older phones use Dayline. Every color theme has light and dark versions, and more
  can be added later.
- Date/time storage uses `LocalDate`/`LocalTime` with an explicit zone for day
  boundaries; imported entries keep their original date.
- Empty states are designed for: no entries, no mood, no search results, no
  imported data.

## Future

- Photos and attachments.
- Cloud backup or sync.
- A year-at-a-glance mood view.
