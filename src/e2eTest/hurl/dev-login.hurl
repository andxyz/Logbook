# No session yet
GET {{host}}/v1/logbooks
HTTP 401
[Captures]
request_id: header "X-Request-Id"
[Asserts]
header "Content-Type" contains "application/problem+json"
jsonpath "$.code" == "unauthenticated"
jsonpath "$.request_id" == "{{request_id}}"

POST {{host}}/dev/login?user=Not%20Valid
HTTP 400
[Asserts]
jsonpath "$.code" == "validation_failed"

POST {{host}}/dev/login?user={{user}}-login
HTTP 204

GET {{host}}/v1/logbooks
HTTP 200
[Asserts]
jsonpath "$.object" == "list"
jsonpath "$.data" count == 0
jsonpath "$.has_more" == false
