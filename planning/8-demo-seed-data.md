# Demo seed data

## At a glance

The app gets 7 demo users when it boots in `dev`. Each user name says who the user is or what the user maintains.
One data model holds all of it: a family van, a house, a cottage, a boat, a camper van, a motorcycle, an office and
an aircraft.

- 7 new users
- 12 logbooks
- 89 txs: the owner wrote 75, and a provider wrote 14
- 7 txs in USD, and 5 `fund` txs
- All 11 traits are in use, and 6 of the 7 global tags. No demo logbook is a truck
- No migration and no schema change

| # | Sign in with `?user=` | Maintains                                             | Logbooks | Txs | What the user shows                                          |
|---|-----------------------|-------------------------------------------------------|----------|-----|--------------------------------------------------------------|
| 1 | `first-logbook`       | Nothing yet                                           | 0        | 0   | The empty account, for a live "create your first logbook"    |
| 2 | `family-man`          | A van, a house and a home office                      | 3        | 14  | Each example of the docs, as a real row                      |
| 3 | `retired`             | A cottage, a boat and its trailer                     | 3        | 12  | Seasonal work, a purchase in USD, a sale as `fund`           |
| 4 | `vanlife`             | A van, converted to live in and driven across America | 2        | 12  | A year on the road in USD, and a shop record the owner fixed |
| 5 | `biker`               | One motorcycle                                        | 1        | 8   | The smallest useful account                                  |
| 6 | `home-office`         | Work devices                                          | 1        | 9   | Apple and Best Buy records: receipts, warranties, a refund   |
| 7 | `pilot`               | Two aircraft                                          | 2        | 34  | The hero. The strictest kind of logbook, on the same model   |

```mermaid
flowchart LR
    seed(["Demo seed<br/>7 users, 12 logbooks, 89 txs"])

    seed --> u1["first-logbook"]
    seed --> u2["family-man"]
    seed --> u3["retired"]
    seed --> u4["vanlife"]
    seed --> u5["biker"]
    seed --> u6["home-office"]
    seed --> u7["pilot"]:::hero

    u1 --> e1["no logbook yet"]

    u2 --> a1["Toyota Sienna, 5 txs"]
    u2 --> a2["House, 6 txs"]
    u2 --> a3["Home office, 3 txs"]

    u3 --> b1["Lake cottage, 5 txs"]
    u3 --> b2["Fishing boat, 5 txs"]
    u3 --> b3["Boat trailer, 2 txs"]

    u4 --> c1["Ford Transit van, 6 txs"]
    u4 --> c2["Van living space, 6 txs"]

    u5 --> d1["Honda CB500X, 8 txs"]

    u6 --> f1["Home office, 9 txs"]

    u7 --> g1["Cessna 172 trainer, 28 txs"]:::hero
    u7 --> g2["Piper Archer tourer, 6 txs"]

    classDef hero stroke-width:3px
```

Example data, one or two txs for each user:

| User          | Logbook             | Tx                               | Written by | Amount        | Traits and `meta`                                     |
|---------------|---------------------|----------------------------------|------------|---------------|-------------------------------------------------------|
| `family-man`  | Toyota Sienna       | Oil change, 11 days ago          | `mr_lube`  | 89.99 CAD     | `oil_change`, `engine_air_filter`, `odometer` 85,000  |
| `family-man`  | House               | New furnace                      | `manual`   | 5,400.00 CAD  | `receipt`, `warranty` 120 months                      |
| `retired`     | Fishing boat        | Propeller, bought in the US      | `manual`   | 189.00 USD    | `receipt`                                             |
| `vanlife`     | Ford Transit van    | Two front tires in Utah          | `manual`   | 438.00 USD    | `tire_purchase` 235/65R16C x 2, `receipt`, `odometer` |
| `vanlife`     | Van living space    | Solar panels and lithium battery | `manual`   | 4,200.00 CAD  | `receipt`, `warranty` 60 months                       |
| `biker`       | Honda CB500X        | Stock exhaust sold               | `manual`   | fund 180.00   | none                                                  |
| `home-office` | Home office         | Refund for the keyboard          | `best_buy` | fund 189.99   | `receipt`                                             |
| `pilot`       | Cessna 172 trainer  | 100-hour inspection, 9 days ago  | `manual`   | 2,140.00 CAD  | `receipt`, `next_service`, `meta.tach_hours` 4312.6   |
| `pilot`       | Piper Archer tourer | Engine overhaul at 2,000 hours   | `manual`   | 46,800.00 CAD | `receipt`, `warranty` 24 months                       |

