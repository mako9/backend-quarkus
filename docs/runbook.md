# Runbook — running the artifacts that ship

Written 2026-11-23 by Phase 1, Task 8. Every command below was run on this machine that day; *Verified*
holds the decisive lines, *What does not work* is as important as the rest. Phase 5 copies its container
contract from here.

## One-time setup

```bash
cd backend-quarkus
docker compose -f docker/compose.dev.yml up -d
```

PostgreSQL 17 on **5433** and Keycloak 26.5.4 on **8180**, realm `quarkus` imported from
`config/quarkus-realm.json`. 5433 because a host PostgreSQL already owns 5432 on this machine — the
host one holds the developer's own `quarkus` and `quarkus_test` databases.

Realm contents (from the admin API, which needs a master-realm token; `curl -u admin:admin` is refused):

- clients: `backend-service` (plus account, account-console, admin-cli, broker, realm-management,
  security-admin-console)
- realm roles: `user`, `admin`, `confidential` (+ the Keycloak built-ins)
- users: `alice`, `jdoe`, `admin` — passwords equal the username. These come from the realm file, so a
  fresh stack already has logins; no user has to be created for local work.

Tear it down with `docker compose -f docker/compose.dev.yml down` (add `-v` to drop the database volume).

## Backend

```bash
cd backend-quarkus
./mvnw -B -DskipTests package
java -jar target/quarkus-app/quarkus-run.jar
```

No environment is needed for a local run: the default URL is `jdbc:postgresql://localhost:5433/quarkus`, the
database in `docker/compose.dev.yml`. It used to be an unqualified `localhost` — port 5432, the developer's own
postgres — and `quarkus.liquibase.migrate-at-start=true` is not profile-scoped, so an unconfigured run migrated
*that* database. It did, on 2026-11-23. A deployment sets `QUARKUS_DATASOURCE_JDBC_URL`; if it forgets, startup
fails on a refused connection instead of quietly writing somewhere else. Measured after the change, with no
datasource environment at all: boot reached `Profile prod activated`, `POST /api/user/community/` answered 200,
the row was in the 5433 database and absent from the 5432 one, whose `databasechangelog` still had its previous
5 rows and execution timestamp.

One exception to "stay off 5432": **the test suite runs against the host postgres.**
`src/test/resources/application.properties` sets `jdbc:postgresql://localhost/quarkus_test` with
`quarkus.liquibase.clean-at-start=true`, so `./mvnw test` needs a postgres on 5432 and wipes `quarkus_test` on
every run. It never touches the `quarkus` database. CI mirrors this with a `postgres` service container
(`.github/workflows/maven.yml`), which is also why the suite does not use dev services for the datasource.

`quarkus:dev` does not work with the checked-in Maven wrapper (wrapper is 3.8.4, Quarkus 3.33's dev goal
needs ≥ 3.9.0), so the packaged jar is the only way to run this backend locally.

Then:

```bash
curl -s localhost:8080/q/openapi                              # YAML; add -H "Accept: application/json"
curl -s -X POST localhost:8180/realms/quarkus/protocol/openid-connect/token \
  -d "client_id=backend-service&client_secret=secret&grant_type=password&username=alice&password=alice"
```

## Web

```bash
cd frontend-nextjs
cp .env.development .env.local   # the local-stack values; .env.example is for deployments
NEXTAUTH_URL=http://localhost:3000 pnpm build
pnpm start                       # http://localhost:3000
```

`.env.development` is committed and holds the local realm's values (`BACKEND_BASE_URL`, the issuer, the
`backend-service` client and its realm secret). **Do not start from `.env.example` for the local stack** — it
points at `auth.example.org` and `api.example.org`, and only the variables you repeat on the command line get
overridden, so sign-in silently fails against the local realm.

`BACKEND_BASE_URL` is read from the environment, never from `next.config.js`, and it is **inlined into the
browser bundle at build time** — the app calls the API from the browser. Changing the API address for a
deployment therefore means rebuilding, not restarting. Routing those calls through Next instead is an open
question in the spec and is not decided here. Since 2026-11-23 a build that has no `BACKEND_BASE_URL` fails
with a message instead of baking `undefined/user/item/...` into the bundle.

