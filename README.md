# Majra (مَجْرَى)

Free, ad-free Android downloader (video / audio) for YouTube and most other sites, powered by yt-dlp.
Package: `com.ahmed.majra` · minSdk 24 · UI: Arabic (RTL, default) + English · GPL-3.0.

## Build
Push to GitHub: the workflow in `.github/workflows/build.yml` runs unit tests and builds signed release APKs
(arm64-v8a, armeabi-v7a and universal). Add these repository Secrets for a stable signing key:
`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
Push a tag like `v0.1.0` to publish a GitHub Release with the APKs.

Local build: `gradle wrapper --gradle-version 8.14.3` once, then `./gradlew :app:assembleDebug`.

## Settings you must edit
`app/src/main/java/com/ahmed/majra/AppConfig.kt` — your GitHub user name and optional contact links.

## Changing the database
Bump `version` in `Db.kt`, add a `Migration` to `Migrations.ALL`, commit the new JSON in `app/schemas`.

## License file
Create `LICENSE` from GitHub's template: Add file → Create new file → name it `LICENSE` → "Choose a license template" → GPL-3.0.
