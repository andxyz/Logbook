# Google sign-in in prod

This file is the second of three. The code is done (`planning/11a-login-local-dev.md`). This file has the work that
only a person can do before prod has a login. `planning/11c-login-ui-components.md` has the design of the page.

## Status

- [ ] 1. 2-step verification is on for the Workspace
- [ ] 2. The `logbook-prod` project
- [ ] 3. The consent screen of `logbook-prod`
- [ ] 4. The OAuth client of `logbook-prod`
- [ ] 5. The client ID and the secret in Vault
- [ ] 6. The access log of the proxy
- [ ] 7. The first deploy, and one sign-in
- [ ] 8. Staging, when it is first deployed

## Context

Prod has no login before this work. From the commit "The config and the secrets of the Google login, for every
environment" on, the app does not boot in `prod` or `staging` without the client ID and the secret of a Google OAuth
client. So steps 1 to 5 come before the first deploy that has this commit.

Prod has a Google Cloud project of its own, `logbook-prod`. A laptop then never holds the prod secret, and Google's
policy asks for one project for each deployment tier.

What the app reads in `prod`:

| Config key                     | Variable                   | Value                                                     | From                    |
|--------------------------------|----------------------------|-----------------------------------------------------------|-------------------------|
| `auth.google_redirect_uri`     | `APP_GOOGLE_REDIRECT_URI`  | `https://app.logbook.andxyz.com/v1/auth/google/callback`  | `application-prod.toml` |
| `auth.google_workspace_domain` | `APP_GOOGLE_DOMAIN`        | `andxyz.com`                                              | `application.toml`      |
| A secret                       | `APP_GOOGLE_CLIENT_ID`     | The client ID of `logbook-prod`                           | Vault                   |
| A secret                       | `APP_GOOGLE_CLIENT_SECRET` | The secret of `logbook-prod`                              | Vault                   |

Steps 1 to 5 are in the Google consoles and in Vault. Step 7 needs the DNS record of `app.logbook.andxyz.com`,
because Google sends the browser to that address.

## What you sign in to

| Where                                                    | Account                                 | What it is for                                              |
|----------------------------------------------------------|-----------------------------------------|-------------------------------------------------------------|
| Google Admin console, <https://admin.google.com>         | A super administrator, `you@andxyz.com` | Manages the Workspace: its people and the services they get |
| Google Cloud console, <https://console.cloud.google.com> | The same account                        | Holds the project, the consent screen and the OAuth client  |
| The production Vault                                     | An operator token                       | Gives the Kotlin app the client ID and the secret           |

Use the Workspace account in both consoles. A Gmail account has no organization, so it cannot choose `Internal` below.
An `Internal` app needs no review by Google.

## 1. Turn on 2-step verification (Admin console)

1. Sign in to <https://admin.google.com>. It opens only for an administrator account.
2. In `Security` > `Authentication` > `2-step verification`, turn it on for everyone. Google is the only way into prod.
3. In `Directory` > `Users`, check that each person who needs prod has an `@andxyz.com` account.

## 2. Make the project (Cloud console)

1. Sign in to <https://console.cloud.google.com> with the same account.
2. Open `Manage resources` and click `Create project`. Name it `logbook-prod`.
3. In `Parent resource`, choose `andxyz.com`, not `No organization`. If the page says that you do not have the
   `resourcemanager.projects.create` permission, a super administrator opens `IAM & Admin` > `IAM` for `andxyz.com`
   and gives your account the roles `Organization Administrator` and `Project Creator`.

## 3. Set up the consent screen

1. Select `logbook-prod` in the project picker.
2. Open `Google Auth Platform` > `Branding` and click `Get started`.
3. `App Information`: the name `Logbook`, and your address as the support email.
4. `Audience`: choose `Internal`. If you cannot, the project is not in your organization. Go back to step 2.
5. `Contact Information`: your address.
6. `Finish`: agree to the user data policy, click `Continue`, then `Create`.
7. On the `Branding` page, add `andxyz.com` to `Authorized domains`.