## The steps in short

1. Write this plan before any code, and tick off each step as it lands.
2. Add 7 demo users. Each name says who the user is or what the user maintains, and it is also the dev login name.
3. Keep two base users. `first-logbook` is empty, and `family-man` holds the examples of the docs.
4. Make `pilot` the hero. The law requires maintenance records for an aircraft, and ours holds them with no new feature.
5. Write the seed data as typed Kotlin, so a wrong trait or amount is a compile error or a failed test.
6. Run the seeder at each boot, after Flyway, when `database.demo_seed_enabled` is on.
7. Turn the key on in `dev` only. `staging` and `prod` refuse to start with it on.
8. Seed a demo user only when that user does not exist. The seeder never changes or deletes a row.
9. Put every SQL statement of the seeder in `DemoSeed.sq`. Kotlin code writes no SQL.
10. Give each row its own `created_at`, so no logbook looks as if someone made it a minute ago.
11. Compute each date from the seed day, so the newest txs are recent and the seasonal txs are in season.
12. Compute each odometer and tach reading from its date, so a reading never goes down.
13. Pin the IDs that the OpenAPI examples show, so "Try it out" in Swagger UI returns a real row.
14. Add `mise run app_db_demo_reset`, which removes the demo users so that the next boot seeds them again.
15. Test the cast with no database, and the seeder on Postgres.
16. Write `docs/demo-users.md` with the cast and the demo walk-through.

## Scope

In this plan:

- The config key `database.demo_seed_enabled` and its guard
- The cast of 7 users in Kotlin, the seeder and its `.sq` file
- The call of the seeder at boot
- The task `app_db_demo_reset`
- The tests, `docs/demo-users.md`, and the example user of `dev-login.yaml`

Not in this plan:

- A migration or a schema change. The seed uses the tables as they are.
- A new trait such as `engine_hours`. A trait key is stable for ever (`planning/0-erd-plan.md`), so a new one is a
  product decision. The aircraft hours go in `meta`.
- A global tag `Aircraft`. `pilot` has its own tag with that name.
- A seed in `staging`. No login works there until the Google login exists (`planning/99-future-plans.md`, item 8).
- A Hurl test of the seed data. `test_hurl` runs against the dev database, and a developer can change the demo
  rows there. A Kotlin test on a new Postgres container checks the same reads.

## Status

- [x] 0. Write this plan
- [x] 1. The config key and its guard
- [x] 2. The seeder, with `first-logbook` and `family-man`
- [x] 3. `retired`, `vanlife`, `biker` and `home-office`
- [x] 4. `pilot`
- [x] 5. `app_db_demo_reset` and the docs
- [x] 6. Result section, after `mise run test_everything` passes

## Design

### The demo users

One name is in every field of a user, so a presenter remembers one word.

| Field             | Value for `pilot`         | Why                                                           |
|-------------------|---------------------------|---------------------------------------------------------------|
| Dev login name    | `pilot`                   | `POST /dev/login?user=pilot`                                  |
| `google_subject`  | `demo:pilot`              | As `system:seed`: no Google login or dev login makes it       |
| `email`           | `pilot@demo.logbook.test` | A dev user has `@dev.logbook.test`. RFC 2606 reserves `.test` |
| `display_name`    | `Pilot`                   | The name in title case                                        |
| `public_url_slug` | `pilot`                   | It fits the slug rules of `planning/1-planning-api.md`        |

- A demo user gets a normal `users.id` from the identity sequence, 1000 or more. The seed fixes no ID, so it cannot
  collide with the sequence.
- Dev login looks for `demo:<name>` first, then for `dev:<name>`. It is one more line in `DevLogin.kt`.
- A developer can have a hand-made dev user with one of the 7 names. That user keeps its `dev:` subject and its
  data, and the seeder does not touch it. Dev login then signs in as the demo user.
- Privacy note: no row describes a real person. No row has a VIN, a licence plate, an aircraft registration mark or
  a street address.

### When the seed runs

