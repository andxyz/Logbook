# No session yet
POST {{host}}/v1/api_tokens
{"name": "Home script"}
HTTP 401
[Asserts]
jsonpath "$.code" == "unauthenticated"

POST {{host}}/dev/login?user={{user}}-tok
HTTP 204

# Create: the token text shows this one time
POST {{host}}/v1/api_tokens
{"name": "Home script"}
HTTP 201
[Captures]
token_id: jsonpath "$.id"
token: jsonpath "$.token"
[Asserts]
header "Cache-Control" == "no-store"
jsonpath "$.id" matches /^tok_[0-9A-Z]{13}$/
jsonpath "$.object" == "api_token"
jsonpath "$.name" == "Home script"
jsonpath "$.token" matches /^logbook_pat_[0-9a-f]{64}$/
jsonpath "$.token_hint" matches /^[0-9a-f]{4}$/
jsonpath "$.expires_at" endsWith "Z"
jsonpath "$.created_at" endsWith "Z"
jsonpath "$.updated_at" not exists

POST {{host}}/v1/api_tokens
{"name": "Kiosk", "expires_at": "2020-01-01T00:00:00Z"}
HTTP 400
[Asserts]
jsonpath "$.code" == "validation_failed"
jsonpath "$.errors[0].code" == "expires_at_invalid"
jsonpath "$.errors[0].pointer" == "#/expires_at"

POST {{host}}/v1/api_tokens
{"name": " ", "token": "logbook_pat_0000"}
HTTP 400
[Asserts]
jsonpath "$.errors" count == 2
jsonpath "$.errors[0].code" == "field_read_only"
jsonpath "$.errors[1].code" == "name_invalid"
