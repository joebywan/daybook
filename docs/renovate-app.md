# Renovate's GitHub App

`renovate.yml` runs Renovate on a GitHub App's token when the app is set up, else on the `RENOVATE_TOKEN` PAT. Both
tokens' pushes trigger CI. Runs started by the PAT belong to the owner, so GitHub emails the owner whenever one fails, and
the first run on every Gradle bump cannot pass until the checksums job commits (`ci.yml` cancels it; the checksums commit,
pushed by the app too, gets the run that counts). Runs started by the app email nobody.

## Setting it up (owner only)

1. GitHub > Settings > Developer settings > GitHub Apps > New GitHub App.
   - Name: anything free, e.g. `daybook-renovate`. Homepage URL: the repo.
   - Webhook: untick Active.
   - Repository permissions: Contents, Pull requests, Issues, Commit statuses and Workflows read and write; Checks read
     (Metadata read is added for you). Workflows is what lets it update `.github/workflows/`.
   - Where can this app be installed: Only on this account.
2. Create it, note the **Client ID**, and under Private keys generate one (a `.pem` downloads).
3. Install App > your account > Only select repositories > `daybook`.
4. In the repo: Settings > Secrets and variables > Actions:
   - Variables: `RENOVATE_APP_CLIENT_ID` = the Client ID.
   - Secrets: `RENOVATE_APP_PRIVATE_KEY` = the whole `.pem` file. Then delete the downloaded file.
5. Actions > Renovate > Run workflow, and check the run's "Fail unless Renovate finished" step is green.

Once a run has passed on the app, the `RENOVATE_TOKEN` secret is no longer used and can be deleted (and the PAT revoked).