```mermaid
flowchart TD
    boot(["App boot"]) --> migrate["Flyway migrate"]
    migrate --> enabled{"Is database.demo_seed_enabled on?"}
    enabled -- "no: test, staging, prod" --> serve(["Serve requests"])
    enabled -- "yes: dev" --> each["For each of the 7 demo users"]
    each --> exists{"Does the user row exist?"}
    exists -- "yes" --> keep["Change nothing"]
    exists -- "no" --> write["Insert the user, logbooks, tags and txs<br/>in one transaction"]
    keep --> serve
    write --> serve
```

- The seeder checks each demo user by `google_subject`. It does not check for an empty database. `test_hurl` leaves
  its `hurl-...` users in the dev database, so that database is never empty after the first run.
- The check and the insert are one statement: `INSERT ... ON CONFLICT (google_subject) DO NOTHING RETURNING id`. No
  row comes back when the user exists. Two app instances that boot at the same moment then cannot both seed a user.
- Each user is one transaction. A failure stops the boot, so a developer sees a broken seed at once.
- A change to the cast in the code does not reach a database that has the demo users. A tx that a presenter edits
  or deletes stays that way. `mise run app_db_demo_reset` removes the demo users, and the next boot seeds them again.
- After a reset, an old session cookie points at a deleted user. The presenter signs in again.

### Config

- `application.toml`: `demo_seed_enabled = "${APP_DB_DEMO_SEED:-false}"` in `[database]`.
- `application-dev.toml`: the same key with the default `true`.
- `AppConfig.load` refuses the key in `staging` and `prod`, as it does for `APP_AUTH_DEV_LOGIN`.
- `test` leaves the key off. The Kotlin tests and the e2e boot of `test` then have no demo rows, unless a test turns
  the key on.
- `gradle/run-env.allowlist` gets `APP_DB_DEMO_SEED`, or `EnvAllowlistTest` fails.

### The seed code

A new slice, `slices/demo`:

- `DemoCast.kt` holds the data. A tx is built from the types that the API uses: `Money`, `TxProviders`, and a
  `TraitBag` made with `with(OilChange, OilChangeData("0W-20", true))`.
- `DemoSeed.kt` has `seedDemoData(database, seedDay)`. It writes the cast and logs one line for each user it creates.
- `DemoSeed.sq` has the inserts. The seeder puts a tag on a logbook with the query `tag` of `Tags.sq`.
- `Application.module` calls `seedDemoData` after `configureDatabase`, when the key is on.

The seeder does not use `LogbookRepository.create` or `TxRepository.create`. A repository cannot set `created_at`,
a pinned `public_id`, or an origin provider that differs from the provider. Without `created_at`, each of the 89 txs
and 12 logbooks shows the time of the boot.

### Dates and readings

The seed day is the day that the seeder runs, in `America/Toronto`. Each date comes from it by one of two rules:

- A recent tx is a number of days before the seed day: the oil change of `family-man` is 11 days before.
- A seasonal tx is the most recent date in its month before the seed day: "last November" for winter tires,
  "last October" for the winter work on a boat. Older seasons are whole years before that.

With these rules, a seed in July gives a recent oil change, and no winter tire change in June.

- A seed day of 2026-12-12 gives the oil change the date of the docs, `2026-12-01T20:30:00Z`.
- A seasonal tx and its follow-up, such as "1 week later", move as one group. The whole group is before the seed
  day.
- No `occurred_at` is after the moment of the seed. A `next_service.date` and the end of a warranty can be.
- `created_at` is 2 hours after `occurred_at`, or 5 minutes for the two Mr. Lube txs. It is never after the moment of
  the seed.
- An odometer or tach reading comes from its date: one anchor reading for the logbook, and a fixed rate for each
  day. A recent tx and a seasonal tx can change order from one seed day to the next, and the readings still go up.
- `DemoCastTest` passes the moment of the seed itself, so the test does not depend on the clock.

### IDs from the OpenAPI examples

The spec and `planning/1-planning-api.md` use three example IDs. The seed gives them to rows of `family-man`:

| ID                  | Row                                                       |
|---------------------|-----------------------------------------------------------|
| `lb_3ZK8M1QW7T4HC`  | The logbook "Toyota Sienna"                               |
| `tx_7Q2M9X4K1B8ZP`  | The Mr. Lube oil change: `ML-44812`, 89.99 CAD, 85,000 km |
| `tag_3ZK8M1QW7T4HC` | The tag "Family van"                                      |

