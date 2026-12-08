# Releasing

## Android release signing

```bash
keytool -genkeypair -v -keystore puncturepro.jks -alias puncturepro \
  -keyalg RSA -keysize 4096 -validity 10000
```

`~/.gradle/gradle.properties` (never in the repo):

```properties
PUNCTUREPRO_STORE_FILE=/absolute/path/puncturepro.jks
PUNCTUREPRO_STORE_PASSWORD=...
PUNCTUREPRO_KEY_ALIAS=puncturepro
PUNCTUREPRO_KEY_PASSWORD=...
```

Wire into `android/app/build.gradle.kts`:

```kotlin
val storeFile = project.findProperty("PUNCTUREPRO_STORE_FILE") as String?
if (storeFile != null) {
    signingConfigs.create("release") {
        this.storeFile = file(storeFile)
        storePassword = project.findProperty("PUNCTUREPRO_STORE_PASSWORD") as String?
        keyAlias = project.findProperty("PUNCTUREPRO_KEY_ALIAS") as String?
        keyPassword = project.findProperty("PUNCTUREPRO_KEY_PASSWORD") as String?
    }
    buildTypes.getByName("release").signingConfig = signingConfigs.getByName("release")
}
```

Build artifacts (both flavors, APK + AAB):

```bash
cd android
./gradlew :app:assembleShopRelease :app:assembleOwnerRelease \
          :app:bundleShopRelease :app:bundleOwnerRelease \
  -PSUPABASE_URL="https://<ref>.supabase.co" \
  -PSUPABASE_ANON_KEY="<anon-key>"
```

Only the **anon** key is embedded. Never the service-role key.

CI (`.github/workflows/android.yml`) builds all four combinations per flavor and
uploads artifacts; add `SUPABASE_URL` / `SUPABASE_ANON_KEY` repo secrets for
wired builds.

## Play Store checklist

- App name: **Puncture Pro Shop** / **Puncture Pro Owner**.
- `versionCode` increment per upload; `versionName` semver.
- Package ids `com.puncturepro.shop` / `com.puncturepro.owner`.
- `minSdk 26`, `targetSdk 36`, `compileSdk 37`.
- Permissions: internet, network state, vibrate, POST_NOTIFICATIONS. None of the
  forbidden permissions are used.
- Data safety declaration: collects shop business data, payments ledger,
  customers; stored in your Supabase project; no ads; no service-role key.
- Screenshots 1080×2400; feature graphic; adaptive icon; `proguard-rules` kept.
- Web dashboard deployed (Vercel/Netlify/Cloudflare Pages/GitHub Pages) with
  `VITE_SUPABASE_URL` + `VITE_SUPABASE_ANON_KEY`.
- Supabase: apply migrations in order; deploy `admin-create-employee`; set
  `SUPABASE_SERVICE_ROLE_KEY` as a **function secret**; enable email auth;
  configure SMTP; set RLS verification; run `supabase/tests`.
- Backups: Supabase automated backups on; periodic `backup` screen snapshot;
  restore verified with `restoreFromCloud`.
