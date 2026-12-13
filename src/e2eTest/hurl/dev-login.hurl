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

# The browser accepts a __Host- cookie only when it is Secure, has the path / and has no Domain
POST {{host}}/dev/login?user={{user}}-login
HTTP 204
[Asserts]
cookie "__Host-LOGBOOK_SESSION" exists
cookie "__Host-LOGBOOK_SESSION[Secure]" exists
cookie "__Host-LOGBOOK_SESSION[HttpOnly]" exists
cookie "__Host-LOGBOOK_SESSION[Path]" == "/"
cookie "__Host-LOGBOOK_SESSION[SameSite]" == "lax"
cookie "__Host-LOGBOOK_SESSION[Domain]" not exists

GET {{host}}/v1/logbooks
HTTP 200
[Asserts]
jsonpath "$.object" == "list"
jsonpath "$.data" count == 0
jsonpath "$.has_more" == false
