# No session yet
POST {{host}}/v1/tags
{"name": "Boat trailer"}
HTTP 401
[Asserts]
jsonpath "$.code" == "unauthenticated"

POST {{host}}/dev/login?user={{user}}-tags
HTTP 204

# Create: the user owns the new tag
POST {{host}}/v1/tags
{"name": "Boat trailer"}
HTTP 201
[Captures]
trailer_id: jsonpath "$.id"
[Asserts]
jsonpath "$.id" matches /^tag_[0-9A-Z]{13}$/
jsonpath "$.object" == "tag"
jsonpath "$.name" == "Boat trailer"
jsonpath "$.is_global_tag" == false
jsonpath "$.created_at" endsWith "Z"

# The same name in another case is taken
POST {{host}}/v1/tags
{"name": "BOAT TRAILER"}
HTTP 409
[Asserts]
header "Content-Type" contains "application/problem+json"
jsonpath "$.code" == "tag_name_taken"

# A global tag has this name
POST {{host}}/v1/tags
{"name": "car"}
HTTP 409
[Asserts]
jsonpath "$.code" == "tag_name_taken"

# Bad requests
POST {{host}}/v1/tags
{"nmae": "x", "is_global_tag": true}
HTTP 400
[Asserts]
jsonpath "$.code" == "validation_failed"
jsonpath "$.errors" count == 3
jsonpath "$.errors[0].pointer" == "#/nmae"
jsonpath "$.errors[1].pointer" == "#/is_global_tag"
jsonpath "$.errors[2].code" == "field_required"

POST {{host}}/v1/tags
{"name": "   "}
HTTP 400
[Asserts]
jsonpath "$.errors[0].code" == "name_invalid"

# Another user can have the same name
POST {{host}}/dev/login?user={{user}}-tags-other
HTTP 204

POST {{host}}/v1/tags
{"name": "Boat trailer"}
HTTP 201
[Asserts]
jsonpath "$.id" != "{{trailer_id}}"