`pnpm build` needs `KEYCLOAK_ISSUER`, `KEYCLOAK_CLIENT_ID`, `KEYCLOAK_CLIENT_SECRET` and `NEXTAUTH_SECRET`
present, because collecting page data imports `pages/api/auth/[...nextauth].ts`, which throws without
them. An image build must pass them in even though they are runtime values. `next build` also does **not** read
`.env.development` (it loads `.env`, `.env.production` and `.env.local`), which is why `.github/workflows/node.js.yml`
carries them in an `env` block.

## Mobile

`assets/config/config.yaml` already points at this stack (`backendHost: localhost`, `backendPort: 8080`,
`issuer: http://localhost:8180/realms/quarkus`, redirect `com.flutter-auth-test:/oauth-redirect`), so nothing
in the file needs editing. On an Android emulator `localhost` is the emulator itself, so the phone has to be
told where the stack is:

```bash
adb reverse tcp:8080 tcp:8080 && adb reverse tcp:8180 tcp:8180
```

`adb reverse` rather than `10.0.2.2`, because the token's issuer has to match `issuer` above or the backend
rejects it. The compose stack publishes both ports on `127.0.0.1` only, so a physical device on the LAN cannot
reach it either way; use the emulator or a USB `adb reverse`. It does need a device: see *What does not work*.
(`assets/config/config.yaml` is gitignored by line 56 but tracked anyway, so a fresh checkout does have one.)

**Use the toolchain CI uses: Flutter 3.41.9 / Dart 3.11.5**, which `.github/workflows/dart.yml` now pins. Two
reasons this matters out loud: `/usr/local/bin/dart` on this machine is a standalone Dart 2.17.3 that formats
differently, so `$HOME/development/flutter/bin` has to come first in `PATH`; and the analyzer, not the
formatter, is what drifts — the first CI run on this branch asked for `channel: stable`, got Flutter 3.50.1, and
failed with 51 `deprecated_member_use` infos because `package:flutter/material.dart` is deprecated since v3.47.
The same tree analyzes clean on 3.41.9. Upgrading Flutter therefore means doing the `material_ui` migration
first; it is not a side effect of an unrelated PR.

## What does not work

1. **`GET /q/health` answers 404.** There is no `quarkus-smallrye-health` dependency, so the artifact has
   no health endpoint at all. Phase 5 needs one for container healthchecks, and every deployment tool
   will want it.
2. **`isOwner` is always `false` on `GET /api/user/item/{uuid}`.** `ItemDetailDto.isOwner` defaults to
   false and `ItemController.getItem` builds the DTO from the model alone — it never learns who is asking,
   so it cannot answer. Measured: the item's own owner receives `"isOwner": false`. The mobile item screen
   gates the booking form and the booked-dates list on it, so your own item looks like a stranger's. The
   booking endpoints get this right (`ItemBookingModel.copy(isItemOwner = …)`). Belongs with Phase 2's
   read authorization, which gives those endpoints the requester's identity anyway.
3. **Item and community reads are not gated by community membership** (the spec says they are) — and neither
   is the write that matters most. Measured 2026-11-24: `jdoe`, who belongs to no community, booked an item
   owned by `alice` and got **HTTP 201**. Phase 2's authorization table is titled "who may read"; it needs to
   cover booking too, because a stranger reserving your ladder is worse than a stranger seeing it.
4. **A web session dies when the access token expires** (5 minutes in this realm): the header still looks
   signed in while every page renders empty. next-auth is not refreshing. Phase 2c.
5. **Email is not sent.** `quarkus.mailer.mock=true` is not profile-scoped, so `%prod` only logs
   "Sending email …". Phase 4.
6. **Mobile was not run for this baseline.** No Android SDK on this machine (`ANDROID_HOME` unset, no
   `sdk.dir` in `android/local.properties`, no `~/Library/Android`), so no APK build and no emulator; iOS
   has Xcode but no signing team. `flutter test` (156 since plan 2c, 149 before) and `flutter analyze` are green, and the wire
   format the app reads is the one verified below over HTTP. Recorded as *not verified*, per the plan.
