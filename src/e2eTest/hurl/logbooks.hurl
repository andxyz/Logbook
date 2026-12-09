POST {{host}}/dev/login?user={{user}}
HTTP 204

# Create: the first logbook is the default
POST {{host}}/v1/logbooks
{"name": "Toyota Sienna"}
HTTP 201
[Captures]
sienna_id: jsonpath "$.id"
[Asserts]
jsonpath "$.id" matches /^lb_[0-9A-Z]{13}$/
jsonpath "$.object" == "logbook"
jsonpath "$.name" == "Toyota Sienna"
jsonpath "$.is_default" == true
jsonpath "$.created_at" endsWith "Z"
jsonpath "$.updated_at" endsWith "Z"

POST {{host}}/v1/logbooks
{"name": "House"}
HTTP 201
[Captures]
house_id: jsonpath "$.id"
[Asserts]
jsonpath "$.is_default" == false

# List: newest first, one page at a time
GET {{host}}/v1/logbooks
HTTP 200
[Asserts]
jsonpath "$.data" count == 2
jsonpath "$.data[0].name" == "House"
jsonpath "$.data[1].name" == "Toyota Sienna"
jsonpath "$.has_more" == false

GET {{host}}/v1/logbooks?limit=1
HTTP 200
[Asserts]
jsonpath "$.data[0].id" == "{{house_id}}"
jsonpath "$.has_more" == true

GET {{host}}/v1/logbooks?limit=1&starting_after={{house_id}}
HTTP 200
[Asserts]
jsonpath "$.data[0].id" == "{{sienna_id}}"
jsonpath "$.has_more" == false

GET {{host}}/v1/logbooks?limit=1&ending_before={{sienna_id}}
HTTP 200
[Asserts]
jsonpath "$.data[0].id" == "{{house_id}}"
jsonpath "$.has_more" == false

# Rename
PATCH {{host}}/v1/logbooks/{{sienna_id}}
{"name": "Honda Odyssey"}
HTTP 200
[Captures]
renamed_at: jsonpath "$.updated_at"
[Asserts]
jsonpath "$.id" == "{{sienna_id}}"
jsonpath "$.name" == "Honda Odyssey"
jsonpath "$.is_default" == true

# A rename to the same name writes nothing
PATCH {{host}}/v1/logbooks/{{sienna_id}}
{"name": "Honda Odyssey"}
HTTP 200
[Asserts]
jsonpath "$.updated_at" == "{{renamed_at}}"

# Bad requests
POST {{host}}/v1/logbooks
{"nmae": "Toyota Sienna", "is_default": true}
HTTP 400
[Asserts]
jsonpath "$.code" == "validation_failed"
jsonpath "$.errors" count == 3
jsonpath "$.errors[0].code" == "field_unknown"
jsonpath "$.errors[0].pointer" == "#/nmae"
jsonpath "$.errors[1].pointer" == "#/is_default"
jsonpath "$.errors[2].code" == "field_required"

POST {{host}}/v1/logbooks
Content-Type: text/plain
`name=Toyota Sienna`
HTTP 415
[Asserts]
jsonpath "$.code" == "media_type_unsupported"

POST {{host}}/v1/logbooks
Content-Type: application/json
`{"name": `
HTTP 400
[Asserts]
jsonpath "$.code" == "body_invalid"

GET {{host}}/v1/logbooks?limit=0
HTTP 400
[Asserts]
jsonpath "$.errors[0].code" == "limit_invalid"
jsonpath "$.errors[0].pointer" == "?limit"

PATCH {{host}}/v1/logbooks/tx_0000000000001
{"name": "Wrong kind of ID"}
HTTP 400
[Asserts]
jsonpath "$.code" == "id_invalid"

PATCH {{host}}/v1/logbooks/lb_0000000000001
{"name": "No such logbook"}
HTTP 404
[Asserts]
jsonpath "$.code" == "not_found"

# Another user cannot see or change these logbooks
POST {{host}}/dev/login?user={{user}}-other
HTTP 204

GET {{host}}/v1/logbooks
HTTP 200
[Asserts]
jsonpath "$.data" count == 0

PATCH {{host}}/v1/logbooks/{{sienna_id}}
{"name": "Mine now"}
HTTP 404
[Asserts]
jsonpath "$.code" == "not_found"

GET {{host}}/v1/logbooks?starting_after={{sienna_id}}
HTTP 400
[Asserts]
jsonpath "$.errors[0].code" == "cursor_invalid"
