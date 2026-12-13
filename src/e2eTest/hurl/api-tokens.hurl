# No session yet
POST {{host}}/v1/api_tokens
{"name": "Home script"}
HTTP 401
[Asserts]
header "WWW-Authenticate" == "Bearer realm=\"logbook\""
jsonpath "$.code" == "unauthenticated"

POST {{host}}/dev/login?user={{user}}-tok
HTTP 204

POST {{host}}/v1/logbooks
{"name": "Token logbook"}
HTTP 201
[Captures]
logbook_id: jsonpath "$.id"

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

# A token acts as its user. Hurl also sends the cookie of the last login, which is another user now
POST {{host}}/dev/login?user={{user}}-tok2
HTTP 204

GET {{host}}/v1/logbooks
Authorization: Bearer {{token}}
HTTP 200
[Asserts]
jsonpath "$.data" count == 1
jsonpath "$.data[0].id" == "{{logbook_id}}"

GET {{host}}/v1/logbooks
HTTP 200
[Asserts]
jsonpath "$.data" count == 0

GET {{host}}/v1/logbooks
Authorization: Bearer logbook_pat_0000000000000000000000000000000000000000000000000000000000000000
HTTP 401
[Asserts]
header "WWW-Authenticate" == "Bearer realm=\"logbook\", error=\"invalid_token\""
jsonpath "$.code" == "unauthenticated"

GET {{host}}/v1/logbooks
Authorization: Basic dXNlcjpwYXNz
HTTP 401

# A token cannot make a token
POST {{host}}/v1/api_tokens
Authorization: Bearer {{token}}
{"name": "Second token"}
HTTP 403
[Asserts]
jsonpath "$.code" == "session_scope"

GET {{host}}/v1/api_tokens
Authorization: Bearer {{token}}
HTTP 403
[Asserts]
jsonpath "$.code" == "session_scope"

DELETE {{host}}/v1/api_tokens/{{token_id}}
Authorization: Bearer {{token}}
HTTP 403

# The second user cannot see or revoke the token of the first user
GET {{host}}/v1/api_tokens
HTTP 200
[Asserts]
jsonpath "$.data" count == 0

DELETE {{host}}/v1/api_tokens/{{token_id}}
HTTP 404

# The first user lists and revokes the token. It fails on the next request
POST {{host}}/dev/login?user={{user}}-tok
HTTP 204

GET {{host}}/v1/api_tokens
HTTP 200
[Asserts]
jsonpath "$.object" == "list"
jsonpath "$.data" count == 1
jsonpath "$.data[0].id" == "{{token_id}}"
jsonpath "$.data[0].token_hint" exists
jsonpath "$.data[0].token" not exists

DELETE {{host}}/v1/api_tokens/{{token_id}}
HTTP 200
[Asserts]
jsonpath "$.id" == "{{token_id}}"
jsonpath "$.object" == "api_token"
jsonpath "$.deleted" == true

GET {{host}}/v1/logbooks
Authorization: Bearer {{token}}
HTTP 401
[Asserts]
header "WWW-Authenticate" contains "invalid_token"

DELETE {{host}}/v1/api_tokens/{{token_id}}
HTTP 404
