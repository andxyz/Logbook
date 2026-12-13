# Demo users

The app adds 7 demo users with data when it boots in `dev`. Use them to show the app, for example to an investor.
Together they have 12 logbooks and 89 txs.

The design is in [`planning/8-demo-seed-data.md`](../planning/8-demo-seed-data.md). The data is in
`src/main/kotlin/com/andxyz/logbook/slices/demo/DemoCast.kt`.

## Sign in

Open Swagger UI at <https://backend.logbook.localhost/swagger>. Run `POST /dev/login` with the name of a demo user:

```shell
curl --cookie-jar cookies.txt --request POST 'https://backend.logbook.localhost/dev/login?user=pilot'
```

## The users

| Name            | Maintains                                             | Logbooks | Txs | What the user shows                                          |
|-----------------|-------------------------------------------------------|----------|-----|--------------------------------------------------------------|
| `first-logbook` | Nothing yet                                           | 0        | 0   | The empty account, for a live "create your first logbook"    |
| `family-man`    | A van, a house and a home office                      | 3        | 14  | Each example of the docs, as a real row                      |
| `retired`       | A cottage, a boat and its trailer                     | 3        | 12  | Seasonal work, a purchase in USD, a sale as `fund`           |
| `vanlife`       | A van, converted to live in and driven across America | 2        | 12  | A year on the road in USD, and a shop record the owner fixed |
| `biker`         | One motorcycle                                        | 1        | 8   | The smallest useful account                                  |
| `home-office`   | Work devices                                          | 1        | 9   | Apple and Best Buy records: receipts, warranties, a refund   |
| `pilot`         | Two aircraft                                          | 2        | 34  | The hero. The strictest kind of logbook, on the same model   |

`family-man` has the IDs that the OpenAPI examples show:

| ID                  | Row                                                       |
|---------------------|-----------------------------------------------------------|
| `lb_3ZK8M1QW7T4HC`  | The logbook "Toyota Sienna"                               |
| `tx_7Q2M9X4K1B8ZP`  | The Mr. Lube oil change: `ML-44812`, 89.99 CAD, 85,000 km |
| `tag_3ZK8M1QW7T4HC` | The tag "Family van"                                      |

## Demo walk-through

Each step starts with `POST /dev/login?user=<name>`.

1. `first-logbook`: `GET /v1/logbooks` is empty. Create a logbook, and it has `is_default: true`.
2. `family-man`: `GET /v1/txs/tx_7Q2M9X4K1B8ZP` returns the Mr. Lube oil change of the docs.
3. `retired`: the tags `Cottage` and `Boat`, an amount in USD, and a sale as `fund`.
4. `vanlife`: amounts in USD from the road, and the oil change with `provided_by: manual` and
   `original_provided_by: mr_lube`.
5. `biker`: `GET /v1/txs/tx_7Q2M9X4K1B8ZP` is 404. A user cannot see the tx of another user.
6. `home-office`: Apple and Best Buy records with `receipt` and `warranty`, and a refund as `fund`.
7. `pilot`: the tx list of "Cessna 172 trainer" has `has_more: true`, and `starting_after` gives the second page.

Before a demo:

- Mr. Lube, Toyota, Apple and Best Buy are example providers. Say so, because an investor can read a record "written
  by Mr. Lube" as a signed partner.
- Ask someone who knows aircraft maintenance to read the txs of `pilot`.

## When the seed runs

- The app adds a demo user only when that user does not exist. It never changes or deletes a row.
- A tx that you edit or delete stays that way. A change to `DemoCast.kt` does not reach a database that has the
  demo users.
- Each date comes from the day of the seed. The newest txs are a few days old, and the seasonal txs are in season.

## Start again from a clean state

```shell
mise run app_db_demo_reset
mise run app_dev_onlocal_fs
```

- `app_db_demo_reset` deletes the demo users with their logbooks, txs and own tags. No other user changes.
- The next boot adds the demo users again.
- Sign in again after a reset. An old session points at a deleted user.
- An AI session asks a developer before it runs `app_db_demo_reset`, because it deletes rows.

## Turn the seed off

Set `APP_DB_DEMO_SEED=false`. The key is `database.demo_seed_enabled`. It is on in `dev` and off in `test`. The app
does not start in `staging` or `prod` with the key on.
