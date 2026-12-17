# A login sends a new session ID, also to a browser that has a session
POST {{host}}/dev/login?user={{user}}-auth
HTTP 204
[Captures]
first_session: cookie "__Host-LOGBOOK_SESSION"
[Asserts]
cookie "__Host-LOGBOOK_SESSION[Max-Age]" == 28800

POST {{host}}/dev/login?user={{user}}-auth
HTTP 204
[Captures]
second_session: cookie "__Host-LOGBOOK_SESSION"
[Asserts]
cookie "__Host-LOGBOOK_SESSION" != "{{first_session}}"

GET {{host}}/v1/logbooks
HTTP 200

# The logout ends the session
POST {{host}}/v1/auth/logout
HTTP 204
[Asserts]
cookie "__Host-LOGBOOK_SESSION" == ""
cookie "__Host-LOGBOOK_SESSION[Max-Age]" == 0

POST {{host}}/v1/auth/logout
HTTP 401
[Asserts]
jsonpath "$.code" == "unauthenticated"

# The cookies of the sessions that ended do not work
GET {{host}}/v1/logbooks
Cookie: __Host-LOGBOOK_SESSION={{first_session}}
HTTP 401

GET {{host}}/v1/logbooks
Cookie: __Host-LOGBOOK_SESSION={{second_session}}
HTTP 401

# Another host under the domain can set a cookie with a comma before our name, and Netty alone skips the comma
POST {{host}}/dev/login?user={{user}}-auth
HTTP 204
[Captures]
third_session: cookie "__Host-LOGBOOK_SESSION"

# @cookie_storage_clear
GET {{host}}/v1/logbooks
Cookie: __Host-LOGBOOK_SESSION={{third_session}}
HTTP 200

GET {{host}}/v1/logbooks
Cookie: ,__Host-LOGBOOK_SESSION={{third_session}}
HTTP 401

# Google sends a local login to http://localhost, and nginx sends it on to the app host
GET {{localhost}}/v1/auth/google/callback?code=a&state=b
HTTP 302
[Asserts]
header "Location" matches /^https:\/\/app\.logbook\.localhost:\d+\/v1\/auth\/google\/callback\?code=a&state=b$/
