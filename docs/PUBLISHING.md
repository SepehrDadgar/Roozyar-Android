# Publishing Roozyar to Google Play, Cafe Bazaar and F-Droid

Do these once, in this order. Items marked **You** need a decision or an account that only you can set up.

## 0. Before the first release

1. **You: choose a license.** F-Droid only lists open-source apps, and a public repo without a license is not open source. Add a `LICENSE` file (GPL-3.0-or-later, Apache-2.0 and MIT are common choices) and put its SPDX id in `fdroid/com.sepehr.roozyar.yml`.
2. **You: confirm the package name.** The app id is `com.sepehr.roozyar` (set in `app/build.gradle.kts`). It can never change after the first upload to any store, and the three stores must use the same one. The Kotlin package stays `com.sepehr.timebox` on purpose; that is separate.
3. **Rename the GitHub repository** from `Daymark-Android` to something like `Roozyar-Android`, then update the URLs in `fdroid/com.sepehr.roozyar.yml` and `README.md`.
4. **You: add your contact email** to `PRIVACY.md` and host it at a public URL (GitHub renders it). Play and Bazaar ask for a privacy policy link because the app can read the calendar.
5. **Make real screenshots.** Put 2 to 8 phone screenshots in `fastlane/metadata/android/fa/images/phoneScreenshots/` (and `en-US`), named `1.png`, `2.png`, and so on. Persian first: Dashboard, Calendar, Time Box, Insights, Settings. The icon and feature graphic are already in `fastlane/metadata/android/*/images/`.
6. Build and test on a real phone (the project has not been compiled yet in the environment it was written in). Check: both languages, switching language in Settings, RTL layouts in every tab, the timer notification, the calendar permission flow.

## 1. Create the release key (keep it forever)

```bash
keytool -genkeypair -v -keystore roozyar-release.jks -alias roozyar \
  -keyalg RSA -keysize 4096 -validity 10000
```

Back it up somewhere safe. Losing it means you can never update the app on the stores that rely on it. Never commit it.

Local release build: create `keystore.properties` next to `settings.gradle.kts`:

```
storeFile=roozyar-release.jks
storePassword=...
keyAlias=roozyar
keyPassword=...
```

then run `./gradlew :app:assembleRelease :app:bundleRelease`. Outputs: `app/build/outputs/apk/release/` and `app/build/outputs/bundle/release/`.

CI release: add repository secrets `RELEASE_KEYSTORE_BASE64` (`base64 -w0 roozyar-release.jks`), `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`, then push a tag such as `v1.0.0`. The workflow uploads the signed APK, AAB and R8 mapping file.

For each new release raise `versionCode` (and `versionName`) in `app/build.gradle.kts` and add `fastlane/metadata/android/<lang>/changelogs/<versionCode>.txt`.

## 2. Cafe Bazaar

- Create a developer account at the Bazaar developer panel and add the app with the package name `com.sepehr.roozyar`.
- Upload the signed **APK**, or use an **AAB**. For an AAB, Bazaar has you sign the bundle with their open-source bundle signer and upload the resulting `.bin`; every later release must use the same signature and a higher version code. See Bazaar's [app bundle guide](https://developers.cafebazaar.ir/en/guidelines/app_bundle/).
- Paste the Persian title, short and full description from `fastlane/metadata/android/fa/`, and upload the icon and screenshots. Add the privacy policy link.

## 3. Google Play

- Play requires new apps and updates to target Android 16 (API 36) from 31 August 2026. The project already targets 36.
- Upload the signed **AAB**. Bundle language splitting is turned off in `app/build.gradle.kts` so the in-app language switch keeps working.
- Declarations the Play Console will ask for:
  - **Foreground service, type "special use"** for the focus timer. Use the description already in the manifest: a user-started focus and break timer that keeps counting until the user finishes it.
  - **Data safety:** no data collected or shared. Calendar events are read on the device and not sent anywhere. No internet permission.
  - **Privacy policy URL** (calendar permission).
  - Content rating questionnaire, target audience, app category (Productivity or Education).
- Listing text: `fastlane/metadata/android/*/`. Add Persian (fa) as a second listing language.
- New personal developer accounts may need a closed test with testers before production. Check the current rule in the Console.
- Developer registration and payments from Iran are restricted by Google. If you cannot register yourself, you need an eligible account holder; check Google's current rules before you pay anything.

## 4. F-Droid

F-Droid builds the app from source and signs it with its own key, so you do not upload an APK.

1. Make the GitHub repository public, with the license, the `fastlane/` folder, `gradlew` and the wrapper jar, and a tag `v1.0.0` on the release commit.
2. Fork `https://gitlab.com/fdroid/fdroiddata`, copy `fdroid/com.sepehr.roozyar.yml` to `metadata/com.sepehr.roozyar.yml`, fill the license, and open a merge request.
3. Reviewers check that the app builds with only free dependencies. Roozyar uses AndroidX, Compose, Room and WorkManager, no Google services, no tracking and no internet permission.
4. The listing text, icon and screenshots come from `fastlane/metadata/android/`. See F-Droid's [quick start guide](https://f-droid.org/docs/Submitting_to_F-Droid_Quick_Start_Guide/).

Because F-Droid signs with its own key, the F-Droid build and the Play/Bazaar builds cannot update each other. That is normal; tell users to pick one source. You can later ask F-Droid for reproducible builds to publish your own signature.

## Checklist

- [ ] License added
- [ ] Repository renamed and public
- [ ] Contact email in `PRIVACY.md`, policy hosted
- [ ] Screenshots added (fa and en-US)
- [ ] Tested on a phone, both languages
- [ ] Release key created and backed up
- [ ] Tag `v1.0.0` pushed, signed APK and AAB built
- [ ] Bazaar, Play and F-Droid submissions made
