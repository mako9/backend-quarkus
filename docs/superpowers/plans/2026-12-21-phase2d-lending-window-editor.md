# Lending-Window Editor Implementation Plan (Phase 2d)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let an owner say when their thing can be lent — from the web *and* from a phone — and stop either client from quietly erasing what the other one set.

**Architecture:** One rule set, written twice. A pure module per client (`app/lib/availability.ts`, `lib/model/availability_rules.dart`) holds the draft type, the wire conversions, and a validator that mirrors `TimeIntervalModel`; a form component per client draws editable rows over that module; the existing item forms stop hard-coding `availability: []` and start owning the state. The backend is not touched: it still accepts a bad window set with a 200 and then empties it (runbook "What does not work" 12), so **the clients are the only thing standing between an owner and an item they believe is restricted** — which is why the two rule sets must be one table, reviewed side by side.

**Amended while executing.** "The backend is not touched" held for the plan's own scope and then stopped being
true: the review pass found that `updateItem` never assigned `available_until`, so the end-date control this plan
put in both clients wrote to nothing on save. One assignment plus two tests, in `ItemService` — not a scope
expansion but the smallest change that makes this plan's own feature work. The *invalid-set* defect above is
still untouched and still 2b's, and the argument in the sentence beside it is unchanged: the clients remain the
only thing standing between an owner and an item they believe is restricted.

**Tech Stack:** Next.js pages-router + React 19 + `next-i18next` 16 + jest (`@testing-library/react`); Flutter 3.41.9 / Dart 3.11.5 (`flutter_test`, `mockito`); Quarkus backend as the wire contract only.

**Spec:** `backend-quarkus/docs/superpowers/specs/2026-11-22-pilot-readiness-design.md` — Phase 2's *Next.js* list (availability editor, `availableUntil`) and *Flutter* list (availability editor, the edit-screen data-loss siblings). Plan 2d, the last of Phase 2's four plans (2 auth, 2b backend logic, 2c mobile availability type, 2d this).

---

## Global Constraints