- The example user of `dev-login.yaml` changes from `andy` to `family-man`.
- In Swagger UI, a presenter runs `devLogin` and then `getTx` with the example values, and gets the oil change of
  the docs.
- Every other row gets its `public_id` from the seeder: 64 random bits, which is what `random_public_id()` makes.

### Provider records

- 14 txs have an origin provider that is not `manual`: 5 from `best_buy`, 4 from `apple`, 3 from `toyota_dealership`
  and 2 from `mr_lube`. The API cannot write such a tx until kiosk sessions exist (`planning/99-future-plans.md`,
  item 23), so the seed is the only way to show one.
- A provider tx has an `external_id`, and it holds only the traits of its provider in `TxProviders`.
- One `mr_lube` tx of `vanlife` has `provided_by: manual` and `original_provided_by: mr_lube`. It shows what
  an edit by the owner does.
- Note for the demo: Mr. Lube, Toyota, Apple and Best Buy are example providers. An investor can read a record
  "written by Mr. Lube" as a signed partner, so the presenter says that they are examples.

### Tests

`DemoCastTest`, with no database, builds the cast for each seed day of one year and checks:

- The counts: 7 users, 12 logbooks, 89 txs.
- Each user name fits the dev login pattern and the slug rules.
- Each tx passes the rules of a create: `Money`, the title and body lengths, the `meta` limits, and
  `TraitBag.parseRequest` with its origin provider.
- A provider tx has an `external_id` that is unique for its logbook and origin provider.
- `created_at` is not before `occurred_at`, and neither is after the seed day.
- The readings of a logbook never go down.
- A user with logbooks has exactly one default logbook.
- Each trait of `AllTraits` and each provider of `TxProviders.all` is in one tx or more.

`DemoSeedTest`, on Postgres:

- A first run inserts the rows. A second run inserts none and leaves each `updated_at` as it was.
- A demo user that exists before the run keeps its rows, and the seeder adds the other 6.
- Dev login as `pilot` gives the demo user, also when a `dev:pilot` user exists.
- No own tag has the name of a global tag.
- Through the API, as `family-man`: `GET /v1/txs/tx_7Q2M9X4K1B8ZP` has the fields of the OpenAPI example.
- As `pilot`: the tx list of the Cessna has 25 items and `has_more: true`.
- As `biker`: `GET /v1/txs/tx_7Q2M9X4K1B8ZP` is 404.

Also:

- `DemoSeedGuardTest` checks `APP_DB_DEMO_SEED`: on in `dev`, off in `test`, refused in `staging` and `prod`.
- `ApplicationIntegrationTest` boots `module` with the key on and finds the 7 users.

## The cast

"Last May" is the seasonal rule of "Dates and readings". An amount is in CAD unless the row says USD.

### 1. `first-logbook`

No logbook, no tag and no tx. The user signed up 2 days before the seed day.

### 2. `family-man`

The family of `docs/application-purpose.md`, with the txs of "Seed examples" in `planning/0-erd-plan.md`.

| Logbook                 | Tags                    | Txs |
|-------------------------|-------------------------|-----|
| Toyota Sienna (default) | `Car`, own `Family van` | 5   |
| House                   | `House`                 | 6   |
| Home office             | own `Office`            | 3   |

| Logbook       | When          | Title                                   | Written by          | Amount      | Traits and `meta`                                                 |
|---------------|---------------|-----------------------------------------|---------------------|-------------|-------------------------------------------------------------------|
| Toyota Sienna | 8 months ago  | Transmission fluid change               | `toyota_dealership` | 289.00      | `transmission_fluid_change` WS, `odometer`, `receipt`             |
| Toyota Sienna | Last November | Winter tires purchased                  | `toyota_dealership` | 1,180.00    | `tire_purchase` 235/60R17 x 4, `receipt`, `warranty` 60           |
| Toyota Sienna | 1 week later  | Winter tires installed                  | `toyota_dealership` | 96.00       | `tire_change` winter, `odometer`                                  |
| Toyota Sienna | 11 days ago   | Oil change                              | `mr_lube`           | 89.99       | `oil_change` 0W-20, `engine_air_filter`, `odometer`, `meta.bay` 3 |
| Toyota Sienna | 3 days ago    | Tire pressure check                     | `manual`            | 0.00        | `tire_pressure` 35 psi x 4                                        |
| House         | 3 summers ago | Capacitor replaced on the AC            | `manual`            | 185.00      | none                                                              |
| House         | 2 summers ago | Fan replaced on the AC                  | `manual`            | 420.00      | `receipt`                                                         |
| House         | 18 months ago | Power-vented electric tank water heater | `manual`            | 2,350.00    | `receipt`, `warranty` 96                                          |
| House         | Last October  | New furnace                             | `manual`            | 5,400.00    | `receipt`, `warranty` 120                                         |
| House         | 3 weeks later | Energy rebate for the furnace           | `manual`            | fund 650.00 | none                                                              |
| House         | 5 months ago  | New windows, first and second floor     | `manual`            | 14,800.00   | `receipt`, `warranty` 240                                         |
| Home office   | 14 months ago | Dell UltraSharp monitor                 | `best_buy`          | 649.99      | `receipt`, `warranty` 36                                          |
| Home office   | 9 months ago  | MacBook Air M4, 16 GB                   | `apple`             | 1,499.00    | `receipt`, `warranty` 12                                          |
| Home office   | 2 months ago  | AirPods Pro 3                           | `apple`             | 329.00      | `receipt`, `warranty` 12                                          |

