# No session yet
POST {{host}}/v1/logbooks/lb_0000000000007/txs
Idempotency-Key: {{newUuid}}
{"amount": "1"}
HTTP 401
[Asserts]
jsonpath "$.code" == "unauthenticated"

POST {{host}}/dev/login?user={{user}}-txs
HTTP 204

POST {{host}}/v1/logbooks
{"name": "Toyota Sienna"}
HTTP 201
[Captures]
logbook_id: jsonpath "$.id"

# Create: the smallest body gets the defaults
POST {{host}}/v1/logbooks/{{logbook_id}}/txs
Idempotency-Key: {{newUuid}}
{"amount": "5"}
HTTP 201
[Captures]
small_id: jsonpath "$.id"
[Asserts]
jsonpath "$.id" matches /^tx_[0-9A-Z]{13}$/
jsonpath "$.object" == "tx"
jsonpath "$.logbook" == "{{logbook_id}}"
jsonpath "$.provided_by" == "manual"
jsonpath "$.original_provided_by" == "manual"
jsonpath "$.entry_type" == "spend"
jsonpath "$.amount" == "5.00"
jsonpath "$.currency" == "CAD"
jsonpath "$.external_id" == null
jsonpath "$.title" == null
jsonpath "$.body" == null
jsonpath "$.occurred_at" endsWith "Z"

# Create: a full body
POST {{host}}/v1/logbooks/{{logbook_id}}/txs
Idempotency-Key: "{{newUuid}}"
{
  "entry_type": "spend",
  "amount": "89.9900",
  "currency": "CAD",
  "occurred_at": "2026-12-01T15:30:00-05:00",
  "external_id": "ML-44812",
  "title": "Oil change",
  "body": "Synthetic oil. Rear wiper blade is worn.",
  "traits": {
    "oil_change": {"viscosity": "0W-20", "filter_replaced": true},
    "engine_air_filter": {},
    "odometer": {"km": 85000}
  },
  "meta": {"bay": "3", "technician": "T-118"}
}
HTTP 201
[Captures]
oil_id: jsonpath "$.id"
[Asserts]
jsonpath "$.amount" == "89.99"
jsonpath "$.occurred_at" == "2026-12-01T20:30:00Z"
jsonpath "$.external_id" == "ML-44812"
jsonpath "$.title" == "Oil change"
jsonpath "$.traits.oil_change.viscosity" == "0W-20"
jsonpath "$.traits.odometer.km" == 85000
jsonpath "$.meta.bay" == "3"

# The same external_id again is 409
POST {{host}}/v1/logbooks/{{logbook_id}}/txs
Idempotency-Key: {{newUuid}}
{"amount": "89.99", "external_id": "ML-44812"}
HTTP 409
[Asserts]
jsonpath "$.code" == "tx_already_exists"
jsonpath "$.existing_tx" == "{{oil_id}}"
jsonpath "$.deleted" not exists

# Bad requests
POST {{host}}/v1/logbooks/{{logbook_id}}/txs
{"amount": "1"}
HTTP 400
[Asserts]
jsonpath "$.code" == "idempotency_key_required"

POST {{host}}/v1/logbooks/{{logbook_id}}/txs
Idempotency-Key: clé
{"amount": "1"}
HTTP 400
[Asserts]
jsonpath "$.code" == "idempotency_key_invalid"

POST {{host}}/v1/logbooks/{{logbook_id}}/txs
Idempotency-Key: {{newUuid}}
{
  "amount": 89.99,
  "entry_type": "refund",
  "currency": "cad",
  "occurred_at": "2026-12-01T15:30:00",
  "title": "",
  "traits": {"fuel": {}, "odometer": {"km": "85000"}},
  "meta": {"bay": 3},
  "provided_by": "mr_lube",
  "occured_at": "2026-12-01T15:30:00Z"
}
HTTP 400
[Asserts]
jsonpath "$.code" == "validation_failed"
jsonpath "$.errors" count == 10
jsonpath "$.errors[?(@.pointer == '#/amount')].code" contains "amount_invalid"
jsonpath "$.errors[?(@.pointer == '#/entry_type')].code" contains "entry_type_invalid"
jsonpath "$.errors[?(@.pointer == '#/currency')].code" contains "currency_invalid"
jsonpath "$.errors[?(@.pointer == '#/occurred_at')].code" contains "occurred_at_invalid"
jsonpath "$.errors[?(@.pointer == '#/title')].code" contains "field_invalid"
jsonpath "$.errors[?(@.pointer == '#/traits/fuel')].code" contains "trait_unknown"
jsonpath "$.errors[?(@.pointer == '#/traits/odometer')].code" contains "trait_invalid"
jsonpath "$.errors[?(@.pointer == '#/meta/bay')].code" contains "field_invalid"
jsonpath "$.errors[?(@.pointer == '#/provided_by')].code" contains "field_read_only"
jsonpath "$.errors[?(@.pointer == '#/occured_at')].code" contains "field_unknown"

POST {{host}}/v1/logbooks/{{logbook_id}}/txs
Idempotency-Key: {{newUuid}}
{"amount": "1.23456"}
HTTP 400
[Asserts]
jsonpath "$.errors[0].code" == "amount_too_precise"

POST {{host}}/v1/logbooks/lb_0000000000001/txs
Idempotency-Key: {{newUuid}}
{"amount": "1"}
HTTP 404
[Asserts]
jsonpath "$.code" == "not_found"

# List: newest occurred_at first
GET {{host}}/v1/logbooks/{{logbook_id}}/txs
HTTP 200
[Asserts]
jsonpath "$.object" == "list"
jsonpath "$.data" count == 2
jsonpath "$.data[0].id" == "{{small_id}}"
jsonpath "$.data[1].id" == "{{oil_id}}"
jsonpath "$.has_more" == false