- **Branches.** `feature/availability-editor` in all three repos, each branched from that repo's `feature/mobile-item-availability` (2c's `ItemTimeInterval` and 2c's runbook notes are what this plan builds on). Never commit to a branch under review. PR base is `feature/mobile-item-availability` and **must be retargeted to `feature/complete-booking-logic` once #20 merges** — say so on the PR body.
- **Toolchain: Flutter 3.41.9 / Dart 3.11.5** (`.github/workflows/dart.yml`'s pins). Put `$HOME/development/flutter/bin` first in `PATH`; `/usr/local/bin/dart` on the authoring machine is a standalone Dart 2.17.3 that formats differently.
- `dart format --output=none --set-exit-if-changed .` passes, `flutter analyze` reports **No issues found**, `flutter test` green. No `--no-fatal-infos` anywhere. Web: `npx tsc --noEmit` clean, `npx jest --ci` green. `pnpm test` is `--watch` — use `npx jest --ci <path>`.
- **The wire shape is fixed** by `backend-quarkus/src/main/kotlin/api/dto/ItemDto.kt` (`ItemTimeIntervalDto(startDayOfWeek, endDayOfWeek, startTimeAt: OffsetTime, endTimeAt: OffsetTime)`); the artifact answers `{"startDayOfWeek":1,"endDayOfWeek":3,"startTimeAt":"09:00Z","endTimeAt":"17:00Z"}`. Days are `java.time.DayOfWeek`: **1 = Monday … 7 = Sunday**, never 0-based.
- **Both clients emit times as `HH:mm` + `Z`** — the only form proven accepted (`runbook.md`, "2026-11-25, plan 2d pre-flight"). Bare `HH:mm` was never measured; do not start sending it. Minutes come from the *local* part of whatever text arrives and the offset is discarded, which mirrors the server (`TimeIntervalModel.kt:38-39` keeps `hour * 60 + minute`). Because every write ends in `Z`, `OffsetTime`'s two comparison semantics (`equals()` counts the offset, `compareTo()` does not) cannot disagree for anything this editor wrote, and what the server *answers* is always UTC.
- **`availability: []` means *no restriction*, not *never*.** `ItemService.kt:485` only applies the window check when the list is non-empty, and `PATCH` replaces the column (`ItemController.kt:138`), so every save sends a complete list — never `null`, never an omitted key.
- **`availableUntil` is an `OffsetDateTime`** (`ItemDto.kt:40,76`). Both clients are date-granular and send **the instant that is local midnight at the start of the picked day**: mobile already does this (`JsonUtil.parseDateTime` → `2026-12-31T00:00:00+01:00`), so the web sends `new Date('2026-12-31T00:00:00').toISOString()` → `2026-12-30T23:00:00.000Z`. Same instant, same meaning. Inventing a different convention on the web (end-of-day) would make the two clients mean different things by one day.
- **Refuse an invalid set before sending it.** This is a client-side rule, and it is *not* a claim about the server: the server answers 200 and reads back `[]` for exactly those sets. No new backend code, no backend tests, no error-code plumbing in this plan.
- **No new i18n namespace.** Web: keys go under `item.availability` plus a top-level `weekday` block, in **both** `public/locales/en/common.json` and `public/locales/de/common.json`; a new component in a subpage takes `t` **as a prop** (the global jest mock only covers `next-i18next/pages`). Do not "fix" the existing `electicDevice` key typo. Flutter: keys go in `lib/l10n/app_en.arb` **and** `app_de.arb` (flat `availability_*`), never in `lib/gen_l10n/` (generated, gitignored).
- **No new stylesheet on the web, and never a CSS `@import`** anywhere but line 1 of `globals.css` (that breakage cost three years — `92e1abb`, `cd6f4ee`). Reuse `inputStyles.input`/`input_right`, `keyStyles.key`, `horizontal_container`, `vertical_spacer`, and the one-off `style={{ display: 'flex' }}` precedent.
- **Nothing may bind the developer's postgres on 5432.** `./mvnw test` is its only legitimate user. Any packaged-artifact probe uses `docker/compose.dev.yml` on **5433**, and is torn down (`docker compose -f docker/compose.dev.yml down -v`) with the probe rows verified absent from 5432 afterwards.
- **No money, ever.** No price, deposit, fee, or "cost" string in either client, in either language, in any commit message.
- Never `git add -A`, never `git stash`, no `Co-Authored-By` or AI attribution, never edit `~/.gitconfig`. GitHub SSH is blocked and HTTPS to `github.com` is intermittently captured by a captive portal: push with `git -c credential.helper='!f() { echo "username=x-access-token"; echo "password=$(gh auth token)"; }; f' push -u origin <branch>` and verify with `api.github.com`, not with `git push`'s exit code.

**Not in scope, deliberately:** the backend fix for the silent discard and the lost UTC offset (plan 2b — spec "Backend logic" list, added 2026-11-25); making `Fri → Mon` expressible (a window that wraps the week does not exist in the server's `contains`, so the editor will not offer it); the borrower's view of the windows (`foreignItem.tsx` / `item_detail_screen.dart` — the borrower's need is "is this free next Tuesday", which is a different question and wants its own plan); `custom_paginated_list.dart`'s broken controls; token refresh; `?isOwned=`.

---

## The contract this editor is written against

`backend-quarkus/docs/runbook.md` § "2026-11-25, plan 2d pre-flight" holds the 14-row measurement, taken from the packaged jar with two users. Read it before Task 1. What the validator has to reproduce is `TimeIntervalModel`:

- `contains` (`:82-93`) compares **day-of-week and time-of-day only**, inclusive at both ends, and has **no wrap-around** (`dayOfWeek >= start && <= end`) — which is why `Fri → Mon` is kept by the server and matches nothing.
- `isValid` (`:78-80`) invalidates a window only when `startDayOfWeek == endDayOfWeek && startTime == endTime`.
- `areTimeIntervalModelsValid` (`:55-69`) invalidates a *set* when any window contains another window's start or end — so two windows that merely **touch** (`Mon 09–12` + `Mon 12–17`) are as fatal as an overlap.
- `parseJsonString` (`:43-53`) wraps all of that in `catch (e: Exception) → emptyList()`, which is why a rejected set reads back as "no restriction" instead of failing.

## The one table both rule sets must satisfy

The validator's domain is a **draft** row — the four fields as `number | null` (`null` = this editor could not read it off the wire). Both rule implementations take `List<Draft>` and return the first rejection or `null`. Codes and their check order are fixed:

| # | Case (draft: start–end day, HH:mm–HH:mm) | Verdict | Source |
|---|---|---|---|
| 1 | Mon–Wed 09:00–17:00 | accept | measured (RB 1) |
| 2 | Tue 10:00–12:00 | accept | measured (RB 2) |
| 3 | Tue 10:00–10:00 | reject `emptyWindow` | measured (RB 6: 200, reads back `[]`) |
| 4 | Fri→Mon 09:00–17:00 | reject `invertedWeek` | measured (RB 13: kept, matches nothing) |
| 5 | Mon–Wed 09–17 + Tue–Thu 08–12 | reject `overlaps` (0, other 1) | derived from RB 9 and RB 12 (any window containing another's endpoint invalidates the set); this exact pair was not sent to the artifact |
| 6 | Mon 09–12 + Thu 14–18 | accept | measured (RB 3) |
| 7 | Mon–Sun 00:00–23:59 | accept | measured (RB 4) |
| 8 | Mon 23:59 → Tue 00:01 | accept | measured (RB 5) |
| 9 | Mon 09–12 + Mon 12–17 | reject `overlaps` (0, other 1) | measured (RB 7) |
| 10 | Mon 09–12 + Mon 12:01–17 | accept | measured (RB 11) |
| 11 | the same window twice | reject `overlaps` (0, other 1) | measured (RB 8) |
| 12 | Mon–Wed 09–17 nested in Mon–Thu 08–18 | reject `overlaps` (0, other 1) | measured (RB 9) |
| 13 | Mon–Wed 09–12 + Wed 13–17 | accept | measured (RB 12) |
| 14 | whole week + Tue 10–11 | reject `overlaps` (0, other 1) | measured (RB 10 "whole week + any second") |
| 15 | Tue 12:00–10:00 | reject `endsBeforeStart` | measured (RB 14: kept, matches nothing) |
| 16 | Mon 09–12 + Wed 09–12 + Fri 09–12 | accept | derived from RB 3 and RB 12; not separately measured |
| 17 | Tue 08–09 + Tue 13–14 | accept | derived from RB 3 and RB 11; not separately measured |
| 18 | wire `startTimeAt: "9:00Z"` | reject `timeInvalid` | client guard — `parseWireTime` must answer `null`, the server was not probed with it |
| 19 | wire `endTimeAt: ""` | reject `timeInvalid` | client guard, as above |
| 20 | `startDayOfWeek: 0` | reject `dayInvalid` | client guard — outside `java.time.DayOfWeek` |
| 21 | `endDayOfWeek: 8` | reject `dayInvalid` | client guard, as above |

"RB n" is the *n*th row of the runbook's 14-row table, in its own order. Fourteen of these twenty-one rows — every one but 5, 16 and 17 — were sent to the packaged artifact and read back. The algorithm was prototyped in plain Dart and run over the seventeen measured-and-derived shapes before any of it went into a plan: 17/17 predicted, including the two shapes the server *keeps* with a 200 and then makes impossible to book. The four guard rows are the only ones that prototype did not cover.

**Check order** (identical in both languages): pass 1 over rows in list order — `timeInvalid`, `dayInvalid`, `invertedWeek`, `emptyWindow`, `endsBeforeStart`; pass 2 pairwise `for i, for j (j != i)` — reject `overlaps(index: i, other: j)` when `contains(row j, start of i) || contains(row j, end of i)`. Same order means the same *first* message for the same bad set on both clients. Where a verdict names a code without an index below, the index is that row's own position, and `other` is absent.

**Review Focus** — for whoever reviews the branch:
1. Diff `frontend-nextjs/app/lib/availability.ts` against `frontend_flutter/lib/model/availability_rules.dart` and their two test files side by side. They are the same rules twice; the two 21-row tables must match line for line, and any divergence is a bug in one of them.
2. `containsMinute` must be a faithful mirror of `TimeIntervalModel.contains` — same-day branch, inclusive ends, no wrap-around, day 1-based. Row 8 (23:59→00:01 across days) is the case that catches a naive `startMinutes < endMinutes` shortcut.
3. The three mobile seeding fixes must not undo 2c's carry-across: `test/widget/item_edit_screen_test.dart`'s "saving an edited item keeps the lending windows the server sent" must stay green, and must stay honest (the opened item and the `getItem` answer are *different* objects on purpose).
4. No client may claim the server validates. Error copy says what is wrong with the owner's window, never "the server rejected it".
5. The web and mobile `availableUntil` bodies must be the same instant for the same picked day.
6. A `null` *day* is reachable only from a wire value the client could not read; no control can produce one. A `null` *time* is reachable one way — the owner deletes the text in a time field — and the answer to that is to store no-time, name the broken window and disable Save, never to revert the field behind their back. If a reviewer finds any other control that can produce a null, that is a bug.

---

## Before Task 1: the three branches

Every task commits somewhere, so the branches exist first — in **all three** repos, from that repo's `feature/mobile-item-availability` (verify it is the current branch and clean before branching; `frontend_flutter` and `backend-quarkus` are on it, and `frontend-nextjs` was put on it in 2c):

```bash
for r in backend-quarkus frontend-nextjs frontend_flutter; do
  cd /Users/mario/Projekte/Private/$r
  git switch feature/mobile-item-availability
  git status --porcelain                                   # must print nothing
  git switch -c feature/availability-editor
done
```

No `git add -A` at any point, and nothing from `.superpowers/` is ever staged (the ledger lives there; it is gitignored — check `git ls-files | grep -c superpowers` is `0` before the first commit in each repo).

---

### Task 1: The web rule set — `app/lib/availability.ts`

**Files:**
- Create: `frontend-nextjs/app/lib/availability.ts`
- Test: `frontend-nextjs/app/lib/availability.test.ts`

**Interfaces:**
- Consumes: `ItemTimeInterval` from `../models/item` (already exists; four fields, times as strings).
- Produces (Tasks 2, 3, 4 build against exactly these names):
  ```ts
  export type DraftWindow = {
      startDayOfWeek: number | null
      endDayOfWeek: number | null
      startMinutes: number | null
      endMinutes: number | null
  }
  export type AvailabilityRejection =
      | { code: 'timeInvalid'; index: number }
      | { code: 'dayInvalid'; index: number }
      | { code: 'invertedWeek'; index: number }
      | { code: 'emptyWindow'; index: number }
      | { code: 'endsBeforeStart'; index: number }
      | { code: 'overlaps'; index: number; other: number }
  export function parseWireTime(text: string): number | null
  export function toWireTime(minutes: number): string
  export function windowsToDraft(windows: ItemTimeInterval[]): DraftWindow[]
  export function draftToWindows(drafts: DraftWindow[]): ItemTimeInterval[]
  export function emptyDraft(): DraftWindow
  export function containsMinute(row: DraftWindow, dayOfWeek: number, minuteOfDay: number): boolean
  export function validateWindows(drafts: DraftWindow[]): AvailabilityRejection | null
  export function dayInputValue(iso: string | null): string
  export function dayInputToInstant(value: string): string
  ```
- `parseWireTime('09:00Z')` → `540`; `parseWireTime('08:30+01:00')` → `510` (local part, offset discarded, as the server does at `TimeIntervalModel.kt:38`); `parseWireTime('9:00Z')` / `''` / `'25:00Z'` → `null`. Accepts `HH:mm` with optional `:ss` and optional `Z` / `±HH:mm`.
- `toWireTime(540)` → `'09:00Z'`. The only form this plan ever writes.
- `emptyDraft()` → `{ startDayOfWeek: 1, endDayOfWeek: 1, startMinutes: 540, endMinutes: 1020 }` — a *complete, valid* row (Mon 09:00–17:00), so "Add window" can never create a state that blocks the save button.
- `dayInputValue('2026-12-30T23:00:00.000Z')` → the **local** `YYYY-MM-DD` for that instant (the `<input type="date">` value), `''` for `null`/unparseable. `dayInputToInstant('2026-12-31')` → `new Date('2026-12-31T00:00:00').toISOString()` — the Global Constraint's instant.
- `containsMinute` returns `false` for any row with a `null` field: an unreadable row contains nothing.
- Task 2 renders rows; Tasks 3 and 4 call `validateWindows` on every render and `draftToWindows` only when a save is allowed.

- [ ] **Step 1: Write the failing test file, table first**

Create `frontend-nextjs/app/lib/availability.test.ts`. The table header comment cites the measurement, so a reader can check the rows instead of trusting them:

```ts
// The 21 rows below are the contract the lending-window editor enforces. Fourteen of them were sent to the
// packaged artifact on 2026-11-25 and read back - see backend-quarkus/docs/runbook.md,
// "2026-11-25, plan 2d pre-flight", cited below as RB 1..14 in that table's own order. Three rows are
// labelled derived: they follow from the measured ones and were not themselves sent. Four are client-side
// guards for shapes the server was never probed with. The Flutter rule set
// (frontend_flutter/lib/model/availability_rules.dart) and its test carry the same table on purpose;
// if you change one, change the other in the same commit.
import {
    containsMinute, dayInputToInstant, dayInputValue, emptyDraft, parseWireTime,
    toWireTime, validateWindows, draftToWindows, windowsToDraft, DraftWindow,
} from './availability'
import { ItemTimeInterval } from '../models/item'

const row = (sd: number | null, ed: number | null, st: string | null, et: string | null): DraftWindow => ({
    startDayOfWeek: sd,
    endDayOfWeek: ed,
    startMinutes: st === null ? null : parseWireTime(st),
    endMinutes: et === null ? null : parseWireTime(et),
})
```

Then the table as data, one row per line. The verdict is the **whole** rejection, so the two clients' tables are literally comparable rather than merely agreeing: where the plan's table shows only a code, the index is that row's own position (so `0`), and `where` the plan's table writes `(0, other 1)` that is the literal `{ code: 'overlaps', index: 0, other: 1 }`.

```ts
type Row = { label: string; drafts: DraftWindow[]; verdict: AvailabilityRejection | null; source: string }
const table: Row[] = [
    { label: 'Mon-Wed 09:00-17:00', drafts: [row(1, 3, '09:00Z', '17:00Z')], verdict: null, source: 'measured' },
    // … rows 2-21, exactly as in the plan's table …
]
it.each(table)('$label ($source)', ({ drafts, verdict }) => {
    expect(validateWindows(drafts)).toEqual(verdict)
})
```

`toEqual` is strict about extra properties, which is the point: a validator that starts reporting the wrong row number fails this, and the same is true of the Dart table's `expect(validateAvailability(…), caseRow.rejection)`.

Keep every one of the 21 rows; `source` is what tells a future reader whether a rule is a measurement or a guess. Write the labels, drafts and verdicts by transcribing the plan's table — do not re-derive them.

- [ ] **Step 2: Run it and watch it fail**

Run: `cd frontend-nextjs && npx jest --ci app/lib/availability.test.ts`
Expected: FAIL — `Cannot find module './availability'`. If it fails any other way, stop and find out why before writing code.

- [ ] **Step 3: Write the module**

Create `frontend-nextjs/app/lib/availability.ts`. The header comment carries the four facts a reader needs and nothing else:

```ts
/**
 * The rules for a set of weekly lending windows, and the only place the web app reads or writes their
 * `HH:mm` times.
 *
 * They mirror `TimeIntervalModel` in the backend (`TimeIntervalModel.kt`) rather than inventing anything:
 * `contains` there compares day-of-week and time-of-day only, inclusive at both ends, with no wrap-around
 * across the week (:82-93), and a *set* is valid only when no other window contains one window's start or
 * end (:55-69) - which is why two windows that merely touch are as invalid as two that overlap.
 *
 * The client enforces these because the server does not. A set the server dislikes is answered with HTTP
 * 200 and then reads back as `availability: []` - `parseJsonString` catches its own validation failure and
 * returns `emptyList` (:43-53) - and an empty list means *bookable on any date* (`ItemService.kt:485`). An
 * owner who composes one of those sets on the phone or here has just restricted their item into being
 * bookable at any time, with nothing in the response to say so. Rejecting the set on write is the
 * backend's job and is plan 2b's; refusing to send it is ours, and is the only thing that works today.
 *
 * Times always go out as `HH:mmZ`, the form measured to be accepted, and come in as the local part of
 * whatever `HH:mm` arrives with the offset discarded, which is what the server does too
 * (`TimeIntervalModel.kt:38`). Every stored value it answers is UTC, so no non-`Z` value can be read here
 * except one a person typed at the API.
 */
```

Body — the algorithm in full, because a paraphrase of the check order invites a rewrite that breaks it:

```ts
const WIRE_TIME = /^(\d{2}):(\d{2})(?::\d{2})?(?:Z|[+-]\d{2}:\d{2})?$/

export function parseWireTime(text: string): number | null {
    const parts = WIRE_TIME.exec(text)
    if (!parts) return null
    const hours = Number(parts[1])
    const minutes = Number(parts[2])
    if (hours > 23 || minutes > 59) return null
    return hours * 60 + minutes
}

export function toWireTime(minutes: number): string {
    const hours = Math.floor(minutes / 60)
    const rest = minutes % 60
    return `${String(hours).padStart(2, '0')}:${String(rest).padStart(2, '0')}Z`
}

export function windowsToDraft(windows: ItemTimeInterval[]): DraftWindow[] {
    return windows.map((window) => ({
        startDayOfWeek: window.startDayOfWeek,
        endDayOfWeek: window.endDayOfWeek,
        startMinutes: parseWireTime(window.startTimeAt),
        endMinutes: parseWireTime(window.endTimeAt),
    }))
}

export function draftToWindows(drafts: DraftWindow[]): ItemTimeInterval[] {
    return drafts.map((draft) => ({
        startDayOfWeek: draft.startDayOfWeek as number,
        endDayOfWeek: draft.endDayOfWeek as number,
        startTimeAt: toWireTime(draft.startMinutes as number),
        endTimeAt: toWireTime(draft.endMinutes as number),
    }))
}

export function containsMinute(row: DraftWindow, dayOfWeek: number, minuteOfDay: number): boolean {
    const { startDayOfWeek: startDay, endDayOfWeek: endDay, startMinutes: start, endMinutes: end } = row
    if (startDay === null || endDay === null || start === null || end === null) return false
    if (startDay === endDay) {
        return dayOfWeek === startDay && minuteOfDay >= start && minuteOfDay <= end
    }
    if (dayOfWeek === startDay && minuteOfDay < start) return false
    if (dayOfWeek === endDay && minuteOfDay > end) return false
    return dayOfWeek >= startDay && dayOfWeek <= endDay
}

export function validateWindows(drafts: DraftWindow[]): AvailabilityRejection | null {
    for (let index = 0; index < drafts.length; index++) {
        const row = drafts[index]
        if (row.startMinutes === null || row.endMinutes === null) return { code: 'timeInvalid', index }
        if (
            row.startDayOfWeek === null ||
            row.endDayOfWeek === null ||
            row.startDayOfWeek < 1 ||
            row.startDayOfWeek > 7 ||
            row.endDayOfWeek < 1 ||
            row.endDayOfWeek > 7
        ) {
            return { code: 'dayInvalid', index }
        }
        if (row.startDayOfWeek > row.endDayOfWeek) return { code: 'invertedWeek', index }
        if (row.startDayOfWeek === row.endDayOfWeek) {
            if (row.startMinutes === row.endMinutes) return { code: 'emptyWindow', index }
            if (row.endMinutes < row.startMinutes) return { code: 'endsBeforeStart', index }
        }
    }
    for (let index = 0; index < drafts.length; index++) {
        for (let other = 0; other < drafts.length; other++) {
            if (index === other) continue
            const candidate = drafts[index]
            if (
                containsMinute(drafts[other], candidate.startDayOfWeek as number, candidate.startMinutes as number) ||
                containsMinute(drafts[other], candidate.endDayOfWeek as number, candidate.endMinutes as number)
            ) {
                return { code: 'overlaps', index, other }
            }
        }
    }
    return null
}
```

`emptyDraft`, `dayInputValue` and `dayInputToInstant` per the Interfaces block. `dayInputValue` builds the `YYYY-MM-DD` from `getFullYear/getMonth/getDate` of `new Date(iso)` — **not** `toISOString().slice(0, 10)`, which is the UTC day and would show the previous day to every owner west of Greenwich. `emptyDraft` and `dayInput*` belong here rather than in a component so the instant rule has exactly one implementation and one test.

- [ ] **Step 4: Run the whole file, then the conversions**

Add to the test file (these are the module's own contract, separate from the table):

```ts
it('discards the offset the way the server does', () => {
    expect(parseWireTime('08:30+01:00')).toBe(510)
    expect(parseWireTime('08:30Z')).toBe(510)
})

it('writes the one time form measured to be accepted', () => {
    expect(toWireTime(540)).toBe('09:00Z')
    expect(toWireTime(0)).toBe('00:00Z')
    expect(parseWireTime(toWireTime(1439))).toBe(1439)
})

it('round-trips the artifact answer unchanged', () => {
    const wire: ItemTimeInterval[] = [
        { startDayOfWeek: 1, endDayOfWeek: 3, startTimeAt: '09:00Z', endTimeAt: '17:00Z' },
        { startDayOfWeek: 5, endDayOfWeek: 5, startTimeAt: '23:59Z', endTimeAt: '23:59Z' },
    ]
    expect(draftToWindows(windowsToDraft(wire))).toEqual(wire)
})

it('an unreadable wire time becomes a null field, not a zero', () => {
    const [draft] = windowsToDraft([
        { startDayOfWeek: 1, endDayOfWeek: 2, startTimeAt: '9:00Z', endTimeAt: '17:00Z' },
    ])
    expect(draft.startMinutes).toBeNull()
    expect(validateWindows([draft])).toEqual({ code: 'timeInvalid', index: 0 })
})

it('shows a stored instant as the local day, and sends back the start of that day', () => {
    expect(dayInputValue(null)).toBe('')
    // Built as local midnight so the expectation holds in UTC (where CI runs) and in CET (where the author
    // does): the whole point of the helper is that the day the owner sees is their own, not UTC's.
    expect(dayInputValue(new Date(2026, 11, 31).toISOString())).toBe('2026-12-31')
    expect(dayInputToInstant('2026-12-31')).toBe(new Date('2026-12-31T00:00:00').toISOString())
    expect(dayInputToInstant(dayInputValue(new Date(2026, 11, 31).toISOString()))).toBe(
        new Date(2026, 11, 31).toISOString()
    )
})
```

Run: `npx jest --ci app/lib/availability.test.ts` → PASS. The `2026-12-31` assertion deliberately compares against the same expression rather than a hard-coded `...T23:00:00.000Z`, so it stays true in any timezone CI runs in.

- [ ] **Step 5: Commit**

```bash
cd frontend-nextjs
git add app/lib/availability.ts app/lib/availability.test.ts
git commit -m "feat: the lending-window rules, as one table the backend's own model defines" \
  -m "A set the backend dislikes comes back as 200 and then reads back as availability: [] - which the booking
rules read as 'no restriction' - so a client that lets an owner compose windows has to check them itself. The
checks are TimeIntervalModel's: contains() compares day-of-week and time-of-day, inclusive, with no wrap
around the week, and a set is bad when another window contains one window's start or end, which is why two
windows that merely touch are as bad as two that overlap." \
  -m "21 cases, transcribed from the artifact measurement in docs/runbook.md, with each row labelled measured,
derived or guard. The Flutter rule set carries the same table; both clients have to refuse the same sets or
a window composed on one becomes an unrestricted item on the other."
```

---

### Task 2: The web editor component

**Files:**
- Create: `frontend-nextjs/app/components/availabilityEditor.tsx`
- Modify: `frontend-nextjs/app/models/item.ts` (add `weekDays(t)` beside the existing `itemCategories(t)`)
- Modify: `frontend-nextjs/public/locales/en/common.json`, `frontend-nextjs/public/locales/de/common.json`
- Test: `frontend-nextjs/app/components/availabilityEditor.test.tsx`

**Interfaces:**
- Consumes: everything Task 1 exported.
- Produces:
  ```tsx
  export default function AvailabilityEditor({
      drafts,
      onChange,
      rejection,
      t,
  }: {
      drafts: DraftWindow[]
      onChange: (drafts: DraftWindow[]) => void
      rejection: AvailabilityRejection | null
      t: (key: string, options?: Record<string, unknown>) => string
  })
  ```
  Plus `export function weekDays(t)` in `app/models/item.ts` — returning `[{ id: 1, label: t('weekday.monday') } … { id: 7, label: t('weekday.sunday') }]`, the same `{ id, label }[]` shape the neighbouring `itemCategories(t)` returns. Do not import `DropdownOption` into `app/models/`: `models` is below `components`, and `itemCategories` already gets by without it.
- `t` is a **prop**, not `useTranslation`: this component is used from `ownedItem`, a called function whose `t` arrives from its page, and the global jest mock only stubs `next-i18next/pages`.
- Accessible names are part of the contract the tests use: `` `${t('item.availability.fromDay')} ${i + 1}` ``, `…toDay`, `…fromTime`, `…toTime` (1-based row numbers, matching the message copy).
- The component owns no state. It is a pure function of `drafts`, which is what makes add/remove cheap to test and keeps `Dropdown`'s never-re-syncing `initialOption` (`dropdown.tsx:37-38`) out of the picture entirely — day pickers are native `<select>`s.

- [ ] **Step 1: Add the locale keys, both languages**

In `public/locales/en/common.json`, inside the existing `item` object (leave `electicDevice` alone), and in `de` with the German text; then a top-level `weekday` block in both:

```json
"availability": {
    "title": "Lending windows",
    "hint": "Leave this empty to allow bookings on any day. A booking has to fit inside one window, and a window cannot wrap from the end of the week to the start.",
    "fromDay": "From day",
    "toDay": "To day",
    "fromTime": "From",
    "toTime": "Until",
    "addWindow": "Add window",
    "removeWindow": "Remove",
    "timeInvalid": "Window {{row}} has no valid time.",
    "dayInvalid": "Window {{row}} has no valid day.",
    "invertedWeek": "Window {{row}} ends earlier in the week than it starts. A window cannot wrap from Friday to Monday.",
    "emptyWindow": "Window {{row}} starts and ends at the same moment, so nothing can be booked in it.",
    "endsBeforeStart": "Window {{row}} ends before it starts on that day.",
    "overlaps": "Window {{a}} and window {{b}} touch or overlap. Leave a gap between them.",
    "availableUntil": "Available until",
    "noUntil": "No end date"
},
"weekday": {
    "monday": "Monday", "tuesday": "Tuesday", "wednesday": "Wednesday",
    "thursday": "Thursday", "friday": "Friday", "saturday": "Saturday", "sunday": "Sunday"
}
```

German: `title` "Ausleihzeiten", `hint` "Leer lassen, um Buchungen an jedem Tag zu erlauben. Eine Buchung muss komplett in ein Zeitfenster passen, und ein Fenster kann nicht von Freitag auf Montag übergreifen.", `fromDay` "Ab Tag", `toDay` "Bis Tag", `fromTime` "Von", `toTime` "Bis", `addWindow` "Fenster hinzufügen", `removeWindow` "Entfernen", `invertedWeek` "Fenster {{row}} endet in der Woche vor seinem Start. Ein Fenster kann nicht von Freitag auf Montag übergreifen.", `emptyWindow` "Fenster {{row}} startet und endet im selben Moment, gebucht werden kann darin nichts.", `endsBeforeStart` "Fenster {{row}} endet an diesem Tag vor seinem Start.", `overlaps` "Fenster {{a}} und Fenster {{b}} berühren oder überlappen sich. Lass eine Lücke dazwischen.", `availableUntil` "Verfügbar bis", `noUntil` "Kein Enddatum", `timeInvalid` "Fenster {{row}} hat keine gültige Uhrzeit.", `dayInvalid` "Fenster {{row}} hat keinen gültigen Wochentag."

- [ ] **Step 2: Write the failing component test**

Create `frontend-nextjs/app/components/availabilityEditor.test.tsx`. `t` is the identity function (as in `ownedItem.test.tsx:24`), so accessible names and rendered text are the raw keys — assert against the keys.

```tsx
import React, { useState } from 'react'
import { render, screen, fireEvent } from '@testing-library/react'
import AvailabilityEditor from './availabilityEditor'
import { emptyDraft, validateWindows, DraftWindow } from '../lib/availability'

const t = (key: string) => key

const Harness = ({
    initial = [],
    onEmit,
}: {
    initial?: DraftWindow[]
    onEmit: (drafts: DraftWindow[]) => void
}) => {
    const [drafts, setDrafts] = useState<DraftWindow[]>(initial)
    return (
        <AvailabilityEditor
            drafts={drafts}
            rejection={validateWindows(drafts)}
            t={t}
            onChange={(next) => {
                onEmit(next)
                setDrafts(next)
            }}
        />
    )
}
```

Four tests, each with a `jest.fn()` collector:

```tsx
it('says what an empty list means, and offers no rows', () => { /* render, expect screen.getByText('item.availability.hint') */ })

it('adds a complete, valid row that round-trips to one window', () => {
    const emit = jest.fn()
    render(<Harness onEmit={emit} />)
    fireEvent.click(screen.getByRole('button', { name: 'item.availability.addWindow' }))
    expect(emit).toHaveBeenLastCalledWith([emptyDraft()])
    expect(screen.getByLabelText('item.availability.fromDay 1')).toHaveValue('1')
    expect(screen.getByLabelText('item.availability.fromTime 1')).toHaveValue('09:00')
})

it('removes the row it is told to remove', () => {
    const emit = jest.fn()
    render(<Harness initial={[emptyDraft(), { ...emptyDraft(), startDayOfWeek: 5 }]} onEmit={emit} />)
    fireEvent.click(screen.getAllByRole('button', { name: 'item.availability.removeWindow' })[0])
    expect(emit).toHaveBeenLastCalledWith([{ ...emptyDraft(), startDayOfWeek: 5 }])
})

it('edits a day and a time in place', () => {
    const emit = jest.fn()
    render(<Harness initial={[emptyDraft()]} onEmit={emit} />)
    fireEvent.change(screen.getByLabelText('item.availability.toDay 1'), { target: { value: '4' } })
    fireEvent.change(screen.getByLabelText('item.availability.fromTime 1'), { target: { value: '07:30' } })
    expect(emit).toHaveBeenLastCalledWith([
        { startDayOfWeek: 1, endDayOfWeek: 4, startMinutes: 450, endMinutes: 1020 },
    ])
})
```

Run: `npx jest --ci app/components/availabilityEditor.test.tsx` → FAIL (module missing).

- [ ] **Step 3: Write the component**

Create `frontend-nextjs/app/components/availabilityEditor.tsx`. Header comment states the two decisions a reader would otherwise undo:

```tsx
/**
 * The owner's weekly lending windows, as a list of editable rows.
 *
 * Deliberately built from native `select` and `input[type=time]` rather than the shared `Dropdown`: that
 * component keeps `initialOption` in its own `useState` and never re-syncs it (dropdown.tsx:37-38) and
 * registers a window listener with no dependency array, so N of them inside a list that changes on every
 * keystroke is exactly the case it gets wrong. All the state lives in the parent instead, which makes the
 * row list a pure function of `drafts`.
 *
 * Two things are on purpose. A new row starts complete and valid (Mon 09:00-17:00), so pressing "Add
 * window" can never leave the owner holding a set that blocks their own save button. And a cleared time
 * field is stored as no-time (null) and reported by `validateWindows` - not silently reverted to what was
 * there before, which would put back a value the owner just deleted.
 *
 * The rules themselves are not here - they are in app/lib/availability.ts, because the Flutter app has to
 * enforce the identical set.
 */
```

Layout per row: `<div className="horizontal_container">` with the two day `<select>`s (className `inputStyles.input`, each option `t('weekday.…')`, `value={draft.startDayOfWeek ?? ''}`), a vertical `<span>` separator, the two `<input type="time">`s, and the `Remove` `Button`. Above the rows: the title/hint. Below them: the `Add window` `Button`, then, when `rejection` is non-null, one message (one at a time, because that is what the owner can act on, and it is what the server would do with the set):

```tsx
{rejection ? (
    <p style={{ color: 'orange' }}>
        {rejection.code === 'overlaps'
            ? t('item.availability.overlaps', { a: rejection.index + 1, b: rejection.other + 1 })
            : t(`item.availability.${rejection.code}`, { row: rejection.index + 1 })}
    </p>
) : null}
```

`orange` is the existing warning colour (`foreignItem.tsx:95`). Narrowing on `rejection.code` is what makes `rejection.other` available without a cast, and the identity `t` the tests use means the rendered text is the key itself — which is what the page tests in Tasks 3 and 4 match on. The select options carry the wire's own numbering (`value={1}` is Monday), so a row's `<select>` state *is* its wire state. A time change handler ignores `''`:

```tsx
onChange={(event) => setMinutes(index, 'startMinutes', event.target.value)}   // '' stores null
```

with file-local `parseTimeInput('07:30')` → `450` (`null` for a browser's half-typed `07:`, which is ignored rather than stored as a wrong time) and `minutesToInput(450)` → `'07:30'`, `minutesToInput(null)` → `''`. Do not reuse `toWireTime` for `value=`: a `time` input shows nothing for `'09:00Z'`.

One test beyond the four above belongs here, because it is the case the design decision is about: clearing a time field emits `{ ...emptyDraft(), startMinutes: null }` and renders `item.availability.timeInvalid` — the table's own guard code, reached from the UI rather than from the wire.

Run: `npx jest --ci app/components/availabilityEditor.test.tsx` → PASS.

- [ ] **Step 4: Gates**

`npx tsc --noEmit` clean; `npx jest --ci` green (baseline 209 tests / 44 suites, all ≥ that). Commit:

```bash
git add app/components/availabilityEditor.tsx app/components/availabilityEditor.test.tsx app/models/item.ts public/locales/en/common.json public/locales/de/common.json
git commit -m "feat: the owner can compose lending windows on the web" \
  -m "Native selects and time inputs, all state in the parent: the shared Dropdown never re-syncs its
initialOption and would be the worst possible component for a list that changes on every keystroke. A new row
is complete and valid, and clearing a time is ignored, so the editor cannot produce a half-entered window." \
  -m "Weekday labels are wire values, 1 = Monday, from a weekDays(t) helper beside itemCategories(t)."
```

---

### Task 3: Wire the web create form

**Files:**
- Modify: `frontend-nextjs/pages/items/create.tsx` (`:107-108` hard-coded fields, `:249-251` save button, new block after the approval checkbox at `:194`)
- Test: `frontend-nextjs/__tests__/pages/items/create.test.tsx` (extend; mock already stubs `app/lib/items`)

**Interfaces:**
- Consumes: `AvailabilityEditor` (Task 2), `validateWindows` / `draftToWindows` / `windowsToDraft` / `emptyDraft` / `dayInputToInstant` (Task 1).
- Produces: nothing for later tasks. The outgoing body's `availability` becomes `draftToWindows(drafts)` and its `availableUntil` becomes `dayInputToInstant(day) ?? null`.

- [ ] **Step 1: Write the four failing page tests**

Append to the `describe` in `__tests__/pages/items/create.test.tsx`. Its react import is `import { render, screen } from '@testing-library/react'` — extend it to include `fireEvent, waitFor`. Note this file mocks the lib by root-relative id (`jest.mock('app/lib/items', …)`) — keep that id, or the mock silently stops applying.

```tsx
// An owner who takes the time to say "weekdays 9 to 5" must not have that thrown away by the form. Before
// this existed the create body hard-coded availability: [] (create.tsx:107), so a web-created item was
// bookable on any day, and runbook.md's window table had to be measured by PUTting JSON at the API.
test('adds a lending window to the created item', async () => {
    const { createItem } = require('app/lib/items')
    createItem.mockResolvedValue({ uuid: 'new-item' })
    render(
        <StateProvider>
            <Page myCommunities={mockCommunitiesPage} />
        </StateProvider>
    )
    fireEvent.click(screen.getByRole('button', { name: 'item.availability.addWindow' }))
    fireEvent.click(screen.getByRole('button', { name: 'save' }))
    await waitFor(() => expect(createItem).toHaveBeenCalled())
    const body = createItem.mock.calls[0][0]
    expect(body.availability).toEqual([
        { startDayOfWeek: 1, endDayOfWeek: 1, startTimeAt: '09:00Z', endTimeAt: '17:00Z' },
    ])
})

// The field says "available until", and the phone already sends the start of the day it picked. The web
// must mean the same instant, or the same two taps mean different things depending on the device.
test('sends the start of the picked day as the end date', async () => {
    const { createItem } = require('app/lib/items')
    createItem.mockResolvedValue({ uuid: 'new-item' })
    render(
        <StateProvider>
            <Page myCommunities={mockCommunitiesPage} />
        </StateProvider>
    )
    fireEvent.change(screen.getByLabelText('item.availability.availableUntil'), {
        target: { value: '2027-03-05' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'save' }))
    await waitFor(() => expect(createItem).toHaveBeenCalled())
    expect(createItem.mock.calls[0][0].availableUntil).toBe(
        new Date('2027-03-05T00:00:00').toISOString()
    )
})

test('no end date is sent as null, and the clear button gets back to it', async () => {
    const { createItem } = require('app/lib/items')
    createItem.mockResolvedValue({ uuid: 'new-item' })
    render(
        <StateProvider>
            <Page myCommunities={mockCommunitiesPage} />
        </StateProvider>
    )
    fireEvent.change(screen.getByLabelText('item.availability.availableUntil'), {
        target: { value: '2027-03-05' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'item.availability.noUntil' }))
    fireEvent.click(screen.getByRole('button', { name: 'save' }))
    await waitFor(() => expect(createItem).toHaveBeenCalled())
    expect(createItem.mock.calls[0][0].availableUntil).toBeNull()
})

// create.tsx:115 dereferences createdItem.uuid, so a save that must not happen must not reach the call.
test('the save button refuses to send a set the rules reject', async () => {
    const { createItem } = require('app/lib/items')
    createItem.mockClear()
    render(
        <StateProvider>
            <Page myCommunities={mockCommunitiesPage} />
        </StateProvider>
    )
    fireEvent.click(screen.getByRole('button', { name: 'item.availability.addWindow' }))
    fireEvent.click(screen.getByRole('button', { name: 'item.availability.addWindow' }))
    // two identical rows: the second touches the first, which reads back as "no restriction" server-side
    expect(screen.getByRole('button', { name: 'save' })).toBeDisabled()
    expect(screen.getByText('item.availability.overlaps')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'save' }))
    expect(createItem).not.toHaveBeenCalled()
})
```

`getByText('item.availability.overlaps')` works because the test `t` is the identity function and the interpolation values (`a`, `b`) are ignored by it — assert the key, not the sentence.

- [ ] **Step 2: Run them and watch them fail**

Run: `npx jest --ci __tests__/pages/items/create.test.tsx` → the first three fail for want of the new controls (`getByRole` / `getByLabelText` find nothing), the fourth on the save button not being disabled. If they fail any other way, stop and work out why.

- [ ] **Step 3: Wire the page**

In `pages/items/create.tsx`: import `AvailabilityEditor` from `../../app/components/availabilityEditor`, and `{ dayInputToInstant, draftToWindows, validateWindows }` plus `type DraftWindow` from `../../app/lib/availability`. `CustomDatePicker` is *not* needed — the field is date-granular (see the Global Constraint), and `Input` cannot do it either (`input.tsx:11` hard-codes `type="text"`), so the control is a raw `<input type="date">`, which has precedent in this file's raw checkboxes (`:174-180`).

State, after `requiresApproval` (`:57`):

```tsx
const [availability, setAvailability] = useState<DraftWindow[]>([])
// The <input type="date"> value, YYYY-MM-DD, or '' for "no end date". Kept as the owner wrote it, and
// turned into an instant only at save: the field means "any day up to and including the one I picked",
// and re-formatting it through Date on every keystroke is how a timezone ends up shifting a date by one.
const [availableUntilDay, setAvailableUntilDay] = useState('')
const windowRejection = validateWindows(availability)
```

Both fields of the save body become real (`:107-108`):

```tsx
availability: draftToWindows(availability),
availableUntil: availableUntilDay === '' ? null : dayInputToInstant(availableUntilDay),
```

Guard the handler's first line with `if (windowRejection) return` as well as disabling the button — the disabled button is what a person sees, the early return is what makes the rule unbreakable by a stray Enter. New block between the approval checkbox and "related community":

```tsx
<br />
<h3>{t('item.availability.title')}</h3>
<AvailabilityEditor
    drafts={availability}
    onChange={setAvailability}
    rejection={windowRejection}
    t={t}
/>
<br />
<h3 className={keyStyles.key}>{t('item.availability.availableUntil')}</h3>
<input
    aria-label={t('item.availability.availableUntil')}
    className={inputStyles.input_left}
    type="date"
    value={availableUntilDay}
    onChange={(event) => setAvailableUntilDay(event.target.value)}
/>
{availableUntilDay !== '' ? (
    <>
        {' '}
        <Button title={t('item.availability.noUntil')} onClick={() => setAvailableUntilDay('')} />
    </>
) : null}
```

and the save button (`:250`) gains `isDisabled={windowRejection !== null}`.

- [ ] **Step 4: Gates**

`npx jest --ci __tests__/pages/items/create.test.tsx` → PASS, including the five pre-existing tests. `npx tsc --noEmit` clean. `npx jest --ci` whole suite green. Commit:

```bash
git add pages/items/create.tsx __tests__/pages/items/create.test.tsx
git commit -m "feat: an item created on the web can carry lending windows and an end date" \
  -m "The body used to hard-code availability: [] and availableUntil: null, which is why the runbook's window
contract had to be measured by posting JSON at the API rather than through the app. The save button is
disabled for a set the rules reject, and the handler returns early too: createItem returns null on failure
and the next line reads createdItem.uuid, so a save that should not happen must not reach the call."
```

---

### Task 4: Wire the web edit form — and stop erasing the windows

**Files:**
- Modify: `frontend-nextjs/app/components/subpages/ownedItem.tsx` (`:33-53` state block, new block before the save `div` at `:230`, `:249-250` save body)
- Test: `frontend-nextjs/app/components/subpages/ownedItem.test.tsx` (extend; `mockItemData.availability` is currently `[]`)

**Interfaces:**
- Consumes: Task 1 and Task 2's exports.
- Produces: nothing. The save body's `availability`/`availableUntil` come from local state seeded from `itemData` instead of `itemData` itself.
- **Hook order is load-bearing.** `ownedItem` is a plain function *called* by `pages/items/[id].tsx:53` inside a branch between `ownedItem` and `foreignItem`, so its `useState` calls join the page's hook list. New hooks go at the top level of the function, unconditionally, before the existing `useEffect` at `:55`; an early return or a hook inside a condition would produce "Rendered fewer hooks than expected" at runtime with no lint to catch it (there is no ESLint in this repo).

- [ ] **Step 1: Write the failing tests**

`editItem` is a `jest.fn()` in this file, so assert the outgoing body. Give `mockItemData` real values first — at module level, above `mockItemData`:

```tsx
const windows = [{ startDayOfWeek: 1, endDayOfWeek: 3, startTimeAt: '09:00Z', endTimeAt: '17:00Z' }]
// Local midnight, on purpose. A hard-coded UTC instant would be a different *day* under CI's UTC than
// under the author's CET, and "which day did the owner pick?" is exactly what this field is.
const availableUntil = new Date(2026, 11, 31).toISOString()
```

and reference them as `availability: windows, availableUntil: availableUntil` in the existing `mockItemData` (replacing `availability: []` and `availableUntil: null`). Keep the four existing tests green, and add:

```tsx
// PATCH replaces the availability column from the body, so what the edit form sends is what the item now is.
// Before this the form echoed itemData back (ownedItem.tsx:249), which round-tripped a value it never showed
// the owner and made the windows uneditable rather than lost.
test('an untouched save keeps the item windows and end date', async () => {
    render(
        <StateProvider>
            <Wrapper />
        </StateProvider>
    )
    fireEvent.click(screen.getByRole('button', { name: 'save' }))
    await waitFor(() => expect(editItem).toHaveBeenCalled())
    const body = editItem.mock.calls[0][0]
    expect(body.availability).toEqual(windows)
    expect(body.availableUntil).toBe(availableUntil)
})

test('a window added here reaches the saved item', async () => {
    render(
        <StateProvider>
            <Wrapper />
        </StateProvider>
    )
    fireEvent.click(screen.getByRole('button', { name: 'item.availability.addWindow' }))
    // The new row is Mon 09:00-17:00, which the item's own Mon-Wed window already covers, so move it to
    // Friday first - the same trap a real owner hits, and the reason "Add window" cannot just append.
    fireEvent.change(screen.getByLabelText('item.availability.fromDay 2'), { target: { value: '5' } })
    fireEvent.change(screen.getByLabelText('item.availability.toDay 2'), { target: { value: '5' } })
    fireEvent.click(screen.getByRole('button', { name: 'save' }))
    await waitFor(() => expect(editItem).toHaveBeenCalled())
    expect(editItem.mock.calls[0][0].availability).toEqual([
        ...windows,
        { startDayOfWeek: 5, endDayOfWeek: 5, startTimeAt: '09:00Z', endTimeAt: '17:00Z' },
    ])
})

test('a set the rules reject is not saved, and says which window is wrong', () => {
    render(
        <StateProvider>
            <Wrapper />
        </StateProvider>
    )
    fireEvent.click(screen.getByRole('button', { name: 'item.availability.addWindow' }))
    fireEvent.click(screen.getByRole('button', { name: 'item.availability.addWindow' }))
    expect(screen.getByRole('button', { name: 'save' })).toBeDisabled()
    expect(screen.getByText('item.availability.overlaps')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'save' }))
    expect(editItem).not.toHaveBeenCalled()
})
```

Extend this file's react import to `import { render, screen, fireEvent, waitFor } from '@testing-library/react'` (`waitFor` is already imported and unused; `fireEvent` is not). The tests render through the existing `Wrapper`, which *calls* `ownedItem`, inside `<StateProvider>`.

- [ ] **Step 2: Run them and watch them fail**

`npx jest --ci app/components/subpages/ownedItem.test.tsx` → FAIL: the first on a missing `addWindow` control / unchanged body, the second and third on the missing editor. If the first one *passes* before the change, that is a fixture problem (the body already echoes `itemData`) — make the second test the red one and keep the first as the regression guard, and say so in the commit message rather than dropping it.

- [ ] **Step 3: Wire the subpage**

Import `AvailabilityEditor` from `../availabilityEditor` and `{ dayInputToInstant, dayInputValue, draftToWindows, validateWindows, windowsToDraft }` plus `type DraftWindow` from `../../lib/availability` (this file's imports are relative, not root-relative — that is the source convention; only the *tests* use root-relative module ids).

State block, after `:53`, all unconditional:

```tsx
// Seeded from the item, then owned by this form: PATCH replaces the column, so the windows are only safe
// while they live in something the owner can see and change.
const [availability, setAvailability] = useState<DraftWindow[]>(() =>
    windowsToDraft(itemData.availability ?? [])
)
const [availableUntilDay, setAvailableUntilDay] = useState(dayInputValue(itemData.availableUntil))
const windowRejection = validateWindows(availability)
```

New block after the category `Dropdown` (`:227`), mirroring the create page exactly:

```tsx
<br />
<h3>{t('item.availability.title')}</h3>
<AvailabilityEditor drafts={availability} onChange={setAvailability} rejection={windowRejection} t={t} />
<br />
<h3>{t('item.availability.availableUntil')}</h3>
<input
    aria-label={t('item.availability.availableUntil')}
    className={inputStyles.input_left}
    type="date"
    value={availableUntilDay}
    onChange={(event) => setAvailableUntilDay(event.target.value)}
/>
{availableUntilDay !== '' ? (
    <Button title={t('item.availability.noUntil')} onClick={() => setAvailableUntilDay('')} />
) : null}
<br />
```

Save body (`:249-250`) becomes `availability: draftToWindows(availability)`, `availableUntil: availableUntilDay === '' ? null : dayInputToInstant(availableUntilDay)`, and the save `Button` gains `isDisabled={windowRejection !== null}`.

- [ ] **Step 4: Gates**

`npx jest --ci app/components/subpages/ownedItem.test.tsx` → PASS (four old, three new). Then `npx jest --ci` for the whole suite and `npx tsc --noEmit` clean. Expect `__tests__/pages/items/[id].test.tsx` to need nothing: its fixture's `availability: []` seeds an empty row list, and `windowsToDraft(itemData.availability ?? [])` covers a fixture that omits the key entirely (the backend always sends it, but the page fixtures do not all agree). If that file does fail, read it before changing it — it renders the branch between `ownedItem` and `foreignItem`, so a hook-count mistake shows up there first and that is a bug in Task 4's placement, not a fixture to update. Commit:

```bash
git add app/components/subpages/ownedItem.tsx app/components/subpages/ownedItem.test.tsx
git commit -m "feat: the edit form shows the item's windows, so it can change them without erasing them" \
  -m "It echoed itemData.availability into the body without ever displaying it. That round-trip was the only
thing keeping a web-edited item's windows alive, and PATCH replaces the column, so the fields had to become
form state seeded from the item before anyone could edit them. The hooks join the page's hook list - ownedItem
is called, not rendered, and there is no react-hooks lint here to catch getting that wrong."
```

---

### Task 5: The Dart rule set, and a `CustomPicker` that can start where it is told

**Files:**
- Create: `frontend_flutter/lib/model/availability_rules.dart`
- Modify: `frontend_flutter/lib/widget/element/custom_picker.dart`
- Test: `frontend_flutter/test/model/availability_rules_test.dart`
- Test: `frontend_flutter/test/widget/custom_picker_test.dart`

**Interfaces:**
- Consumes: `ItemTimeInterval` (`lib/model/item_time_interval.dart`, 2c).
- Produces (Task 6 and 7 build against exactly these names):
  ```dart
  class AvailabilityDraft {
    final int? startDayOfWeek, endDayOfWeek, startMinutes, endMinutes;
    const AvailabilityDraft({this.startDayOfWeek, this.endDayOfWeek, this.startMinutes, this.endMinutes});
    factory AvailabilityDraft.empty();   // Mon 09:00-17:00, complete and valid
    AvailabilityDraft copyWith({int? startDayOfWeek, int? endDayOfWeek, int? startMinutes, int? endMinutes});
  }
  enum AvailabilityRejectionCode { timeInvalid, dayInvalid, invertedWeek, emptyWindow, endsBeforeStart, overlaps }
  class AvailabilityRejection {
    const AvailabilityRejection(this.code, this.index, {this.other});
    final AvailabilityRejectionCode code; final int index; final int? other;
  }   // with value equality, so tests compare whole rejections rather than reaching into fields
  int? parseWireTime(String text)
  String toWireTime(int minutes)
  List<AvailabilityDraft> windowsToDraft(List<ItemTimeInterval> windows)
  List<ItemTimeInterval> draftToWindows(List<AvailabilityDraft> drafts)
  bool containsMinute(AvailabilityDraft row, int dayOfWeek, int minuteOfDay)
  AvailabilityRejection? validateAvailability(List<AvailabilityDraft> drafts)
  ```
- **`parseWireTime`, `toWireTime`, `containsMinute`, `validateAvailability` and the 21 rows must be the TypeScript module's, translated**: same codes, same check order, same verdicts. Deviating is the bug this plan's review exists to catch.
- `CustomPicker` gains `{int initialIndex = 0}`, forwarded through both private pickers, and both private pickers gain `{super.key}` so `CustomPicker`'s own `super.key` reaches the element that holds the selection (today the constructor takes a key and drops it, so a value-derived key cannot force a re-seed). A value outside `0 … values.length - 1`, and an empty list, render nothing instead of throwing:
`DropdownButton(value: widget._values[_selectedIndex])` is a `RangeError` on an empty list. **Corrected while
executing:** this bullet claimed `item_edit_screen.dart:250` could already hand it `List.empty()`. It cannot — the
picker is built only `if (_communityPage?.content.isNotEmpty == true)`, so that `?? List.empty()` was unreachable
and the crash was latent, never live (Task 5's commit message repeated the claim; the runbook now records the
correction, and the guards stay as tested coverage because a future caller's list really can be empty).

- [ ] **Step 1: Write the failing rule test — the same table again**

Create `frontend_flutter/test/model/availability_rules_test.dart`. Same 21 rows, same labels, same verdicts, in Dart, with the same citation comment as Task 1's file (pointing at `backend-quarkus/docs/runbook.md` and at `frontend-nextjs/app/lib/availability.test.ts` as its twin):

```dart
void main() {
  // Not `const`: `r(...)` calls parseWireTime, so the rows are built at runtime.
  final cases = <({String label, List<AvailabilityDraft> drafts, AvailabilityRejection? rejection})>[
    (label: 'Mon-Wed 09:00-17:00', drafts: [r(1, 3, '09:00Z', '17:00Z')], rejection: null),
    // … rows 2-21, transcribed from the plan's table …
  ];

  // One test per row, so a regression names itself instead of hiding behind the first failure of a loop.
  for (final caseRow in cases) {
    test(caseRow.label, () => expect(validateAvailability(caseRow.drafts), caseRow.rejection));
  }
}
```

with a file-local `r(int? sd, int? ed, String? st, String? et) => AvailabilityDraft(startDayOfWeek: sd, endDayOfWeek: ed, startMinutes: st == null ? null : parseWireTime(st), endMinutes: et == null ? null : parseWireTime(et));`. The rejection literals here are **whole** rejections (`const AvailabilityRejection(AvailabilityRejectionCode.overlaps, 0, other: 1)`) because the class has value equality and comparing the wrong row number is exactly as wrong as the wrong code — which is the same assertion the TypeScript table makes. Then test the module's own conversions: the offset-discard pair, `toWireTime(540)` → `'09:00Z'`, the artifact round-trip, `'9:00Z'` → `null` → `timeInvalid` (rows 18/19 go through `windowsToDraft`, exactly as on the web), and `containsMinute`'s three branches including row 8 (`Mon 23:59 → Tue 00:01` contains Tue 00:01 but not Wed 00:01, and not Mon 09:00).

Run: `flutter test test/model/availability_rules_test.dart` → FAIL (module missing). Then write `lib/model/availability_rules.dart`, whose header comment says why it is a translation:

```dart
/// The rules for a set of weekly lending windows, and the only place the app reads or writes their `HH:mm`
/// times. They are a translation of `frontend-nextjs/app/lib/availability.ts`, which is a translation of
/// `TimeIntervalModel` in the backend: same codes, same check order, same verdicts, and the 21-case table in
/// `test/model/availability_rules_test.dart` is the same table as
/// `frontend-nextjs/app/lib/availability.test.ts`. Two owners, two clients, one item - a set refused on one
/// and accepted on the other means the owner's restriction silently disappears when they switch phones.
///
/// What the backend does with a set it dislikes is the reason this exists at all: it answers HTTP 200, and
/// the next read is `availability: []`, which the booking rules read as "bookable on any date"
/// (`TimeIntervalModel.kt:43-53`, `ItemService.kt:485`, and `docs/runbook.md`'s 2026-11-25 table). So the
/// check happens here, before the request. Teaching the API to answer 400 instead is plan 2b's.
```

Re-run → PASS.

- [ ] **Step 2: Make `CustomPicker` seedable — test first**

Create `frontend_flutter/test/widget/custom_picker_test.dart`:

```dart
testWidgets('starts on the index it is given, not on the first value', (tester) async {
  await tester.pumpWidget(_wrap(CustomPicker(const ['a', 'b', 'c'], (_) {}, initialIndex: 2)));
  expect(find.text('c'), findsOneWidget);
});

// Coverage, not a fixed crash: DropdownButton(value: _values[_selectedIndex]) throws a RangeError on an empty
// list, and no current caller can hand one over (item_edit_screen only builds the picker for a non-empty page).
testWidgets('an empty list renders nothing instead of throwing', (tester) async {
  await tester.pumpWidget(_wrap(CustomPicker(const [], (_) {})));
  expect(find.byType(CustomPicker), findsOneWidget);
});

testWidgets('an index past the end renders nothing instead of throwing', (tester) async {
  await tester.pumpWidget(_wrap(CustomPicker(const ['a'], (_) {}, initialIndex: 5)));
  expect(find.text('a'), findsNothing);
});
```

`_wrap` is `test/widget/item_edit_screen_test.dart:20`'s helper plus a `Scaffold`: `MaterialApp(home: Scaffold(body: Center(child: child)))`. **Amended during execution:** copying it verbatim failed with "No Material widget found" on a bare `DropdownButton` — `home:` alone has no `Material` ancestor, and the edit screen only gets away with it because the screen brings its own `Scaffold`. Copy three lines rather than build a shared test util, but copy the working three lines. Material is the default test platform, so the `DropdownButton` branch is what runs; the Cupertino branch gets the same two guards. Run → FAIL (no named parameter `initialIndex`). Then implement in `lib/widget/element/custom_picker.dart`: `CustomPicker(List<String> values, PickerIndexCallback onSelect, {super.key, int initialIndex = 0})`, store `_initialIndex`, pass `initialIndex` plus `key` into both private widgets, add `{super.key}` to both, and in both states resolve `final index = _inRange(widget._initialIndex) ? widget._initialIndex : null;` returning `const SizedBox.shrink()` when null (for Cupertino: render the button disabled/empty rather than `widget._values[index]`). `_inRange` is `index >= 0 && index < widget._values.length`.

Run → PASS. `flutter analyze` clean, `dart format --output=none --set-exit-if-changed lib test` clean.

- [ ] **Step 3: Commit**

```bash
git add lib/model/availability_rules.dart test/model/availability_rules_test.dart lib/widget/element/custom_picker.dart test/widget/custom_picker_test.dart
git commit -m "feat: the lending-window rules on mobile, and a picker that can start on a value" \
  -m "availability_rules.dart is the web module translated, down to the rejection codes and the order they are
checked in, and its test is the same 21-row table taken from the artifact measurement. Two clients that
disagree about which window sets are valid would let an owner restrict an item into being bookable at any
time by editing it in the more forgiving one." \
  -m "CustomPicker had no way to show the current value, which an editor that seeds rows from the item needs -
it started on index 0 and dropped the key it was constructed with. It also now renders nothing on an empty list
or an out-of-range seed instead of throwing a RangeError; that one is tested coverage rather than a live bug,
since its only call site already guards for a non-empty list."
```

---

### Task 6: The mobile editor widget

**Files:**
- Create: `frontend_flutter/lib/widget/item/availability_editor.dart`
- Modify: `frontend_flutter/lib/l10n/app_en.arb`, `frontend_flutter/lib/l10n/app_de.arb`
- Test: `frontend_flutter/test/widget/availability_editor_test.dart`

**Interfaces:**
- Consumes: Task 5's `AvailabilityDraft`, `AvailabilityDraft.empty`, `AvailabilityRejection`, `AvailabilityRejectionCode`. It does not call `validateAvailability` (the screen does, and passes the result in) and never `containsMinute` or the wire conversions: a widget that owns its own rules is a widget whose rules the other client cannot see.
- Produces for Task 7 — three `final` public fields, because the widget holds no state and the tests read back what it was handed:
  ```dart
  class AvailabilityEditor extends StatelessWidget {
    AvailabilityEditor({
      super.key,
      required this.drafts,
      required this.onChanged,
      required this.rejection,
    });
    final List<AvailabilityDraft> drafts;
    final void Function(List<AvailabilityDraft> drafts) onChanged;
    final AvailabilityRejection? rejection;
  }
  ```
  Widget keys the tests use: `availability-add`, `availability-remove-<i>`, `availability-start-day-<i>`, `availability-end-day-<i>`, `availability-start-hour-<i>`, `availability-start-minute-<i>`, `availability-end-hour-<i>`, `availability-end-minute-<i>`.
- Weekday labels are **the app's own seven strings** (`availability_dayMon` … `availability_daySun`, `Mon Tue Wed Thu Fri Sat Sun` / `Mo Di Mi Do Fr Sa So`), listed in that order in `build`, so index `i` is day `i + 1`. **Amended during execution:** this bullet told Task 6 to use `MaterialLocalizations.of(context).shortWeekdays`, which does not exist — `flutter analyze` fails with "The getter 'shortWeekdays' isn't defined" on Flutter 3.41.9. What that class does expose is `narrowWeekdays`, which is single letters and Sunday-first (`S M T W T F S`: 'S' for both Saturday and Sunday, 'T' for three days), unusable in a menu a person picks from; and its `firstDayOfWeekIndex` is `0` = Sunday for `en`, so "Monday-first in both locales" was false for `en` as well. `intl`'s `DateFormat.E(locale)` could produce CLDR's short names, but only for locales whose date symbols the delegates happened to load — a second failure mode for seven words the app's own catalogues already hold.
- Each time is two `CustomPicker`s, an hour (00–23) and a minute (`00 15 30 45 59`), so every control on the screen is the same two-tap interaction, nothing has to be typed, and no widget test has to drive `showTimePicker`, whose entry mode changes with platform and theme. A minute that is not on that grid — `09:07` off a direct API write — joins **its own row's** list of choices and is selected, so the picker can never display a time that is not the row's value, and an owner cannot overwrite a minute they never chose. Windows composed on the web at any minute stay readable and editable here.
- Each picker carries two keys and both matter: the **outer** `KeyedSubtree(key: Key('availability-end-day-$i'))` is the stable handle the tests (and a future accessibility pass) use, and the **inner** `ValueKey('availability-end-day-$i-$value')` on the `CustomPicker` is what makes it re-seed, because `CustomPicker`'s own `_selectedIndex` is internal state and a row list that changes length hands each position whatever state that position had. Dropping either key breaks one of those two things silently.

- [ ] **Step 1: Add the localization keys, both files**

`app_en.arb` (and `app_de.arb`, German below). Flat keys, matching the file's existing `itemEditScreen_*` style:

```json
"availability_title": "Lending windows",
"availability_hint": "Leave this empty to allow bookings on any day. A booking has to fit inside one window, and a window cannot wrap from the end of the week to the start.",
"availability_add": "Add window",
"availability_remove": "Remove",
"availability_from": "From",
"availability_to": "To",
"availability_timeInvalid": "Window {row} has no valid time.",
"availability_dayInvalid": "Window {row} has no valid day.",
"availability_invertedWeek": "Window {row} ends earlier in the week than it starts. A window cannot wrap from Friday to Monday.",
"availability_emptyWindow": "Window {row} starts and ends at the same moment, so nothing can be booked in it.",
"availability_endsBeforeStart": "Window {row} ends before it starts on that day.",
"availability_overlaps": "Window {a} and window {b} touch or overlap. Leave a gap between them.",
  "availability_dayMon": "Mon",
  "availability_dayTue": "Tue",
  "availability_dayWed": "Wed",
  "availability_dayThu": "Thu",
  "availability_dayFri": "Fri",
  "availability_daySat": "Sat",
  "availability_daySun": "Sun",
"@availability_timeInvalid": { "placeholders": { "row": { "type": "String" } } },
"@availability_dayInvalid": { "placeholders": { "row": { "type": "String" } } },
"@availability_invertedWeek": { "placeholders": { "row": { "type": "String" } } },
"@availability_emptyWindow": { "placeholders": { "row": { "type": "String" } } },
"@availability_endsBeforeStart": { "placeholders": { "row": { "type": "String" } } },
"@availability_overlaps": { "placeholders": { "a": { "type": "String" }, "b": { "type": "String" } } }
```

The seven `availability_day*` keys are in week order on purpose: the editor builds its list in that order, so `index + 1` is the wire's `DayOfWeek` number with no lookup table to get wrong. German: `Mo Di Mi Do Fr Sa So`. (No `@…placeholders` metadata for them — they take none.)

German: `Ausleihzeiten`; hint "Leer lassen, um Buchungen an jedem Tag zu erlauben. Eine Buchung muss komplett in ein Zeitfenster passen, und ein Fenster kann nicht von Freitag auf Montag übergreifen."; `Fenster hinzufügen`; `Entfernen`; `Von`; `Bis`; and the six messages mirroring the web copy ("Fenster {row} hat keine gültige Uhrzeit." / "…keinen gültigen Wochentag." / "…endet in der Woche vor seinem Start. Ein Fenster kann nicht von Freitag auf Montag übergreifen." / "…startet und endet im selben Moment, gebucht werden kann darin nichts." / "…endet an diesem Tag vor seinem Start." / "Fenster {a} und Fenster {b} berühren oder überlappen sich. Lass eine Lücke dazwischen.").

Run `flutter gen-l10n` (or any `flutter test`, which regenerates) and confirm `lib/gen_l10n/app_localizations.dart` gains the getters — that directory is gitignored, never committed.

- [ ] **Step 2: Write the failing widget test**

Create `frontend_flutter/test/widget/availability_editor_test.dart` with its own `_wrap` (`MaterialApp` + the four delegates, `supportedLocales: [Locale('en')]`, as `test/widget/item_edit_screen_test.dart:20-31` **and wrapped in a `Scaffold`** — the editor contains `CustomPicker`s, and `DropdownButton` asserts on a `Material` ancestor, which a bare `home:` does not provide; found by running Task 5's tests), a collecting harness, and one helper — tapping a `CustomPicker` is a two-step interaction most tests need:

```dart
/// Holds the drafts the way the screen will, so the editor really is the stateless thing it claims to be,
/// and hands every onChanged payload to the test.
class _Harness extends StatefulWidget {
  const _Harness({required this.initial, this.rejection, this.onEmit});
  final List<AvailabilityDraft> initial;
  final AvailabilityRejection? rejection;
  final void Function(List<AvailabilityDraft> drafts)? onEmit;
  @override
  State<_Harness> createState() => _HarnessState();
}

class _HarnessState extends State<_Harness> {
  late List<AvailabilityDraft> _drafts = widget.initial;
  @override
  Widget build(BuildContext context) => AvailabilityEditor(
      drafts: _drafts,
      rejection: widget.rejection,
      onChanged: (next) => setState(() {
            widget.onEmit?.call(next);
            _drafts = next;
          }));
}

/// Opens the picker `key` and chooses the entry labelled `label`. `DropdownButton` renders its menu in an
/// overlay that also contains the closed button's own item, hence `.last`.
Future<void> _pick(WidgetTester tester, Key key, String label) async {
  await tester.tap(find.byKey(key));
  await tester.pumpAndSettle();
  await tester.tap(find.text(label).last);
  await tester.pumpAndSettle();
}
```

Six tests. The two that assert on what the editor handed out declare `late List<AvailabilityDraft> emitted;` in their own body and pass `onEmit: (next) => emitted = next`; the rest leave it out.

```dart
// an owner who reads "no windows" as "not set up yet" would otherwise ship an item bookable at any time
testWidgets('an empty list says what it means instead of showing nothing', (tester) async {
  await tester.pumpWidget(_wrap(_Harness(initial: const [])));
  expect(find.text('Leave this empty to allow bookings on any day. A booking has to fit inside one '
      'window, and a window cannot wrap from the end of the week to the start.'), findsOneWidget);
  expect(find.text('Remove'), findsNothing);
});

testWidgets('adding a window adds a complete, valid row', (tester) async {
  await tester.pumpWidget(_wrap(_Harness(initial: const [])));
  await tester.tap(find.byKey(const Key('availability-add')));
  await tester.pumpAndSettle();
  expect(tester.widget<AvailabilityEditor>(find.byType(AvailabilityEditor)).drafts,
      [AvailabilityDraft.empty()]);
  // Two, not one: the default row is Mon 09:00-17:00, so both day pickers say Mon. An assertion that said
  // findsOneWidget here would be asserting that the row had lost its end day.
  expect(find.text('Mon'), findsNWidgets(2));
  expect(find.text('09'), findsOneWidget);
});

testWidgets('changing the To day reaches the callback as the wire value', (tester) async {
  late List<AvailabilityDraft> emitted;
  await tester.pumpWidget(_wrap(_Harness(
      initial: [AvailabilityDraft.empty()], onEmit: (next) => emitted = next)));
  await _pick(tester, const Key('availability-end-day-0'), 'Fri');
  expect(emitted.single.endDayOfWeek, 5);
  expect(emitted.single.startDayOfWeek, 1);
});

testWidgets('changing a time is two picks and lands as minutes of day', (tester) async {
  late List<AvailabilityDraft> emitted;
  await tester.pumpWidget(_wrap(_Harness(
      initial: [AvailabilityDraft.empty()], onEmit: (next) => emitted = next)));
  await _pick(tester, const Key('availability-start-hour-0'), '07');
  expect(emitted.single.startMinutes, 420);
  await _pick(tester, const Key('availability-start-minute-0'), '30');
  expect(emitted.single.startMinutes, 450);
});

// A window from the API can be at 09:07. Showing 09:00 for it would let the owner save a change to a time
// they never picked, so the off-grid minute joins its own list of choices instead of being rounded away.
testWidgets('a time that is not on the grid is shown as itself', (tester) async {
  await tester.pumpWidget(_wrap(_Harness(initial: const [
    AvailabilityDraft(startDayOfWeek: 1, endDayOfWeek: 2, startMinutes: 547, endMinutes: 1020),
  ])));
  expect(find.text('09'), findsOneWidget);
  expect(find.text('07'), findsOneWidget);
});

testWidgets('an overlapping set names both windows', (tester) async {
  await tester.pumpWidget(_wrap(_Harness(initial: [
    AvailabilityDraft.empty(),
    AvailabilityDraft.empty(),
  ], rejection: const AvailabilityRejection(AvailabilityRejectionCode.overlaps, 0, other: 1))));
  expect(find.text('Window 1 and window 2 touch or overlap. Leave a gap between them.'), findsOneWidget);
});
```

The `late List<AvailabilityDraft> emitted;` is assigned before any assertion, so a test that reads it after a `_pick` is asserting what the editor actually handed out, not what the harness happens to render.

Run: `flutter test test/widget/availability_editor_test.dart` → FAIL (widget missing).

- [ ] **Step 3: Write the widget**

Create `frontend_flutter/lib/widget/item/availability_editor.dart`. Header comment:

```dart
/// The owner's weekly lending windows, as editable rows, and the only screen-side code that touches them.
///
/// Rows are built from the shared [CustomPicker] over native widget types, and every row's pickers are keyed
/// by their current value, because a row list that changes length keeps the picker state of whichever
/// position it occupies. The rules are not here: they are in `model/availability_rules.dart`, which is the
/// web module (`frontend-nextjs/app/lib/availability.ts`) translated, and the reason the copy in both
/// clients says the same thing about the same bad set.
```

Per row, a `Column` inside a `Padding`, keyed `Key('availability-row-$i')`. `weekdays` is the seven `availability_day*` strings in Mon…Sun order, built once in `build`, so `index + 1` is the wire's day number (see the Interfaces bullet for why not the platform's weekday symbols):

```dart
Row(children: [
  Expanded(child: KeyedSubtree(
      key: Key('availability-start-day-$i'),
      child: CustomPicker(weekdays, (index) => _patch(i, (d) => d.copyWith(startDayOfWeek: index + 1)),
          key: ValueKey('availability-start-day-$i-${draft.startDayOfWeek}'),
          initialIndex: (draft.startDayOfWeek ?? 1) - 1))),
  const Text(' – '),
  Expanded(child: KeyedSubtree(
      key: Key('availability-end-day-$i'),
      child: CustomPicker(weekdays, (index) => _patch(i, (d) => d.copyWith(endDayOfWeek: index + 1)),
          key: ValueKey('availability-end-day-$i-${draft.endDayOfWeek}'),
          initialIndex: (draft.endDayOfWeek ?? 1) - 1))),
  TextButton(
    key: Key('availability-remove-$i'),
    onPressed: () => onChanged(List.of(drafts)..removeAt(i)),
    child: Text(AppLocalizations.of(context)!.availability_remove),
  ),
]),
```

The remove control is a labelled `TextButton`, not an `IconButton` with a tooltip: a tooltip's text is not in the widget tree, so "a row you cannot remove" and "a row whose remove button did not render" are indistinguishable in a test — and the label is also what makes the control discoverable to the owner.

and a second and third `Row` that set the two times, four `CustomPicker`s per time — hour and minute each. No dialog: `showTimePicker`'s entry mode varies by platform and theme, and a screen whose every control is a picker is a screen whose widget tests are `tap`, `tap`.

```dart
Row(children: [
  Text('${AppLocalizations.of(context)!.availability_from} ',
      style: const TextStyle(fontSize: 12.0)),
  Expanded(child: KeyedSubtree(
      key: Key('availability-start-hour-$i'),
      child: CustomPicker(twoDigits(List.generate(24, (hour) => hour)),
          (index) => _patchHour(i, true, index),
          key: ValueKey('availability-start-hour-$i-${draft.startMinutes}'),
          initialIndex: hourIndex(draft.startMinutes)))),
  Expanded(child: KeyedSubtree(
      key: Key('availability-start-minute-$i'),
      child: CustomPicker(twoDigits(minuteChoices(draft.startMinutes)),
          (index) => _patchMinute(i, true, minuteChoices(draft.startMinutes)[index]),
          key: ValueKey('availability-start-minute-$i-${draft.startMinutes}'),
          initialIndex: minuteIndex(draft.startMinutes)))),]),
```

and the same pair for the end time, keyed `availability-end-hour-$i` / `availability-end-minute-$i`, prefixed with `availability_to`. `initialIndex` is the index *within that row's own choice list*, which is why off-grid minutes work: `minuteIndex(547)` is the position of `7` in `[0, 7, 15, 30, 45, 59]`, not `547 ~/ 15`. The helpers are file-private and total about fifteen lines:

```dart
/// Quarter hours, plus :59 so "all week, until midnight" is reachable from a new row - the whole-week window
/// is what an owner who wants no weekday restriction but a nightly one is looking for, and runbook.md's
/// window table measures it as a working shape.
const List<int> _minutes = [0, 15, 30, 45, 59];

/// The minute choices for one value: the grid, and the value itself if it is off-grid, so a window that
/// arrived at 09:07 from the API shows 07 and not 00, and an owner cannot overwrite a time they never chose.
List<int> minuteChoices(int? minutesOfDay) {
  final minute = (minutesOfDay ?? 0) % 60;
  if (_minutes.contains(minute)) return _minutes;
  return ([..._minutes, minute]..sort());
}
List<String> twoDigits(List<int> values) => [for (final v in values) v.toString().padLeft(2, '0')];
```

The two callbacks hand the helpers the *value*, never a position: `_patchHour(i, true, index)` is honest only because the hour list is exactly `0..23`, so index equals hour, and the minute callback is `(index) => _patchMinute(i, true, minuteChoices(draft.startMinutes)[index])`. So `void _patchHour(int row, bool isStart, int hour)` and `void _patchMinute(int row, bool isStart, int minute)` each recompute `hour * 60 + minute` from the *other* half's current value — picking an hour never resets the minutes and vice versa — and both go through `_patch(row, (draft) => draft.copyWith(…))`, which rebuilds the list immutably and calls `onChanged`. `hourIndex(minutesOfDay)` is `(minutesOfDay ?? 0) ~/ 60`; `minuteIndex(minutesOfDay)` is `minuteChoices(minutesOfDay).indexOf((minutesOfDay ?? 0) % 60)`, a lookup rather than arithmetic, which is what makes an off-grid minute come back selected. The widget holds no state, which is what lets Task 7's screen own the value.

Above the rows: `Text(availability_title)` + `Text(availability_hint)` (small, `Colors.grey[700]`). Below: `TextButton(key: Key('availability-add'), …)` adding `AvailabilityDraft.empty()`, then when `rejection != null` a `Text` in `Colors.red` built by a local `switch (rejection.code)` over the six codes with `row: '${index + 1}'` / `a:` `b:` filled. Every number that reaches an ARB placeholder is a `String`, per the placeholder types declared in Step 1. **This widget owns the message map**: Task 7's screen passes the rejection straight through rather than translating the codes a second time, so both clients say the same sentence about the same bad set from one place.

- [ ] **Step 4: Gates**

`flutter test test/widget/availability_editor_test.dart` → PASS. `flutter analyze` → No issues found. `dart format --output=none --set-exit-if-changed lib test` → clean. Commit:

```bash
git add lib/widget/item/availability_editor.dart test/widget/availability_editor_test.dart lib/l10n/app_en.arb lib/l10n/app_de.arb
git commit -m "feat: an owner can compose lending windows on a phone" \
  -m "Rows of day and time pickers over the shared CustomPicker, every picker keyed by its value so a list that
changes length cannot leave a picker showing another row's choice. Times are hour and minute pickers over the
quarter-hour grid plus :59, and a window that arrived off-grid joins its own list of minutes rather than
being rounded, so a row never shows a time that is not its value." \
  -m "Weekday labels are the app's own seven strings in Mon..Sun order, so index + 1 is the wire's DayOfWeek
number. MaterialLocalizations has no short-weekday list in this Flutter, and its narrowWeekdays is Sunday-first
single letters. The empty list says out loud that it means 'any day', because that is what the backend does
with it."
```

---

### Task 7: Wire the mobile edit screen, and stop losing the three fields it never showed

**Files:**
- Modify: `frontend_flutter/lib/widget/item/item_edit_screen.dart` (`:56-66` state, `:74-85` `_selectDate`, `:91-106` item listener, `:107-113` community listener, after `:278` new block, `:289-327` save button)
- Test: `frontend_flutter/test/widget/item_edit_screen_test.dart` (extend; `_wrap`, `communityPage`, `MockItemService` already exist)

**Interfaces:**
- Consumes: Task 5's rules module, Task 6's `AvailabilityEditor`.
- Produces: nothing. `ItemEditScreen` keeps `ItemEditScreen({super.key, Item? item})`.
- Three defects get fixed here because they are the same shape as the one 2c fixed for `availability`, and because the screen now has real state to seed — so the tests can see the difference:
  1. `availableUntil: _selectedDate` (`:310`) — `_selectedDate` starts `null`, so editing an item and pressing Save clears its end date unless the owner happens to re-pick it. The *display* already falls back to `_item?.availableUntil` (`:274-277`), which is why it has looked fine.
  2. `communityUuid: _communityPage?.content[_selectedCommunity].uuid` (`:308`) with `int _selectedCommunity = 0` (`:64`) — an untouched picker means the first community in *my* list, which is not necessarily the item's. Saving an item in community B moves it to community A.
  3. `_selectDate` (`:74-85`) offers `initialDate: DateTime.now(), firstDate: DateTime.now()`, so an item whose stored end date is already past cannot be re-picked at all.

- [ ] **Step 1: Write the three failing tests**

Append to `test/widget/item_edit_screen_test.dart`, reusing `_wrap`, `_switchValue`, `communityPage` and the `MockItemService` stubs. Give the test's `communityPage` a second entry locally (a `DataPage` built inside the test, `c1` then `c2`) where needed; leave the shared one alone so the three existing tests do not move.

```dart
// PATCH replaces the column, so a field the form does not show is a field it erases. 2c found this for the
// windows; availableUntil and communityUuid are the same bug and were listed as out of scope there.
testWidgets('editing an item keeps its end date when the owner only changes the name', (tester) async {
  final until = DateTime(2027, 3, 5);
  final item = Item(uuid: 'i4', name: 'Ladder', availableUntil: until);
  when(mockItemService.getItem('i4')).thenAnswer((_) async => DataResponse<Item>(data: item, errorMessage: null));
  when(mockItemService.getItemImage('i4')).thenAnswer(
      (_) async => DataResponse<Uint8List?>(data: null, errorMessage: null));
  when(mockItemService.updateItem(any)).thenAnswer(
      (_) async => DataResponse<Item>(data: item, errorMessage: null));

  await tester.pumpWidget(_wrap(ItemEditScreen(item: item)));
  await tester.pumpAndSettle();
  await tester.tap(find.text('Save'));
  await tester.pumpAndSettle();

  final sent = verify(mockItemService.updateItem(captureAny)).captured.single as Item;
  expect(sent.availableUntil, until);
});

testWidgets('editing an item keeps its community when the owner never touches the picker', (tester) async {
  when(mockCommunityService.getMyCommunities()).thenAnswer((_) async => DataResponse<DataPage<Community>>(
      data: DataPage<Community>(
        content: [Community(uuid: 'c1', name: 'First'), Community(uuid: 'c2', name: 'Second')],
        isFirstPage: true, isLastPage: true, pageNumber: 0, pageSize: 20, totalElements: 2, totalPages: 1,
      ),
      errorMessage: null));
  final item = Item(uuid: 'i5', name: 'Ladder', communityUuid: 'c2');
  when(mockItemService.getItem('i5')).thenAnswer((_) async => DataResponse<Item>(data: item, errorMessage: null));
  when(mockItemService.getItemImage('i5')).thenAnswer(
      (_) async => DataResponse<Uint8List?>(data: null, errorMessage: null));
  when(mockItemService.updateItem(any)).thenAnswer(
      (_) async => DataResponse<Item>(data: item, errorMessage: null));

  await tester.pumpWidget(_wrap(ItemEditScreen(item: item)));
  await tester.pumpAndSettle();
  await tester.tap(find.text('Save'));
  await tester.pumpAndSettle();

  // This is the test that is red before the change: the picker sat on index 0 and the body took
  // content[0].uuid, so an untouched save moved the item from 'Second' to 'First'.
  final sent = verify(mockItemService.updateItem(captureAny)).captured.single as Item;
  expect(sent.communityUuid, 'c2');

  // Put the shared one-community page back for the tests that run after this one.
  when(mockCommunityService.getMyCommunities()).thenAnswer((_) async =>
      DataResponse<DataPage<Community>>(data: communityPage, errorMessage: null));
});

// A rejected set must never reach the API: it would be answered with 200 and then read back as [] - no
// restriction at all - which is the opposite of what the owner just asked for.
testWidgets('an invalid window set blocks the save and says which window is wrong', (tester) async {
  final item = Item(uuid: 'i6', name: 'Ladder');
  when(mockItemService.getItem('i6')).thenAnswer((_) async => DataResponse<Item>(data: item, errorMessage: null));
  when(mockItemService.getItemImage('i6')).thenAnswer(
      (_) async => DataResponse<Uint8List?>(data: null, errorMessage: null));

  await tester.pumpWidget(_wrap(ItemEditScreen(item: item)));
  await tester.pumpAndSettle();
  await tester.tap(find.byKey(const Key('availability-add')));
  await tester.pumpAndSettle();
  await tester.tap(find.byKey(const Key('availability-add')));
  await tester.pumpAndSettle();

  // Two identical Mon 09:00-17:00 rows: the second touches the first.
  expect(find.text('Window 1 and window 2 touch or overlap. Leave a gap between them.'), findsOneWidget);
  // CustomButton renders no InkWell at all when it is disabled (custom_button.dart:62), so the tap finds
  // nothing to hit and warnIfMissed has to be off for the assertion below to mean anything.
  await tester.tap(find.text('Save'), warnIfMissed: false);
  await tester.pumpAndSettle();
  verifyNever(mockItemService.updateItem(any));
});

testWidgets('a window added here reaches the saved item', (tester) async {
  final item = Item(uuid: 'i7', name: 'Ladder', availability: const []);
  when(mockItemService.getItem('i7')).thenAnswer((_) async => DataResponse<Item>(data: item, errorMessage: null));
  when(mockItemService.getItemImage('i7')).thenAnswer(
      (_) async => DataResponse<Uint8List?>(data: null, errorMessage: null));
  when(mockItemService.updateItem(any)).thenAnswer(
      (_) async => DataResponse<Item>(data: item, errorMessage: null));

  await tester.pumpWidget(_wrap(ItemEditScreen(item: item)));
  await tester.pumpAndSettle();
  await tester.tap(find.byKey(const Key('availability-add')));
  await tester.pumpAndSettle();
  await tester.tap(find.text('Save'));
  await tester.pumpAndSettle();

  final sent = verify(mockItemService.updateItem(captureAny)).captured.single as Item;
  expect(sent.availability, const [
    ItemTimeInterval(startDayOfWeek: 1, endDayOfWeek: 1, startTimeAt: '09:00Z', endTimeAt: '17:00Z'),
  ]);
});
```

This file's imports gain `item_time_interval.dart` (2c put it in `test/model/item_test.dart`, not here) and nothing else; `Key` and `find` come with `flutter_test`. Note the `updateItem` stub returns the *same* item the owner edited: the assertions read the captured request, not the response, so that does not hide anything.

Run: `flutter test test/widget/item_edit_screen_test.dart` → the first three new tests fail (a cleared date, a moved community, a save that went out anyway); the fourth may pass before the change, since 2c already carries the windows across — keep it either way, it is the guard that the new state does not break that. The 2c test at `:115` must still pass.

- [ ] **Step 2: Replace the three unseeded fields**

In `_ItemEditScreenState`, **replacing** `int _selectedCommunity = 0;` (`:64`) and keeping the existing `DateTime? _selectedDate;` (`:65`) — these are the fields whose unseeded defaults the tests above just caught:

```dart
List<AvailabilityDraft> _drafts = const [];

// Until the owner moves the picker, the item's own community is the answer, not whatever is first in my
// list: content[_selectedCommunity] with a picker sitting on 0 silently moved the item somewhere else.
int _pickedCommunity = 0;
bool _communityTouched = false;
DateTime? _selectedDate;
bool _dateTouched = false;
```

Add the two resolvers as methods (pure, so the tests above can reach them through the UI):

```dart
/// The row of my communities the form should use: the item's own until the owner picks otherwise, falling
/// back to the picked index when the item's community is not mine at all (which the picker cannot show).
int _communityIndex(DataPage<Community>? page, Item? item) {
  if (page == null || page.content.isEmpty) return -1;
  if (_communityTouched) return _pickedCommunity;
  final index = page.content.indexWhere((community) => community.uuid == item?.communityUuid);
  return index >= 0 ? index : _pickedCommunity;
}

/// The date the form should use, for the same reason: `_selectedDate` starts null, and a null on save means
/// "no end date", so an untouched form was clearing the owner's date every time.
DateTime? _untilDate(Item? item) => _dateTouched ? _selectedDate : item?.availableUntil;
```

In the `ItemEditCubit` listener (`:91-106`) seed the rows:

```dart
_drafts = windowsToDraft(_item?.availability ?? const []);
```

`_selectDate` seeds from the current value and never moves below today:

```dart
Future<void> _selectDate(BuildContext context) async {
  final stored = _untilDate(_item);
  final today = DateTime.now();
  final initial = (stored != null && stored.isAfter(today)) ? stored : today;
  final picked = await showDatePicker(
      context: context, initialDate: initial, firstDate: today, lastDate: DateTime(2050));
  if (picked != null && picked != _untilDate(_item)) {
    setState(() {
      _dateTouched = true;
      _selectedDate = picked;
    });
  }
}
```

The community `CustomPicker` (`:246-252`) becomes seeded and touch-tracking, with the index computed once:

```dart
Builder(builder: (context) {
  final index = _communityIndex(_communityPage, _item);
  return CustomPicker(
      _communityPage?.content.map((e) => e.name!).toList() ?? List.empty(), (picked) {
    setState(() {
      _communityTouched = true;
      _pickedCommunity = picked;
    });
  },
      key: ValueKey('community-picker-$index'),
      initialIndex: index);
}),
```

and the three save-body fields become:

```dart
final communityIndex = _communityIndex(_communityPage, _item);
// ...
availability: draftToWindows(_drafts),                       // was: _item?.availability ?? const []
communityUuid: communityIndex >= 0 ? _communityPage!.content[communityIndex].uuid : null,
availableUntil: _untilDate(_item),                           // was: _selectedDate
```

The `availability` line keeps 2c's carry-across working by a better route: the windows are seeded into `_drafts` from the server's answer and sent back through the same rules module the editor edits, so a window the owner never looked at still round-trips, and one they did is converted by `toWireTime` — which is the only place a `Z` gets written.

- [ ] **Step 3: Put the editor on the screen**

After the `availableUntil` row (`:278`), before the closing of the scroll column:

```dart
const SizedBox(height: 24),
AvailabilityEditor(
  drafts: _drafts,
  rejection: validateAvailability(_drafts),
  onChanged: (next) => setState(() => _drafts = next),
),
```

and the Save `CustomButton` gains `isEnabled: validateAvailability(_drafts) == null`. That is the whole of the screen's involvement in the rules: **`AvailabilityEditor` owns the six-code message map** (Task 6), so the screen passes the rejection in and renders nothing of its own. A second `switch` over the codes here would be a second place for the two clients' copy to drift apart, which is the failure this plan exists to prevent.

Add the imports: `../../model/availability_rules.dart` and `availability_editor.dart`. `validateAvailability` is called in `build`, so it runs per keystroke over a list an owner will never make longer than a handful — no memoisation, and do not add any.

- [ ] **Step 4: Gates**

`flutter test test/widget/item_edit_screen_test.dart` → PASS, all seven (three from 2c, four added above). `flutter test` → whole suite green and **larger than 157** (2c's baseline) — if the count is the same, a new test did not run. `flutter analyze` → No issues found. `dart format --output=none --set-exit-if-changed .` → clean. Commit:

```bash
git add lib/widget/item/item_edit_screen.dart test/widget/item_edit_screen_test.dart
git commit -m "feat: the mobile item form sets the lending window, and stops erasing two other fields it hid" \
  -m "availableUntil and communityUuid are the bug 2c fixed for the windows: the save builds the body from form
state, so a field the form does not seed is a field it clears. An untouched date picker meant 'no end date'
and an untouched community picker meant the first community in my list, which moved the item. Both now hold
the item's own value until the owner changes it, and the date picker can actually reach a stored date instead
of starting at today with today as the floor." \
  -m "An invalid window set disables Save. The API answers a set it dislikes with 200 and then reads it back
as no restriction at all, so the one thing that must not happen is the request going out."
```

---

### Task 8: Measure the one thing the plan assumed, fix the comments that now lie, and gate everything

**Files:**
- Modify: `backend-quarkus/docs/runbook.md` (the 2026-11-25 section's closing paragraph; one new "what does not work" entry if the measurement finds a surprise)
- Modify: `backend-quarkus/docs/superpowers/specs/2026-11-22-pilot-readiness-design.md` (tick Phase 2's web/Flutter availability bullets; note what 2d shipped vs deferred)
- Modify: `frontend_flutter/lib/model/item.dart:21-24`, `frontend_flutter/lib/model/item_time_interval.dart:9-12`, `frontend-nextjs/app/models/item.ts:20-37` (comments that assert there is no editor)
- No test files.

- [ ] **Step 1: Measure what "available until that day" means**

The web and the phone now send the same instant for the same picked day, but whether the picked day itself is still bookable is the backend's answer, and both clients' labels ("Available until" / "Verfügbar bis") imply *including* it. Probe it, on the packaged jar against **compose's postgres on 5433** (never 5432; `./mvnw test` owns 5432):

```bash
cd backend-quarkus
docker compose -f docker/compose.dev.yml up -d postgres      # 5433
./mvnw -B -DskipTests package                                # or reuse target/quarkus-app/quarkus-run.jar
java -jar target/quarkus-app/quarkus-run.jar &               # 8080
# token as alice (client_credentials), then:
#   POST /api/user/item/  {"name":"2d until probe", …, "availableUntil":"<local midnight 3 days out>", …}
#   POST /api/user/item/<uuid>/booking  as jdoe, end date on / one day after that instant
```

Record the actual `ItemService` error code in the runbook next to the existing `DATE_EXCEEDS_AVAILABLE_UNTIL` note, and the verdict in one sentence: does an end date equal to the picked day's local midnight still allow a booking *ending that day*? If it does not, add a "What does not work" entry: the label says one thing and the check does the other, in both clients, and the fix is a label or a comparison — name which, but change neither in this plan. If a one-day shift would fix it, that is a `2b` entry, not a 2d edit. Tear the stack down and prove 5432 is untouched:

```bash
pkill -f 'quarkus-app/quarkus-run.jar'; docker compose -f docker/compose.dev.yml down -v
export PGPASSWORD=quarkus
psql -h localhost -p 5432 -U quarkus -d quarkus -Atc "select count(*) from item where name like '2d %'"   # 0
```

- [ ] **Step 2: Fix the three comments that now assert the opposite of the truth**

`frontend_flutter/lib/model/item.dart:21-24` says an item "is bookable for any date until its owner sets a window **on the web**", and `frontend_flutter/lib/model/item_time_interval.dart:9-12` says "the app has no availability editor (that is plan 2d)"; `frontend-nextjs/app/models/item.ts` ends with "No UI reads these fields yet — the availability editor is plan 2d's". All three were true when written and are false after Task 7. Rewrite each to what is now true, keeping the parts that are load-bearing: the four wire keys, "empty means no restriction", "PATCH replaces the column so everything must be sent back", and — in the Dart carrier — that the class still parses nothing, with the editor living beside it. Do not delete the measured facts while editing the tense.

- [ ] **Step 3: Record in the runbook that the clients now guard, and that the server still does not**

The 2026-11-25 section's closing paragraph says the editor "refuses these shapes itself, because the API will not" in the future tense. Change it to present, name the two files (`frontend-nextjs/app/lib/availability.ts`, `frontend_flutter/lib/model/availability_rules.dart`) and the shared 21-row table in their tests, and keep stating plainly that the API itself still answers 200 and empties the set — plan 2b's, unchanged. Add one line for the `CustomPicker` empty-list crash the plan fixed (`item_edit_screen.dart` could already hand it an empty list when the owner is in no community).

- [ ] **Step 4: Tick the spec, honestly**

In the spec's Phase 2 lists, mark the availability-editor and `availableUntil` items done for both clients. Anything the plan deliberately left out stays listed: the backend's own rejection (2b), the borrower's view of the windows, and the `Fri → Mon` expression. One sentence per tick, no victory lap; the spec's "the owner sets or changes the window on the web" line gets its correction (it was never true before this plan) already recorded in the runbook, so reference that rather than repeating it.

- [ ] **Step 5: Full gates on all three trees**

```bash
cd frontend_flutter && export PATH="$HOME/development/flutter/bin:$PATH"
flutter pub get && flutter gen-l10n && flutter analyze && flutter test
dart format --output=none --set-exit-if-changed .
cd ../frontend-nextjs && npx tsc --noEmit && npx jest --ci
cd ../backend-quarkus && git status --porcelain    # docs only; no src/, no target/
```

Expected: Flutter 0 analyze issues, test count above 157, format clean; web `tsc` 0 errors, jest ≥ 209 tests / ≥ 44 suites, 0 failed. Any *skipped* or silently-absent test is a failure to explain, not a pass.

- [ ] **Step 6: Commit, push, open the three PRs**

```bash
cd backend-quarkus && git add docs && git commit -m "docs: the lending window is now something an owner can set" \
  -m "Both editors enforce the 21-case table, so a runbook row that used to read 'accepted, and then the item
is bookable any day' now reads 'refused before the request'. The API itself still answers 200 and empties the
set - plan 2b's, unchanged."
```

The branches already exist (they were cut before Task 1), so this step only pushes and opens. In each of the three repos, in this order — backend first, since the two client PRs describe behaviour against it:

```bash
cd frontend_flutter   # then frontend-nextjs, then backend-quarkus
git log --oneline feature/mobile-item-availability..HEAD          # what is about to be public
git -c credential.helper='!f() { echo "username=x-access-token"; echo "password=$(gh auth token)"; }; f' \
    push -u origin feature/availability-editor
gh pr create --base feature/mobile-item-availability --head feature/availability-editor \
    --title "…" --body "…"     # state: stacks on 2c's branch; retarget to feature/complete-booking-logic
                               # once #20 merges; and that 0 status checks means NOT RUN, not passed
```

Verify each PR server-side through `api.github.com` rather than trusting the push's exit code (HTTPS to `github.com` is intermittently answered by a captive portal with HTML and exit 0): `gh api repos/mako9/<repo>/pulls/<n> --jq '.head.sha'` must equal the local `git rev-parse HEAD`.

---

## Handoff notes to write when the branch is done

- The branch chain is three deep (`main` → `feature/complete-booking-logic` → `feature/mobile-item-availability` → `feature/availability-editor`) in all three repos; retarget 2d's PRs to `feature/complete-booking-logic` after #20 merges, and 2c's after #19/#23/#15.
- Two human passes remain owed, both pre-pilot: a real browser walkthrough of the web app (no automated test has ever been through Keycloak login) and an Android runtime pass (no SDK here; every Flutter claim in this plan rests on widget tests).
- The two clients now refuse 21 window shapes between them. If 2b makes the API reject them with 400, the client guards must stay (they are what keeps a bad set off the wire and out of a 200-that-means-yes) and the copy should stop being the only feedback the owner gets.