### 3. `retired`

Every tx is `manual`.

| Logbook                | Tags                  | Txs |
|------------------------|-----------------------|-----|
| Lake cottage (default) | `Cottage`             | 5   |
| Fishing boat           | `Boat`                | 5   |
| Boat trailer           | `Boat`, own `Trailer` | 2   |

| Logbook      | When          | Title                          | Amount      | Traits                                     |
|--------------|---------------|--------------------------------|-------------|--------------------------------------------|
| Lake cottage | 30 months ago | Septic tank pumped             | 425.00      | `next_service` with a date in 6 months     |
| Lake cottage | 2 summers ago | Roof shingles replaced         | 9,600.00    | `receipt`, `warranty` 180                  |
| Lake cottage | Last May      | Water system opened            | 0.00        | none                                       |
| Lake cottage | Last May      | Dock sections installed        | 380.00      | none                                       |
| Lake cottage | Last October  | Water system closed for winter | 160.00      | none                                       |
| Fishing boat | Last May      | Outboard oil and filter change | 145.00      | `oil_change` 10W-30                        |
| Fishing boat | Last May      | Water pump impeller replaced   | 210.00      | none                                       |
| Fishing boat | Last July     | Propeller, bought in the US    | 189.00 USD  | `receipt`                                  |
| Fishing boat | Last August   | Old trolling motor sold        | fund 350.00 | none                                       |
| Fishing boat | Last October  | Outboard winterized            | 240.00      | `next_service` with a date in the next May |
| Boat trailer | 2 Mays ago    | Two new trailer tires          | 318.00      | `tire_purchase` ST205/75R14 x 2, `receipt` |
| Boat trailer | Last May      | Wheel bearings repacked        | 165.00      | none                                       |

### 4. `vanlife`

The owner converted a cargo van to live in, and drives it across the United States. The build is in CAD, from
before the trip. Most of the work on the road is in USD.

| Logbook                    | Tags                   | Txs |
|----------------------------|------------------------|-----|
| Ford Transit van (default) | `RV`, own `Camper van` | 6   |
| Van living space           | `RV`, own `Camper van` | 6   |

| Logbook          | When          | Title                                    | Written by               | Amount     | Traits                                                    |
|------------------|---------------|------------------------------------------|--------------------------|------------|-----------------------------------------------------------|
| Ford Transit van | Last January  | Oil change in Arizona                    | `manual`                 | 96.00 USD  | `oil_change` 5W-30, `odometer`                            |
| Ford Transit van | Last March    | Two front tires in Utah                  | `manual`                 | 438.00 USD | `tire_purchase` 235/65R16C x 2, `receipt`, `odometer`     |
| Ford Transit van | Last June     | Engine and cabin air filters in Colorado | `manual`                 | 164.00 USD | `engine_air_filter`, `cabin_air_filter`, `odometer`       |
| Ford Transit van | Last October  | Front brake pads in Maine                | `manual`                 | 389.00 USD | `odometer`, `receipt`, `warranty` 12                      |
| Ford Transit van | 3 weeks ago   | Oil change, `ML-51907`                   | `mr_lube`, then `manual` | 112.00     | `oil_change` 5W-30, `odometer`, `receipt`, `next_service` |
| Ford Transit van | 4 days ago    | Tire pressure check                      | `manual`                 | 0.00       | `tire_pressure`                                           |
| Van living space | 26 months ago | Insulation, floor and wall panels        | `manual`                 | 2,900.00   | `receipt`                                                 |
| Van living space | 25 months ago | Solar panels and lithium battery         | `manual`                 | 4,200.00   | `receipt`, `warranty` 60                                  |
| Van living space | 25 months ago | Cabin heater installed                   | `manual`                 | 1,150.00   | `receipt`, `warranty` 24                                  |
| Van living space | 24 months ago | Roof vent fan installed                  | `manual`                 | 420.00     | `warranty` 24                                             |
| Van living space | Last February | Water pump replaced in California        | `manual`                 | 89.00 USD  | none                                                      |
| Van living space | Last July     | Fridge compressor repaired in Montana    | `manual`                 | 310.00 USD | `receipt`                                                 |

