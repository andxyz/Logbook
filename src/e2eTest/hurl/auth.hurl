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

# A login starts at Google, with the login cookie in this browser. No request here goes to Google
GET {{app_host}}/v1/auth/google/start?return_to=/pilot&login_hint=andy%40andxyz.com
HTTP 302
[Asserts]
header "Location" startsWith "https://accounts.google.com/o/oauth2/v2/auth?client_id="
header "Location" contains "hd=andxyz.com"
header "Location" contains "login_hint=andy%40andxyz.com"
header "Location" contains "code_challenge_method=S256"
header "Location" not contains "return_to"
cookie "__Host-LOGBOOK_LOGIN" matches /^[A-Za-z0-9_-]{43}\.[A-Za-z0-9_-]{43}\.[A-Za-z0-9_-]{43}\.\/pilot$/
cookie "__Host-LOGBOOK_LOGIN[Max-Age]" == 600
cookie "__Host-LOGBOOK_LOGIN[Secure]" exists
cookie "__Host-LOGBOOK_LOGIN[HttpOnly]" exists
cookie "__Host-LOGBOOK_LOGIN[SameSite]" == "lax"
cookie "__Host-LOGBOOK_LOGIN[Domain]" not exists

GET {{app_host}}/v1/auth/google/start?return_to=//evil.example
HTTP 400
[Asserts]
header "Set-Cookie" not exists
jsonpath "$.errors[0].pointer" == "?return_to"

# @cookie_storage_clear
GET {{app_host}}/v1/auth/google/callback?code=c&state=s
HTTP 302
[Asserts]
header "Location" == "/login?error=login_failed"

# The user cancels at Google. The answer has the return_to of the login, so the app read the cookie
GET {{app_host}}/v1/auth/google/callback?error=access_denied&state=s
Cookie: __Host-LOGBOOK_LOGIN=s.n.v./pilot
HTTP 302
[Asserts]
header "Location" == "/login?error=login_failed&return_to=/pilot"
cookie "__Host-LOGBOOK_LOGIN[Max-Age]" == 0

# The same cookie from another host under the domain is not our cookie
GET {{app_host}}/v1/auth/google/callback?error=access_denied&state=s
Cookie: ,__Host-LOGBOOK_LOGIN=s.n.v./pilot
HTTP 302
[Asserts]
header "Location" == "/login?error=login_failed"
