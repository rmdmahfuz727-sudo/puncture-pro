# Google authentication + Supabase setup

**Ordinary app login is Google-only.** The old Supabase project configuration,
anon-key, Gradle-command and terminal setup screen is not shown. Password login
methods remain in `SupabaseClient` only for backwards compatibility and are not
wired to the app login UI.

## Chosen Android implementation

Official supported stack:

- AndroidX **Credential Manager** (`androidx.credentials:credentials`,
  `credentials-play-services-auth`)
- `com.google.android.libraries.identity.googleid:googleid`
- `GetGoogleIdOption` with `setFilterByAuthorizedAccounts(false)`,
  `setAutoSelectEnabled(false)`, `setServerClientId(WEB_CLIENT_ID)`, and a
  **SHA-256 hashed nonce** sent to Google; the raw nonce is passed to Supabase
- `GoogleIdTokenCredential.idToken`
- Supabase Google ID-token endpoint `POST /auth/v1/token?grant_type=id_token`
  body `{ provider: "google", id_token, nonce }`, equivalent to supported
  `signInWithIdToken(provider: google, token, nonce)`; no email-only login
- Supabase access + refresh tokens in **EncryptedSharedPreferences**, refresh
  with `refresh_token`, persistent restoration, expired session re-auth
- logout + Credential Manager `clearCredentialState`; account switching clears
  local session/cache, calls Supabase logout, and requests a fresh account

No Google **client secret**, Supabase **service-role key**, Google refresh token,
or backend API secret is stored in Android. The only embedded cloud key is the
Supabase **anon/publishable key**, plus a non-secret Google **web client id**.

## Google Cloud Console

1. Create/select a Google Cloud project; configure OAuth consent.
2. Create a **Web application OAuth client**. Add Supabase callback
   `https://<project-ref>.supabase.co/auth/v1/callback` as an authorized redirect
   URI. Save its **Client ID + Client secret**. The secret goes only into
   Supabase's Google provider configuration, never into the APK.
3. Create an **Android OAuth client** for each tested package + signing cert:
   - `com.puncturepro.shop`
   - `com.puncturepro.shop.debug` if testing debug
   - `com.puncturepro.owner` / `.owner.debug` only if using owner edition
   - package name + **SHA-1** (debug `~/.android/debug.keystore`, or release
     keystore); release builds need release-certificate entries
4. The Android client id itself need not be placed in AndroidManifest. Credential
   Manager uses the **Web client id** as `serverClientId`, and the Android client
   ties your package + SHA to Google. Supabase Google `authorized client IDs`
   should include applicable Android + web client ids if your project requires
   audience allowlisting.

## Supabase

1. **Authentication → Providers → Google**: enable Google. Set Web client id +
   secret. Add applicable native client ids as supported by your Supabase
   version. Save.
2. **URL configuration**: Site URL + redirect URLs. Android Credential Manager
   ID-token sign-in does not need an app browser redirect, but add
   `puncturepro://invite`, `puncturepro://invitation`, and `puncturepro://auth`
   if you use invitation/browser links. Supabase Google OAuth web flows need
   Supabase `/auth/v1/callback` in Google and appropriate app return URLs in
   Supabase.
3. Apply migrations in order, including `0005_google_auth_invitations.sql`.
4. Email confirmation is irrelevant for Google sign-in; Google supplies a
   verified account. You do not need password email/SMTP for Google-only testing.
5. Keep Google provider `skip_nonce_check` false where supported. Nonce must match.

## Build configuration

```bash
./gradlew :app:assembleShopRelease \
  -PSUPABASE_URL="https://<project-ref>.supabase.co" \
  -PSUPABASE_ANON_KEY="<anon-or-publishable-key>" \
  -PGOOGLE_WEB_CLIENT_ID="<web-client-id>.apps.googleusercontent.com"
```

CI can inject `SUPABASE_URL`, `SUPABASE_ANON_KEY`, `GOOGLE_WEB_CLIENT_ID`.
No value should be committed.

## Real-device verification checklist

We cannot verify Google OAuth or Supabase cloud in this environment without real
Google Cloud + Supabase credentials + an Android device. On a real phone test:

- first-time login, existing account login, cancelled picker, account chooser
- no account, network offline, invalid OAuth package/certificate, invalid or
  mismatched `GOOGLE_WEB_CLIENT_ID`, Supabase provider disabled, bad secret
- session kill + restart restoration; access-token refresh; expired session;
  secure logout; account switching; verified email binding
- create shop; return sign-in returns same shop; no duplicates; optional fields
- employee invitation matching Google email; wrong account rejection; claim;
  permissions; revoke pending; disable accepted employee; expired/reused invite
- two owner phones + shop phone + web; offline/reconnect; sales, payments,
  customers, expenses, products, inventory, reports synchronization

## Invitation links

Android registers `puncturepro://invite/<invitation-id>` and
`puncturepro://invitation/<invitation-id>`. The app prefills invitation code.
Security does not rely on link secrecy: the server checks the high-entropy id,
invitation status/expiry, matching **Supabase-verified Google email**, tenant,
and hard-codes `role=employee`. Links can always be pasted as a code.