The Mr. Lube oil change is from a stop at home in Canada. The owner corrected its odometer 2 days after the visit.

### 5. `biker`

One logbook, "Honda CB500X", with the tag `Motorcycle`. Every tx is `manual`.

| When           | Title                        | Amount      | Traits                                  |
|----------------|------------------------------|-------------|-----------------------------------------|
| Last April     | New battery                  | 139.00      | `warranty` 24                           |
| Last April     | Oil and filter change        | 96.00       | `oil_change` 10W-40, `odometer`         |
| Last May       | Front and rear tires         | 520.00      | `tire_purchase` x 2, `receipt`          |
| Last July      | Chain and sprockets replaced | 385.00      | `odometer`                              |
| Last August    | Brake fluid flushed          | 120.00      | none                                    |
| Last September | Valve clearance check        | 410.00      | `odometer`, `next_service` at 48,000 km |
| Last October   | Stock exhaust sold           | fund 180.00 | none                                    |
| Last November  | Stored for winter            | 25.00       | none                                    |

### 6. `home-office`

One logbook, "Home office", with the own tag `Work equipment`.

| When          | Title                   | Written by | Amount      | Traits                   |
|---------------|-------------------------|------------|-------------|--------------------------|
| 35 months ago | 27-inch monitor         | `best_buy` | 749.99      | `receipt`, `warranty` 36 |
| 20 months ago | MacBook Pro 14          | `apple`    | 2,899.00    | `receipt`, `warranty` 12 |
| 16 months ago | Standing desk           | `manual`   | 680.00      | `warranty` 60            |
| 16 months ago | Office chair            | `manual`   | 540.00      | `warranty` 120           |
| 10 months ago | Laser printer           | `best_buy` | 329.99      | `receipt`, `warranty` 12 |
| 2 months ago  | Battery replaced        | `apple`    | 249.00      | `receipt`, `warranty` 3  |
| 6 weeks ago   | Mechanical keyboard     | `best_buy` | 189.99      | `receipt`                |
| 5 weeks ago   | Refund for the keyboard | `best_buy` | fund 189.99 | `receipt`                |
| 2 weeks ago   | Printer drum replaced   | `manual`   | 119.00      | none                     |

The monitor is 3 weeks short of 36 months old, so its warranty ends 3 weeks after the seed day.

### 7. `pilot`

The hero. Every tx is `manual`, and each maintenance tx has the tach hours in `meta.tach_hours`. The Cessna flies about
390 hours each year. Its 28 txs cover more than 2 years and fill more than one page of 25.

| Logbook                      | Tags                                 | Txs |
|------------------------------|--------------------------------------|-----|
| Cessna 172 trainer (default) | own `Aircraft`, own `Training fleet` | 28  |
| Piper Archer tourer          | own `Aircraft`                       | 6   |

