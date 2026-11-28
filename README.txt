android-app/  : TikInbox Android app (project.py + generated sources + .github/workflows/build.yml).
                Upload to GitHub; Actions builds the APK (Artifacts > TikInbox).
worker/worker.js : Cloudflare Worker (5al analytics page). Needs: CLIENT_KEY (text), CLIENT_SECRET (secret),
                D1 binding named DB, cron trigger "0 * * * *". Open /login once to authorize.
