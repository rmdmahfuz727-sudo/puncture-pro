# Setup

This guide takes a fresh machine to a running PUNCTURE PRO installation. There are
three parts: the Supabase backend, the Android apps, and the web dashboard.

## 1. Supabase project

1. Create a project at [supabase.com](https://supabase.com). Note the **project
   ref**, **URL**, **anon key** and **service_role key** from *Project settings →
   API*. The service-role key is server-only and must never appear in an APK, the
   web bundle, or a commit.
2. Apply the migrations in order. Either link the project with the Supabase CLI:

   ```bash
   supabase link --project-ref <ref>
   supabase db push
   ```

   or paste each file from `supabase/migrations/` (in numeric order) into the SQL
   editor and run it.
3. Verify the install:

   ```bash
   cd supabase/tests && npm install && npm test
   ```

   The suite runs the same SQL against a real PostgreSQL engine and checks
   accounting, permissions and tenant isolation.

### Auth settings

- Email provider: enabled. For a small shop, disable "Confirm email" or the owner
  cannot sign in before verifying; alternatively configure SMTP.
- Minimum password length: 8+.
- Enable refresh-token rotation (default).

### First owner

Open the app (or call `bootstrap_business` as the signed-in user) with a fresh
account. `bootstrap_business` creates the business, the owner profile, default
services and the receipt counter atomically. It refuses to run twice for the same
user.

### Creating employees

Employees are created by the owner from *More → Employees*. The owner sends a
secure, expiring invitation to the employee's own Google account and grants
permissions. The employee signs in with Google and chooses **Accept invitation**
with the code; they join the existing shop rather than creating a new one.
No shared or temporary passwords are used.

The secure `admin-create-employee` Edge Function is retained for legacy/admin
integrations, but it is **not** the ordinary employee onboarding flow. If you
deploy it separately, keep `SUPABASE_SERVICE_ROLE_KEY` in Supabase secrets only.

## 2. Android

Requirements: JDK 17+ (JDK 21 recommended), Android SDK platform 37, build tools
37.

```bash
cd android
./gradlew :app:assembleShopDebug     # shop counter app
./gradlew :app:assembleOwnerDebug    # owner app
```

Both flavors share one codebase. `BuildConfig.EDITION` selects the role gate: the
owner build rejects employee accounts, the shop build refuses owner-only screens.

### Pointing the app at your backend

Credentials are compile-time fields, injected without committing secrets:

```bash
./gradlew :app:assembleShopRelease \
  -PSUPABASE_URL="https://<ref>.supabase.co" \
  -PSUPABASE_ANON_KEY="<anon-key>" \
  -PGOOGLE_WEB_CLIENT_ID="<web-oauth-client-id>.apps.googleusercontent.com"
```

or export `SUPABASE_URL`, `SUPABASE_ANON_KEY`, `GOOGLE_WEB_CLIENT_ID`. If they
are blank, the app shows a polished **Connection error** with retry (a separate
developer checklist in debug builds). Production users are never shown backend
setup instructions, keys or terminal commands; it never fakes a cloud connection.
An already-authenticated cached shop may remain available offline, but new Google
login and cloud sync require a configured deployment.

### Release signing

Create a keystore once and keep it out of git:

```bash
keytool -genkeypair -v -keystore puncturepro.jks -alias puncturepro \
  -keyalg RSA -keysize 4096 -validity 10000
```

Add to `~/.gradle/gradle.properties` (never to the repo):

```properties
PUNCTUREPRO_STORE_FILE=/absolute/path/puncturepro.jks
PUNCTUREPRO_STORE_PASSWORD=...
PUNCTUREPRO_KEY_ALIAS=puncturepro
PUNCTUREPRO_KEY_PASSWORD=...
```

See `docs/RELEASING.md` for the signing wiring and Play Store checklist.

## 3. Web dashboard

```bash
cd web
npm install
cp .env.example .env    # set VITE_SUPABASE_URL and VITE_SUPABASE_ANON_KEY
npm run dev
```

The dashboard uses the same RLS-protected API with the anon key; the owner signs in
with their normal account. Only the anon key is ever shipped to the browser.

## 4. GitHub Actions

`.github/workflows/android.yml` builds debug and release APK + AAB for both
flavors on every push, and runs the backend accounting suite. Add repository
secrets `SUPABASE_URL` and `SUPABASE_ANON_KEY` if you want CI artifacts wired to
your project; without them the builds are offline-mode artifacts.

## Troubleshooting

| Symptom | Fix |
| --- | --- |
| `Unsupported metadata version` from Hilt | keep `ksp("org.jetbrains.kotlin:kotlin-metadata-jvm:2.4.10")` in `app/build.gradle.kts` |
| `minCompileSdk 37` failure | compileSdk must stay 37; the glass libraries require it |
| App says "Connection error" / developer configuration | rebuild with `-PSUPABASE_URL`, `-PSUPABASE_ANON_KEY`, `-PGOOGLE_WEB_CLIENT_ID`; verify Google + Supabase setup in `docs/GOOGLE_AUTH_SETUP.md` |
| Employee cannot sign in to owner app | by design — use the shop app for employee accounts |