| Logbook             | Count | Title                                       | Amount for each       | Traits and `meta`                                        |
|---------------------|-------|---------------------------------------------|-----------------------|----------------------------------------------------------|
| Cessna 172 trainer  | 7     | 100-hour inspection                         | 1,950.00 to 2,300.00  | `receipt`, `next_service` with a date, `meta.tach_hours` |
| Cessna 172 trainer  | 3     | Annual inspection                           | 3,400.00 to 3,900.00  | `receipt`, `next_service` with a date, `meta.tach_hours` |
| Cessna 172 trainer  | 10    | Oil and filter change (50 hours)            | 310.00                | `oil_change` 15W-50, `meta.tach_hours`                   |
| Cessna 172 trainer  | 1     | ELT battery replaced                        | 240.00                | `next_service` with a date                               |
| Cessna 172 trainer  | 1     | Transponder and altimeter check (24 months) | 380.00                | `receipt`, `next_service` with a date                    |
| Cessna 172 trainer  | 1     | Compass swing                               | 220.00                | none                                                     |
| Cessna 172 trainer  | 1     | Two new main tires                          | 760.00                | `tire_purchase` 6.00-6 x 2, `receipt`                    |
| Cessna 172 trainer  | 1     | Brake linings replaced                      | 340.00                | none                                                     |
| Cessna 172 trainer  | 1     | Vacuum pump replaced                        | 1,150.00              | `receipt`, `warranty` 12                                 |
| Cessna 172 trainer  | 1     | Wingtip repaired after hangar damage        | 2,800.00              | `receipt`                                                |
| Cessna 172 trainer  | 1     | Insurance payout for the wingtip repair     | fund 2,300.00         | none                                                     |
| Piper Archer tourer | 2     | Annual inspection                           | 2,900.00 and 3,100.00 | `receipt`, `next_service` with a date, `meta.tach_hours` |
| Piper Archer tourer | 2     | Oil and filter change                       | 290.00                | `oil_change` 15W-50                                      |
| Piper Archer tourer | 1     | New battery                                 | 410.00                | `warranty` 24                                            |
| Piper Archer tourer | 1     | Engine overhaul at 2,000 hours              | 46,800.00             | `receipt`, `warranty` 24, `meta.tach_hours`              |

- The Cessna has an inspection each 13 weeks, which is less than 100 tach hours. Each fourth one is the annual
  inspection. The newest inspection is 9 days before the seed day.
- One oil change is about 50 hours before each inspection.
- The traits are car traits, and five of them fit an aircraft: `oil_change`, `tire_purchase`, `receipt`, `warranty`
  and `next_service`.
- Someone who knows aircraft maintenance reads these rows before the first investor demo.

## Demo walk-through

In Swagger UI at `https://backend.logbook.localhost/swagger`. Each step starts with `POST /dev/login?user=<name>`.

1. `first-logbook`: `GET /v1/logbooks` is empty. Create a logbook, and it has `is_default: true`.
2. `family-man`: `GET /v1/txs/tx_7Q2M9X4K1B8ZP` returns the Mr. Lube oil change of the docs.
3. `retired`: the tags `Cottage` and `Boat`, an amount in USD, and a sale as `fund`.
4. `vanlife`: amounts in USD from the road, and the oil change with `provided_by: manual` and
   `original_provided_by: mr_lube`.
5. `biker`: `GET /v1/txs/tx_7Q2M9X4K1B8ZP` is 404. A user cannot see the tx of another user.
6. `home-office`: Apple and Best Buy records with `receipt` and `warranty`, and a refund as `fund`.
7. `pilot`: the Cessna list has `has_more: true`, and `starting_after` gives the second page.

Step 1 changes the demo data. Run `mise run app_db_demo_reset` and start the app again before the next demo.

## The commits

### 0. Plan

- Add this file.

### 1. The config key and its guard

- `DatabaseSettings.demoSeedEnabled`, the key in `application.toml` and `application-dev.toml`, and the check in
  `AppConfig.load`.
- `gradle/run-env.allowlist`, and `DemoSeedGuardTest`.
- Nothing reads the key yet.

### 2. The seeder, with the two base users

- `DemoSeed.sq`: `insertUser`, `insertLogbook`, `insertTx`, `insertOwnTag` and `selectGlobalTagId`. Each insert of
  a logbook, a tx or a tag takes the `public_id`.
- `DemoCast.kt` with `first-logbook` and `family-man`, the date rules and the reading rule.
- `DemoSeed.kt`, and the call in `Application.module`.
- `DevLogin.kt` looks for `demo:<name>` first. `dev-login.yaml` says so, and its example user is `family-man`.
- `DemoCastTest`, `DemoSeedTest` and the case in `ApplicationIntegrationTest`.
- Check in Swagger UI that "Try it out" fills in the example ID of `getTx`.

### 3. Four more users

- `retired`, `vanlife`, `biker` and `home-office` in `DemoCast.kt`.
- `DemoSeedTest`: the corrected `mr_lube` tx of `vanlife`, and the 404 for `biker`.

### 4. `pilot`