7. **The scripted login used for this baseline failed.** Keycloak 26 answered the form-encoded credential
   POST with 400 and the login page again. That is a limitation of the scripted client, not of the app:
   the same realm and client authenticated from a real browser on 2026-11-23 (Phase 0's walk). A human
   pass is still owed: load `/`, sign in, list items, open an item, create an item, book one.
8. **Mobile could not open an item at all — fixed 2026-11-24 (plan 2c).** `Item.availability` was declared
   `String?` and `fromJson` assigned the JSON array to it, while every item response carries `availability` as
   an array — `[]` when the item has no window. The parse died on the assignment; reproduced in a Dart test
   with a literal body it reads `type 'List<Map<String, Object>>' is not a subtype of type 'String?'`, and on a
   body that came through `jsonDecode` the left-hand type is `List<dynamic>`, which is what this entry said
   before. Same failure either way — the wording here names the literal, not the wire. Pre-existing, not from
   Phase 1: the
   pre-Phase-1 artifact sends an array here too. It is now `List<ItemTimeInterval>`, carrying the four wire
   fields verbatim (see *Verified* for the round trip on the artifact). Still not done on mobile: there is no
   availability editor, so a phone can read and preserve a window but cannot set one. Plan 2d.
9. **Mobile could not create or update an item either — fixed 2026-11-24 (plan 2c) for `availability` only;
   see 11 before trusting a mobile save.** Nothing in the app ever
   set `Item.availability`, so `toJson()` sent `"availability": null`, and `ItemRequestDto.availability` is a
   non-null `List`. Measured again on the current artifact on 2026-11-24: null → **400**; `[]` → 200, and the
   `GET` answers `[]`; a four-field window → 200 and stored; **the key omitted → 200 and the windows are
   gone**. That last row is why the edit screen now carries the windows across by hand, and why the app always
   sends a list. The pre-Phase-1 artifact 400s the null request too — and 400s the omission as well, so Phase 1
   inherited this and improved one case. The web was never affected: create sends `[]` and the update echoes
   back what the server sent.
10. **An item with no lending window can be booked for any date — by design, and now measured.** The first
    version of this entry said the behaviour could not be checked because "the seeded realm users expose no
    usable password". That was wrong, and contradicted line 23 of this same file: the realm's users all have a
    password credential and **passwords equal the username**, so `jdoe/jdoe` gets a token in one curl. With a
    second caller, on the packaged artifact: an item with a Mon–Wed window answers a Friday booking with
    **400 `DATES_NOT_IN_INTERVAL`** and a Tuesday booking with **201**; after `availability` is set to `[]` the
    *same* Friday answers **201**. So `checkItemAvailability`'s `availability.isNotEmpty() &&` guard
    (`ItemService.kt:485`) does mean *unrestricted*, and a phone-created item — mobile had no availability editor
    at the time of measuring — is bookable for any date until its owner sets one. That is the product consequence
    of plan 2c, stated in the spec too, and it is the reason plan 2d's editor is worth doing. Both clients have
    an editor as of 2026-12-21; what this entry measures about the *server* is unchanged, and an item with an
    empty list is still unrestricted, by design.
11. **`PATCH /api/user/item/{uuid}` never wrote `available_until`, and the mobile form showed a stored end date
    a day early — both fixed 2026-12-21, after the first version of this entry got it wrong twice.** Fixing
    `availability` made mobile edit succeed for the first time, which exposed two older bugs of the same shape:
    the screen rebuilds the request from its own fields, so (a) `availableUntil` was sent from `_selectedDate`,
    which only the date picker sets, while the *label* fell back to the stored value, and (b)
    `_selectedCommunity` started at 0 and was never seeded from `item.communityUuid`, so an owner in two or more
    communities silently moved the item into their first one. Plan 2d fixed both on the client. **The first
    version of this entry then said the pair was fixed and that "the owner sees their date, edits the name,
    saves, and the date is gone". The client half is true; the outcome was false, in both directions.** Measured
    on the artifact:

    - `PATCH` with a *changed* `availableUntil` answers **200** and the following `GET` answers the **old**
      date; `PATCH` with `availableUntil: null` leaves it set too. The same request body *does* update
      `availability`, so it was never a broken call — `updateItem` assigned eleven columns and this was the
      twelfth (`ItemService.kt:98-109`). `insertItem` writes it, which is why the 2026-12-21 measurement above
      is correct and proved nothing about the edit path: it created the item with the date and never re-saved it.
    - The mobile *label* was a day early for every owner east of Greenwich. `DateTime.parse` of the API's UTC
      text keeps it UTC, and `DateFormat` formats that DateTime's own calendar fields, so an item whose owner
      picked 30 December displayed 29 December while the web's date input displayed 30 December. The written
      value was never wrong (`JsonUtil` emits the instant's own offset), which is what kept it invisible: the
      payload was right and the screen was not.

    So "the date is gone" was never this entry's bug — PATCH could not remove what it could not write — while
    "fixed" was written about a field that still did not save. Both readings cost the same to a user: an item
    with an end date set at creation could never be extended or re-opened from either client, and the owner was
    shown a date that was not the one they chose. The server line is one assignment, guarded by two tests that
    assert the **re-read entity** rather than the returned model (`ItemServiceTest`: a dropped assignment still
    shows the new value in the response, because `updateItem` builds it from the instance it just edited); the
    display fix is `.toLocal()` in `Item.fromJson`, guarded by a widget test that reads the fixture through
    `Item.fromJson` — the first version of that test handed itself a hand-built `DateTime`, skipped the parse
    entirely, and stayed green through both bugs. Run the Flutter suite with `TZ=Europe/Berlin`; on a UTC runner
    the two clients agree by accident, which is the blind spot, not the norm.
12. **A lending window set that the server dislikes is accepted with HTTP 200 and then silently
    disappears.** `TimeIntervalModel.parseJsonString` wraps the whole parse *and* the interval validation in
    `catch (e: Exception) { println(...); emptyList() }` (`TimeIntervalModel.kt:46-56`), so an item whose stored
    windows fail `areTimeIntervalModelsValid` answers `"availability": []` forever after. Measured on the artifact:
    a zero-length window (`Tue 10:00–10:00`), two windows whose endpoints *touch* (`Mon 09–12` + `Mon 12–17`), an
    exact duplicate, or a nested pair all return **200 on write**, and the following `GET` answers `[]` — after
    which a Saturday booking is **accepted**, because no window means no restriction. The owner believes they have
    restricted the item; the item is in fact bookable any date, and nothing in the response says so. Two
    neighbouring shapes are *also* accepted and kept but can never match a booking — `startDayOfWeek >
    endDayOfWeek`, and a same-day window whose end time precedes its start — so the item becomes unbookable with no
    explanation. Fixing this belongs with plan 2b: reject an invalid set on write with a 400 that says which window
    is at fault, rather than emptying it on read. **The server still behaves exactly as described above: nothing
    about the 200-then-empty has been fixed.** What changed on 2026-12-21 is client-side — both editors refuse
    these shapes before the request goes out, in `frontend-nextjs/app/lib/availability.ts` and
    `frontend_flutter/lib/model/availability_rules.dart`, one rule set written twice. Their test files carry the
    same 23-row table — 14 measured rows, 3 derived from them, 4 client guards for shapes the server was never
    probed with, and 2 that pin the order of the checks (a reorder survives all the verdict rows). The two tables
    are diffed by `docs/scripts/compare_availability_tables.py`, not by eye. — asserting whole rejections including the row number, and the two tables were diffed
    mechanically rather than by eye. A runbook row that used to end "…and then the item is bookable any day" now
    ends "…and the owner is told which window to fix", for anybody using these two clients. Anyone at the API
    directly is still in the old world, which is the point of item 12's title surviving this plan.

    Two notes on what plan 2d changed in `CustomPicker`, one of them a correction to its own commit message. It
    now renders nothing rather than throwing on an empty value list or a seed index outside it
    (`DropdownButton(value: _values[_selectedIndex])` was unconditional, which is a `RangeError` on an empty
    list). **That crash was latent, not live**: `item_edit_screen.dart` only builds the community picker
    `if (_communityPage?.content.isNotEmpty == true)`, so the `?? List.empty()` next to it was dead code and no
    owner ever saw the throw — plan 2d's brief asserted otherwise, and plan 2d's commit message for the widget
    repeated it. What was genuinely missing, and what the seed parameter is for, is that `CustomPicker` could not
    display a value it was handed at all: it started on index 0 and dropped the `key` it was constructed with, so
    an editor that seeds rows from an item showed the wrong day until the owner re-picked it. The empty-list
    behaviour is now defensive coverage with a test, not a bug fixed.
13. **Nothing checks that the person booking an item is in the item's community — measured 2026-12-21, found by
    chance while measuring `availableUntil`.** `alice` created a community and an item in it; `jdoe`, whose
    `GET /api/user/community/my` answers `content: []` — he is in no community at all — read that item with
    `GET /api/user/item/{uuid}` (**200**) and booked it with `POST /api/user/item/{uuid}/booking` (**201**). The
    spec's baseline is that item visibility starts at community membership, so either the check is missing from
    both endpoints or the baseline was never implemented. Pre-existing, and untouched here: plan 2d's one
    `src/main` change is the `available_until` assignment above and nothing about membership — but it is an
    authorisation fact about a pilot in which strangers lend each other
    things, so it belongs here before the pilot rather than discovered during it. It needs its own probe (is
    membership checked on `PATCH`, on cancel, on the image endpoints?), which is not a side effect someone should
    get from another plan.
14. **`mvn test` intermittently deadlocks in `ItemControllerTest.afterEach` — reproduced 2026-12-21, and not
    caused by anything in this branch.** `ERROR: deadlock detected … while deleting tuple in relation "user"`.
    Every `@AfterEach` calls `entityUtil.deleteAllData()`, which issues full-table `delete from …` statements, and
    two Quarkus test instances' cleanups can deadlock against each other in the same database. Observed four times
    in one working session, three times with `ps aux | grep surefire` returning **no processes** — so the obvious
    explanation (a previous run still shutting down) is *wrong*; this entry asserted it when first written, and
    the counter-evidence is the point. What is known: it is nondeterministic, it is not an assertion failure, and
    it is **not always fatal** — one run logged the same deadlock, counted `Tests run: 151, Failures: 0, Errors: 0`
    and finished `BUILD SUCCESS`, because the throw happened inside a `finally`-style path after the test had
    already been tallied. So a run can be green over it and a run can be red over it, which is worse than a
    reliable failure. Nothing here changes it: it appeared equally on `feature/complete-booking-logic` with no
    changes on top. Reducing it is a CI concern for Phase 5 (a database per run, or scoped cleanup instead of
    full-table deletes); meanwhile, do not read a single green `mvn test` as proof of anything and do not chase the
    deadlock as if it were a defect in whatever you just wrote.
15. **A lending window's offset is thrown away by the backend.** Sent
    `{"startTimeAt":"08:30+01:00","endTimeAt":"12:00+01:00"}`, the artifact answers
    `{"startTimeAt":"08:30Z","endTimeAt":"12:00Z"}` — `TimeIntervalModel` keeps `startTimeAtInMinute` and
    `DateTimeUtils` re-emits in UTC, so "half past eight in Berlin" is stored as "half past eight UTC" and
    shifts by the offset on every read. Pre-existing and server-side; the client passes the text through
    unchanged, which cannot rescue a value the server has already normalised. Belongs in plan 2b's backend list.

## Verified

2026-11-23, this machine, against the packaged artifacts (not dev mode, not test scope).

Stack: `docker compose -f docker/compose.dev.yml up -d` → keycloak + postgres up; Keycloak log:
`Realm 'quarkus' imported`; `GET /realms/quarkus/.well-known/openid-configuration` resolves with
`"issuer":"http://localhost:8180/realms/quarkus"`.

Backend: `started in 2.248s`, `Profile prod activated`, Liquibase created `public.databasechangelog` and
applied `changelog-1.0/2.0/3.0/3.1.sql` against the 5433 database. `GET /q/openapi` 200.
`POST …/token` as alice → access token.

The point of Task 6, measured on the artifact:

| Request | Answer |
|---|---|
| `GET /api/user/community/?pageNumber=0&pageSize=5` | `isFirstPage: true`, `isLastPage: true` (previously `firstPage`/`lastPage`) |
| `GET /api/user/community/{uuid}` | `isAdmin: true`, `isMember: true` |
| `POST /api/user/item/` with `"isActive": true` → `GET /api/user/item/{uuid}` | `isActive: true` — the **request** direction works, which no test could show before |
| same answer, other fields | `requiresApproval: true`, `availability: []`, `isOwner: false` (see defect 2) |

Web: `pnpm build` compiled and printed 17 routes; `pnpm start` served `/` 200 and its server render called
`/api/user/community` and `/api/user/item/my` against the backend. The built client bundle contains the
inlined backend address (18 chunks) and reads `isActive` (4 chunks), so the browser sends and expects the
same names as the artifact. `/en/about`, `/en/contact` render their content; the pages that require a
session render the logged-out shell, which is correct for an unauthenticated walk.

Mobile: `flutter test` 149 passed, `flutter analyze` clean. Runtime: not verified, reason in *What does
not work* 6.

Re-verified on 2026-11-23 after the review round, all on the packaged artifacts:

- `java -jar target/quarkus-app/quarkus-run.jar` with **no** datasource environment boots and writes to the
  5433 database (`select count(*) … = 1`) and not to 5432 (`= 0`), whose `databasechangelog` is unchanged.
- The availability probes behind defects 8 and 9, including the same requests against the **pre-Phase-1**
  artifact built in a throwaway worktree at `0d9aea6`: that one answers `admin`/`member`/`active`/`owner` and
  returns 400 for both an omitted and a null `availability`. That comparison is what separates what Phase 1
  changed from what it inherited.
- `docker port` reports `127.0.0.1:5433` and `127.0.0.1:8180` after `--force-recreate`, and OIDC discovery and
  `psql -h 127.0.0.1 -p 5433` still work.
- `pnpm build` without `BACKEND_BASE_URL` exits 1 with the config's message; with the CI-shaped environment it
  exits 0 and puts the address in 9 client chunks; `pnpm dev` on `.env.development` alone serves
  `/en/about` 200.
- Backend suite after the datasource change: 149 tests, 0 skipped.

### 2026-11-24, plan 2c: the availability shape, against the shipping artifact

Packaged jar of this tree (backend source is unchanged since Phase 1 verified it — the commits on top are docs),
compose stack, `Profile prod activated` with no datasource environment, token as alice. The bodies are exactly
what the Flutter model now serializes; the item lives in a fresh community.

| Request | Answer |
|---|---|
| `POST /api/user/item/` with `"availability": []` | 200, and the `GET` answers `"availability": []` |
| `PATCH` with `[{"startDayOfWeek":1,"endDayOfWeek":3,"startTimeAt":"09:00Z","endTimeAt":"17:00Z"}]` | 200, and the `GET` answers the same four keys with the day numbers unchanged |
| `PATCH` with the artifact's own answer echoed back | 200, unchanged — this is what makes a verbatim pass-through safe rather than lucky |
| `PATCH` with the `availability` key **omitted** | 200 — and the window is **gone**, the `GET` answers `[]` |
| `PATCH` with `"availability": null` | **400** — what the mobile app sent before the fix |
| `POST /api/user/item/{uuid}/booking` by the item's owner | 400 `Can not book owned item`, before any date or interval check |

Mobile suite with the new model: `flutter test` **156 passed** (149 before), `flutter analyze` clean,
`dart format --set-exit-if-changed` clean. Still no runtime verification — see *What does not work* 6.

### 2026-11-24, second pass: two users, unknown keys, and an offset

Same jar, same stack. This one exists because a reviewer pointed out that the first pass had excused itself
out of the booking measurement on a false premise.

| Request (as `jdoe`, in no community, item owned by `alice`) | Answer |
|---|---|
| `POST …/booking` Friday, item window Mon–Wed | **400** `DATES_NOT_IN_INTERVAL` |
| `POST …/booking` Tuesday, item window Mon–Wed | **201** |
| `PATCH availability: []`, then the same Friday booking | **201** — no window means no interval restriction |
| `PATCH` an interval carrying a 5th key `"tz":"Europe/Berlin"` | **200**, and the `GET` comes back **without** `tz` |
| `PATCH` a window with `08:30+01:00` / `12:00+01:00` | `GET` answers `08:30Z` / `12:00Z` |

Two of those rows corrected things written down earlier. Unknown keys are **not** rejected with 400 — Quarkus
ignores unknown properties, and the 400 recorded on 2026-11-23 came from a body that omitted the four non-null
fields rather than from the unknown ones; that claim had reached the spec, the Flutter model's comment, and
`frontend-nextjs/app/models/item.ts`, and all three now say what was measured instead. And the offset row is a
backend defect nobody had noticed.

### 2026-11-25, plan 2d pre-flight: what the artifact accepts as a lending window

Packaged jar, compose stack, token as `alice`, bookings as `jdoe`. Every row is a `POST /api/user/item/` with the
windows in the left column, read back with `GET`, then a booking attempted. This is the contract plan 2d's editor
is written against.

| Windows sent | Write | `GET` answers | Saturday booking |
|---|---|---|---|
| `Mon–Wed 09:00–17:00` | 200 | the same four fields, verbatim | 400 `DATES_NOT_IN_INTERVAL` |
| `Tue 10:00–12:00` | 200 | verbatim | 400 |
| `Mon 09:00–12:00` + `Thu 14:00–18:00` | 200 | verbatim, order preserved | 400 |
| `Mon–Sun 00:00–23:59` (whole week) | 200 | verbatim | **201** — correctly, it covers Saturday |
| `Mon 23:59 → Tue 00:01` | 200 | verbatim | 400 |
| `Tue 10:00–10:00` (zero length) | 200 | **`[]`** | **201 — unrestricted** |
| `Mon 09–12` + `Mon 12–17` (touching) | 200 | **`[]`** | **201 — unrestricted** |
| the same window twice | 200 | **`[]`** | **201 — unrestricted** |
| `Mon–Wed 09–17` nested in `Mon–Thu 08–18` | 200 | **`[]`** | **201 — unrestricted** |
| whole week + any second window | 200 | **`[]`** | **201 — unrestricted** |
| `Mon 09–12` + `Mon 12:01–17` (one-minute gap) | 200 | verbatim | 400 |
| `Mon–Wed 09–12` + `Wed 13–17` (days touch, times apart) | 200 | verbatim | 400 |
| `Fri 09–17 → Mon` (`startDayOfWeek` > `endDayOfWeek`) | 200 | verbatim | 400, and **so is every other day** — the window can never match |
| `Tue 12:00–10:00` (same day, backwards clock) | 200 | verbatim | 400, and nothing else matches either |

Also measured here, and the reason **that** day neither client could restrict anything: `availability` appeared in
the web app twice — the type in `app/models/item.ts` and `availability: itemData.availability` in
`ownedItem.tsx:249` — and nowhere else, and `startDayOfWeek` appeared in **no** `.tsx` file in either client. There
was no availability editor on the web or on mobile, so the only way an owner had ever set a window was by PUTting
JSON at the API, as this table does. The spec's line that "the owner sets or changes the window on the web" was
never true *before* plan 2d; both clients have an editor since 2026-12-21, and what follows is the contract those
editors were written against rather than a description of what an owner can do.

Bookings confirm the read side: a booking is allowed only when **one** window contains both its endpoints
(`containsDates`, `TimeIntervalModel.kt:106`), so a Tue→Thu request against a `Mon–Wed` window is refused even
though three of its days are inside, and `availableUntil` is checked before the windows, since a Friday past the
date answers `DATE_EXCEEDS_AVAILABLE_UNTIL` rather than `DATES_NOT_IN_INTERVAL`.

The client-side rule set both editors now use was written from this table and then run back over it: 17 of 17 rows
predicted, including the two shapes the server keeps but can never match. `TimeIntervalModel.contains` has no
wrap-around (`dayOfWeek >= start && <= end`), which is why `Fri → Mon` matches nothing, and its comparisons are
inclusive at both ends, which is why windows that merely touch are invalid.

### 2026-12-21, plan 2d: what "available until" actually enforces

Packaged jar (the same `target/quarkus-app/quarkus-run.jar` as the 2026-11-25 table; `src/main` has not changed
since `d50e638`, 2026-11-23), compose stack, token as `alice`, bookings as `jdoe`. This was the last thing plan 2d
had to measure rather than assume: both clients now write the owner's picked day as an instant, and the field is
labelled "Available until" / "Verfügbar bis", which a person reads as including that day.

Item created with `availability: []` (so only the `availableUntil` check can refuse anything) and
`availableUntil` = **local midnight of 30 December**, from each client's own wire form:

| Sent | Answered |
|---|---|
| `2026-12-30T00:00:00+01:00` — what `JsonUtil.parseDateTime` writes (Flutter) | `2026-12-29T23:00:00Z` |
| `2026-12-29T23:00:00.000Z` — what `dayInputToInstant` writes (web, CET) | `2026-12-29T23:00:00Z` |

The same picked day means the same instant on both clients, which is the convention plan 2d chose and is now
measured rather than asserted. Bookings as `jdoe`, starting three days earlier:

| Booking `endAt` | Result |
|---|---|
| `2026-12-29T23:00:00.000Z` — local midnight **on** 30 December, i.e. what either client sends when the borrower picks 30 December as the end date | **201** |
| `2026-12-30T22:59:00.000Z` — 23:59 on 30 December | 400 `DATE_EXCEEDS_AVAILABLE_UNTIL` |
| `2026-12-30T23:00:00.000Z` — local midnight on 31 December | 400 `DATE_EXCEEDS_AVAILABLE_UNTIL` |

`checkItemAvailability` is `endAt > availableUntil` (`ItemService.kt:481`), so the comparison is inclusive at the
stored instant. **Verdict: the label is honest, and nothing in 2d needs a day of fudge.** An owner who picks
30 December and a borrower who picks 30 December agree, because both write that day's *first* minute and the check
admits equality — the picked day is still reachable.

What that rests on, and worth knowing before anyone "improves" one side: the day is reachable **because both ends
use midnight**. A booking that ends at 23:59 on the picked day is refused, so "until 30 December" does not mean
"bookable through the end of the 30th" — an end date is end-exclusive at the start of its day on both clients
(already true of bookings before 2d: `booking_service.dart` sends the picked `DateTime`, which a date picker hands
back at midnight). Change either field to end-of-day without the other and every owner loses a day without seeing
it. Whether an end date *should* mean the end of that day is a product question for 2b, not a 2d edit.

**Fixed by the review pass the same day, and it is worth recording which of the two readings was wrong when.**
`updateItem` now assigns `item.availableUntil = itemModel.availableUntil` (`ItemService.kt:107`), and
`ItemServiceTest` gained `when updating an item's available-until, then the new date is persisted` and
`when clearing an item's available-until, then the cleared date is persisted`. Both assert the **re-read
entity**, not the returned model: `updateItem` builds its response from the in-memory instance it has just
edited, so a dropped assignment still answers the new value and the response is not evidence. This was not
re-measured on a running artifact — the tests are the measurement, and they run against the real database. The
mobile display fix is `Item.fromJson`'s `.toLocal()`, which is what makes the label, the date picker's starting
day and the web's date input agree on the owner's day.