Leave `Data Access` empty. An app for your own Workspace does not list its scopes.

## 4. Make the OAuth client

1. Open `Clients`, click `Create client` and choose `Web application`.
2. Leave `Authorized JavaScript origins` empty.
3. Paste this address into `Authorized redirect URIs`. Google compares every character:

   ```text
   https://app.logbook.andxyz.com/v1/auth/google/callback
   ```

4. Click `Create`. Copy the client ID and the secret at once, because Google shows the full secret only this time.

- A change here can take from 5 minutes to a few hours to work.
- Google deletes a client that nobody uses for six months. It sends an email 30 days before.

## 5. Put the values in Vault

The values go in the Vault secret that has the database password, `secret/logbook/prod`. Copy the secret of
`logbook-prod` to the clipboard, then run this command. `pbpaste` keeps the secret out of the shell history and adds
no line break to it:

```shell
pbpaste | vault kv patch -mount=secret logbook/prod \
  APP_GOOGLE_CLIENT_ID=<the client ID of logbook-prod> APP_GOOGLE_CLIENT_SECRET=-
```

Then check the client ID. Do not print the secret:

```shell
vault kv get -mount=secret -field=APP_GOOGLE_CLIENT_ID logbook/prod
```

## 6. Keep the login code out of the access log

The proxy that ends TLS must not log the query string of `/v1/auth/google/`. It holds the login code and the email.

## 7. Deploy, and sign in one time

1. Check that `app.logbook.andxyz.com` goes to prod.
2. Deploy. If a secret is missing, the app stops at boot, and its log names the secret.
3. Open `https://app.logbook.andxyz.com/login`.
4. Start a login and cancel at Google. The login page shows its message.
5. Sign in with an `@andxyz.com` account. The app shows "Signed in."
6. Sign out. The app shows "Not signed in."
7. Pick a Gmail account at Google. Google refuses it with `org_internal`.

## 8. Staging

Staging does not boot until it has a client of its own. When you first deploy staging:

1. Do steps 2 to 4 for a project with the name `logbook-staging`. Its redirect URI is the staging host and the path
   `/v1/auth/google/callback`.
2. Put the client ID and the secret in the Vault secret `secret/logbook/staging`, as in step 5.
3. Set `APP_GOOGLE_REDIRECT_URI` to that redirect URI. Staging has no default for it.

## When a login fails

| What you see                          | Cause                                                                                  |
|---------------------------------------|----------------------------------------------------------------------------------------|
| The app stops at boot                 | A secret is not in Vault. The log names it                                             |
| `redirect_uri_mismatch` at Google     | The address is not in the client, or the change does not work yet                      |
| `org_internal` at Google              | The account is not in the Workspace, for example a Gmail account                       |
| `invalid_client` at Google            | The client ID in Vault is wrong                                                        |
| `admin_policy_enforced` at Google     | A Workspace setting: `Security` > `Access and data control` > `API controls`           |
| Our login page with an error          | The app log has the reason. `token_request_failed` can be a wrong client secret        |

## Two jobs by hand, later

- A person leaves the Workspace: delete their rows in `api_tokens`. Google stops the login, but a token works until its
  end date.
- An old address goes to a new person, whose login then fails: change only the `email` of the old row. Never change its
  `google_subject`, or the new person gets the logbooks of the old one.

## Sources

- Google, redirect URI rules, secrets and unused clients: <https://support.google.com/cloud/answer/15549257>
- Google, user types: <https://support.google.com/cloud/answer/15549945>. Branding and review:
  <https://support.google.com/cloud/answer/15549049>
- Google, consent screen steps: <https://developers.google.com/workspace/guides/configure-oauth-consent>
- Google, one project for each tier: <https://developers.google.com/identity/protocols/oauth2/policies>
- Google Cloud, the organization: <https://docs.cloud.google.com/resource-manager/docs/creating-managing-organization>
