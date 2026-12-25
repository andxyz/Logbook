# The login page of the app is prerendered: the heading and the form are in the HTML. The button waits for the runtime
GET {{app_host}}/login
HTTP 200
[Asserts]
header "Content-Type" == "text/html; charset=UTF-8"
header "Cache-Control" == "no-cache"
header "Content-Security-Policy" == "frame-ancestors 'none'; base-uri 'none'; object-src 'none'; form-action 'self'"
header "X-Content-Type-Options" == "nosniff"
header "Vary" == "Accept-Encoding"
xpath "string(//meta[@name='logbook-app']/@content)" == "app"
xpath "string(//h1)" == "Sign in to Logbook"
xpath "string(//form//label)" == "Work email (optional)"
xpath "string(//form//input/@type)" == "email"
xpath "string(//form//button)" == "Sign in with Google"
xpath "boolean(//form//button/@disabled)" == true

GET {{app_host}}/login/
HTTP 200
[Asserts]
xpath "string(//h1)" == "Sign in to Logbook"

# Every other app path is the shell of the single-page app
GET {{app_host}}/
HTTP 200
[Captures]
start_script: regex "import\\(\"(/_app/immutable/entry/start\\.[^\"]+)\"\\)"
[Asserts]
header "Cache-Control" == "no-cache"
xpath "string(//meta[@name='logbook-app']/@content)" == "app"
xpath "string(//meta[@http-equiv='content-security-policy']/@content)" contains "script-src 'self' 'sha256-"

GET {{app_host}}/pilot/lb_123
HTTP 200
[Asserts]
xpath "string(//meta[@name='logbook-app']/@content)" == "app"

GET {{app_host}}/settings
HTTP 200
[Asserts]
xpath "string(//meta[@name='logbook-app']/@content)" == "app"

# A file with a hash in its name can stay in a cache, and it comes compressed
GET {{app_host}}{{start_script}}
Accept-Encoding: br
HTTP 200
[Asserts]
header "Content-Type" == "text/javascript; charset=UTF-8"
header "Cache-Control" == "public, max-age=31536000, immutable"
header "Content-Encoding" == "br"
header "Vary" == "Accept-Encoding"

GET {{app_host}}/robots.txt
HTTP 200
[Asserts]
body contains "Disallow: /"

# The admin app has the paths under /admin
GET {{app_host}}/admin
HTTP 200
[Asserts]
xpath "string(//meta[@name='logbook-app']/@content)" == "admin"

GET {{app_host}}/admin/users/7
HTTP 200
[Asserts]
xpath "string(//meta[@name='logbook-app']/@content)" == "admin"

# The public site is prerendered
GET {{www_host}}/
HTTP 200
[Asserts]
xpath "string(//meta[@name='logbook-app']/@content)" == "www"
xpath "string(//h1)" == "Logbook"

# The redirect to the app host keeps the port and the query
GET {{www_host}}/login?return_to=/pilot
HTTP 302
[Asserts]
header "Location" == "{{app_host}}/login?return_to=/pilot"

GET {{www_host}}/no-such-page
HTTP 404
[Asserts]
header "Content-Type" == "text/html; charset=UTF-8"
xpath "string(//h1)" == "Page not found"

# What is not a page keeps the problem 404
GET {{app_host}}/v1/nope
HTTP 404
[Asserts]
header "Content-Type" contains "application/problem+json"
jsonpath "$.code" == "not_found"

GET {{app_host}}/_app/immutable/nope.js
HTTP 404
[Asserts]
header "Content-Type" contains "application/problem+json"
header "Cache-Control" not exists

GET {{app_host}}/login.html
HTTP 404
[Asserts]
jsonpath "$.code" == "not_found"