- The two aircraft in `DemoCast.kt`. A small helper makes the inspections and the oil changes from the schedule.
- `DemoSeedTest`: the two pages of the Cessna list.
- `DemoCastTest` now has the final counts, and checks that each trait and each provider is in use.

### 5. The reset task and the docs

- `tasks/backend-tasks.toml`: `app_db_demo_reset` runs
  `DELETE FROM users WHERE google_subject LIKE 'demo:%'` in the Compose Postgres, and says to start the app
  again. The cascade removes the logbooks, txs and own tags of those users.
- An AI session asks a developer before it runs this task, because it deletes rows.
- `docs/demo-users.md`: the cast table and the walk-through. `README.md` links to it.
- `docs/arch-decision-record/db-migrations.md`: the demo seed is not a Flyway migration, because not every
  environment needs it.

### 6. Result

- Run `mise run test_everything`. Write down the checks that passed and what changed from this plan.

## Result

The demo seed is done. A dev boot adds the 7 demo users with 12 logbooks and 89 txs, and `mise run test_everything`
passes.

### Changes from the first draft

The text above shows the final design. It changed from the first draft in these places:

- Step 1: the guard test is `DemoSeedGuardTest`, not a case in `DevLoginTest`. It needs no Docker.
- Step 2: the seeder gives each row its `public_id`. A row with no pinned ID gets 64 random bits from `SecureRandom`.
- Step 2: `DemoSeed.sq` has no query to put a tag on a logbook. The seeder uses `tag` of `Tags.sq`. The link then has
  the time of the boot in `created_at`, and the API does not show that column.
- Step 2: a seasonal date is before the seed day, not on it. A tx on the seed day can be later than the moment of the
  seed.
- Step 2: `ApplicationIntegrationTest` signs in as `family-man` and reads the logbooks. It does not count the users.
- Step 4: the single jobs of the Cessna also have `meta.tach_hours`.
- Step 5: nobody ran `app_db_demo_reset`, because it deletes rows. `DemoSeedTest` runs its `DELETE` statement,
  and the `psql` call of the task works with a `SELECT` in its place.

The questions of the first draft have these answers:

- SQLDelight 2.4.1 does not compile `COALESCE(:public_id, random_public_id())`.
- The dev boot of `JsonLoggingE2ETest` passes with the seeder on.
- Not checked: that Swagger UI fills a path parameter from the `example` of its schema. A developer checks it in a
  browser.

### Checks that passed

On 2026-12-12, in an AI session, each mise task in a Rex pane beside the session:

- `mise run test_everything`. Every step passed: lint, the nginx check, compile, 168 unit tests, 8 e2e tests, no
  skipped tests, the image build, and `catchall_image_smoke`, which ran the 109 Hurl requests against the image.
- `intellij` `lint_files` found no errors in the changed Kotlin files.
- The dev app, with a new dev database: the first boot added 2 users, and the next two boots added only the 4 and
  then the 1 new user. Dev login as `vanlife` gave the demo user when a `dev:vanlife` user also existed.
- The 5 Hurl files, 109 requests, against `http://localhost:8080`: on the dev app after steps 2, 3 and 4, and on
  the built image.

### Port 443 during the build

The first run of `mise run test_everything` failed in `catchall_image_smoke`, with 0 Hurl requests sent.

- Another program on this Mac held port 443. Lima logged `listen tcp 0.0.0.0:443: bind: address already in use`, so
  nothing forwarded `127.0.0.1:443` to nginx. `https://backend.logbook.localhost` and `https://vault.logbook.localhost`
  did not answer.
- During that time, the dev app ran with `APP_VAULT_ADDR=http://127.0.0.1:8200`, and the Hurl files ran against
  `http://localhost:8080`.
- Lima tries the forward only when the nginx container starts. After a developer freed the port, `mise run app_stop`
  and `mise run app_services_only` brought the forward back. The second run of `test_everything` passed.

### Next

- Run `mise run app_db_demo_reset` one time, and start the app again.
- Check "Try it out" in Swagger UI with the example IDs.
- Someone who knows aircraft maintenance reads the txs of `pilot`.

## Checks for each commit

- `intellij` `lint_files` on the changed Kotlin files
- `mise run lint_only`
- `mise run test_unit`
- `mise run test_hurl` against `mise run app_dev_onlocal_fs`
- After commit 5: `mise run test_everything`