GET {{host}}/v1/logbooks/{{logbook_id}}/txs?limit=1
HTTP 200
[Asserts]
jsonpath "$.data[0].id" == "{{small_id}}"
jsonpath "$.has_more" == true

GET {{host}}/v1/logbooks/{{logbook_id}}/txs?limit=1&starting_after={{small_id}}
HTTP 200
[Asserts]
jsonpath "$.data[0].id" == "{{oil_id}}"
jsonpath "$.has_more" == false

GET {{host}}/v1/logbooks/{{logbook_id}}/txs?ending_before={{oil_id}}
HTTP 200
[Asserts]
jsonpath "$.data[0].id" == "{{small_id}}"

GET {{host}}/v1/logbooks/{{logbook_id}}/txs?external_id=ML-44812
HTTP 200
[Asserts]
jsonpath "$.data" count == 1
jsonpath "$.data[0].id" == "{{oil_id}}"

GET {{host}}/v1/logbooks/{{logbook_id}}/txs?external_id=
HTTP 400
[Asserts]
jsonpath "$.errors[0].pointer" == "?external_id"

GET {{host}}/v1/logbooks/{{logbook_id}}/txs?starting_after=lb_0000000000001
HTTP 400
[Asserts]
jsonpath "$.errors[0].code" == "cursor_invalid"

# Read one tx
GET {{host}}/v1/txs/{{oil_id}}
HTTP 200
[Asserts]
jsonpath "$.id" == "{{oil_id}}"
jsonpath "$.title" == "Oil change"
jsonpath "$.amount" == "89.99"

GET {{host}}/v1/txs/{{logbook_id}}
HTTP 400
[Asserts]
jsonpath "$.code" == "id_invalid"

# Edit: only the sent fields change
PATCH {{host}}/v1/txs/{{oil_id}}
{"amount": "95", "body": null, "traits": {"odometer": {"km": 85100}, "engine_air_filter": null}, "meta": {"bay": "4"}}
HTTP 200
[Captures]
edited_at: jsonpath "$.updated_at"
[Asserts]
jsonpath "$.amount" == "95.00"
jsonpath "$.title" == "Oil change"
jsonpath "$.body" == null
jsonpath "$.traits.odometer.km" == 85100
jsonpath "$.traits.oil_change.viscosity" == "0W-20"
jsonpath "$.traits.engine_air_filter" not exists
jsonpath "$.meta.bay" == "4"
jsonpath "$.meta.technician" not exists
jsonpath "$.provided_by" == "manual"

# The same edit again writes nothing
PATCH {{host}}/v1/txs/{{oil_id}}
{"amount": "95.00", "meta": {"bay": "4"}}
HTTP 200
[Asserts]
jsonpath "$.updated_at" == "{{edited_at}}"

PATCH {{host}}/v1/txs/{{oil_id}}
{"external_id": "ML-1", "amount": null}
HTTP 400
[Asserts]
jsonpath "$.errors[0].code" == "field_read_only"
jsonpath "$.errors[0].pointer" == "#/external_id"
jsonpath "$.errors[1].code" == "amount_invalid"

# Delete: the tx leaves every read
DELETE {{host}}/v1/txs/{{oil_id}}
HTTP 200
[Asserts]
jsonpath "$.id" == "{{oil_id}}"
jsonpath "$.object" == "tx"
jsonpath "$.deleted" == true

GET {{host}}/v1/txs/{{oil_id}}
HTTP 404

DELETE {{host}}/v1/txs/{{oil_id}}
HTTP 404

GET {{host}}/v1/logbooks/{{logbook_id}}/txs
HTTP 200
[Asserts]
jsonpath "$.data" count == 1
jsonpath "$.data[0].id" == "{{small_id}}"

# A deleted tx still works as a cursor
GET {{host}}/v1/logbooks/{{logbook_id}}/txs?ending_before={{oil_id}}
HTTP 200
[Asserts]
jsonpath "$.data[0].id" == "{{small_id}}"

# Its external_id stays taken
POST {{host}}/v1/logbooks/{{logbook_id}}/txs
Idempotency-Key: {{newUuid}}
{"amount": "89.99", "external_id": "ML-44812"}
HTTP 409
[Asserts]
jsonpath "$.existing_tx" == "{{oil_id}}"
jsonpath "$.deleted" == true

# Another user cannot add a tx to the logbook
POST {{host}}/dev/login?user={{user}}-txs-other
HTTP 204

POST {{host}}/v1/logbooks/{{logbook_id}}/txs
Idempotency-Key: {{newUuid}}
{"amount": "1"}
HTTP 404
[Asserts]
jsonpath "$.code" == "not_found"

GET {{host}}/v1/logbooks/{{logbook_id}}/txs
HTTP 404
[Asserts]
jsonpath "$.code" == "not_found"

GET {{host}}/v1/txs/{{small_id}}
HTTP 404
[Asserts]
jsonpath "$.code" == "not_found"

PATCH {{host}}/v1/txs/{{small_id}}
{"title": "Mine now"}
HTTP 404
[Asserts]
jsonpath "$.code" == "not_found"

DELETE {{host}}/v1/txs/{{small_id}}
HTTP 404
[Asserts]
jsonpath "$.code" == "not_found"

# The owner still has the tx
POST {{host}}/dev/login?user={{user}}-txs
HTTP 204

GET {{host}}/v1/txs/{{small_id}}
HTTP 200
[Asserts]
jsonpath "$.title" == null
