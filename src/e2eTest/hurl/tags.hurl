# No session yet
POST {{host}}/v1/tags
{"name": "Boat trailer"}
HTTP 401
[Asserts]
jsonpath "$.code" == "unauthenticated"

POST {{host}}/dev/login?user={{user}}-tags
HTTP 204

# A new user sees the global tags
GET {{host}}/v1/tags
HTTP 200
[Asserts]
jsonpath "$.object" == "list"
jsonpath "$.data" count == 7
jsonpath "$.data[1].name" == "Car"
jsonpath "$.data[1].is_global_tag" == true
jsonpath "$.has_more" == false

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

# The own tag sorts in with the global tags
GET {{host}}/v1/tags?limit=2
HTTP 200
[Asserts]
jsonpath "$.data[0].name" == "Boat"
jsonpath "$.data[1].id" == "{{trailer_id}}"
jsonpath "$.has_more" == true

GET {{host}}/v1/tags?limit=1&starting_after={{trailer_id}}
HTTP 200
[Captures]
car_id: jsonpath "$.data[0].id"
[Asserts]
jsonpath "$.data[0].name" == "Car"

# Read one tag: an own tag and a global tag
GET {{host}}/v1/tags/{{trailer_id}}
HTTP 200
[Asserts]
jsonpath "$.name" == "Boat trailer"

GET {{host}}/v1/tags/{{car_id}}
HTTP 200
[Asserts]
jsonpath "$.name" == "Car"
jsonpath "$.is_global_tag" == true

GET {{host}}/v1/tags/lb_0000000000001
HTTP 400
[Asserts]
jsonpath "$.code" == "id_invalid"

# Rename an own tag
PATCH {{host}}/v1/tags/{{trailer_id}}
{"name": "Utility trailer"}
HTTP 200
[Captures]
renamed_at: jsonpath "$.updated_at"
[Asserts]
jsonpath "$.id" == "{{trailer_id}}"
jsonpath "$.name" == "Utility trailer"

# A rename to the same name writes nothing
PATCH {{host}}/v1/tags/{{trailer_id}}
{"name": "Utility trailer"}
HTTP 200
[Asserts]
jsonpath "$.updated_at" == "{{renamed_at}}"

# A rename to a global name is taken, and a global tag cannot change
PATCH {{host}}/v1/tags/{{trailer_id}}
{"name": "HOUSE"}
HTTP 409
[Asserts]
jsonpath "$.code" == "tag_name_taken"

PATCH {{host}}/v1/tags/{{car_id}}
{"name": "Automobile"}
HTTP 403
[Asserts]
jsonpath "$.code" == "tag_read_only"

PATCH {{host}}/v1/tags/{{trailer_id}}
{"name": "Trailer", "is_global_tag": true}
HTTP 400
[Asserts]
jsonpath "$.errors[0].code" == "field_read_only"
jsonpath "$.errors[0].pointer" == "#/is_global_tag"

GET {{host}}/v1/tags?limit=0
HTTP 400
[Asserts]
jsonpath "$.errors[0].code" == "limit_invalid"

# The same name in another case is taken
POST {{host}}/v1/tags
{"name": "UTILITY TRAILER"}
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
{"name": "Utility trailer"}
HTTP 201
[Asserts]
jsonpath "$.id" != "{{trailer_id}}"

# The first user's tag does not show, and is not a cursor here
GET {{host}}/v1/tags
HTTP 200
[Asserts]
jsonpath "$.data" count == 8

GET {{host}}/v1/tags?starting_after={{trailer_id}}
HTTP 400
[Asserts]
jsonpath "$.errors[0].code" == "cursor_invalid"

GET {{host}}/v1/tags/{{trailer_id}}
HTTP 404
[Asserts]
jsonpath "$.code" == "not_found"

PATCH {{host}}/v1/tags/{{trailer_id}}
{"name": "Mine now"}
HTTP 404
[Asserts]
jsonpath "$.code" == "not_found"

DELETE {{host}}/v1/tags/{{trailer_id}}
HTTP 404
[Asserts]
jsonpath "$.code" == "not_found"

# Nobody can delete a global tag
DELETE {{host}}/v1/tags/{{car_id}}
HTTP 403
[Asserts]
jsonpath "$.code" == "tag_read_only"

# The owner deletes the tag once
POST {{host}}/dev/login?user={{user}}-tags
HTTP 204

DELETE {{host}}/v1/tags/{{trailer_id}}
HTTP 200
[Asserts]
jsonpath "$.id" == "{{trailer_id}}"
jsonpath "$.object" == "tag"
jsonpath "$.deleted" == true

GET {{host}}/v1/tags/{{trailer_id}}
HTTP 404

DELETE {{host}}/v1/tags/{{trailer_id}}
HTTP 404

# Tags on a logbook
POST {{host}}/v1/tags
{"name": "Family van"}
HTTP 201
[Captures]
van_id: jsonpath "$.id"

POST {{host}}/v1/logbooks
{"name": "Toyota Sienna"}
HTTP 201
[Captures]
sienna_id: jsonpath "$.id"

PUT {{host}}/v1/logbooks/{{sienna_id}}/tags/{{car_id}}
HTTP 204

PUT {{host}}/v1/logbooks/{{sienna_id}}/tags/{{van_id}}
HTTP 204

# A second put changes nothing
PUT {{host}}/v1/logbooks/{{sienna_id}}/tags/{{van_id}}
HTTP 204

GET {{host}}/v1/logbooks/{{sienna_id}}/tags
HTTP 200
[Asserts]
jsonpath "$.object" == "list"
jsonpath "$.data" count == 2
jsonpath "$.data[0].name" == "Car"
jsonpath "$.data[0].is_global_tag" == true
jsonpath "$.data[1].id" == "{{van_id}}"
jsonpath "$.has_more" == false

PUT {{host}}/v1/logbooks/{{sienna_id}}/tags/{{sienna_id}}
HTTP 400
[Asserts]
jsonpath "$.code" == "id_invalid"

# Another user cannot use the logbook or the tag
POST {{host}}/dev/login?user={{user}}-tags-other
HTTP 204

PUT {{host}}/v1/logbooks/{{sienna_id}}/tags/{{car_id}}
HTTP 404
[Asserts]
jsonpath "$.code" == "not_found"

GET {{host}}/v1/logbooks/{{sienna_id}}/tags
HTTP 404
[Asserts]
jsonpath "$.code" == "not_found"

DELETE {{host}}/v1/logbooks/{{sienna_id}}/tags/{{car_id}}
HTTP 404
[Asserts]
jsonpath "$.code" == "not_found"

POST {{host}}/v1/logbooks
{"name": "Honda Odyssey"}
HTTP 201
[Captures]
odyssey_id: jsonpath "$.id"

PUT {{host}}/v1/logbooks/{{odyssey_id}}/tags/{{van_id}}
HTTP 404
[Asserts]
jsonpath "$.code" == "not_found"

POST {{host}}/dev/login?user={{user}}-tags
HTTP 204

# Take the tags off the logbook
DELETE {{host}}/v1/logbooks/{{sienna_id}}/tags/{{car_id}}
HTTP 204

DELETE {{host}}/v1/logbooks/{{sienna_id}}/tags/{{car_id}}
HTTP 404
[Asserts]
jsonpath "$.code" == "not_found"

# Deleting a tag also takes it off the logbook
DELETE {{host}}/v1/tags/{{van_id}}
HTTP 200

GET {{host}}/v1/logbooks/{{sienna_id}}/tags
HTTP 200
[Asserts]
jsonpath "$.data" count == 0
