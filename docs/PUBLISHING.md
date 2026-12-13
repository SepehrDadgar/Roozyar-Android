# Publishing Roozyar on F-Droid (and Cafe Bazaar)

F-Droid builds the app from your public source and signs it with its own key, so you never upload an APK there. Cafe Bazaar is optional and needs a signed APK from you.

## 1. Before you submit to F-Droid

1. **Add a license.** F-Droid only lists open-source apps. Create a `LICENSE` file in the repo root and put its SPDX id in `fdroid/com.sepehrdadgar.roozyar.yml` next to `License:`. For GitHub's plain GPL-3.0 template that is `GPL-3.0-only`.
2. **Rename the GitHub repository** from `Daymark-Android` to `Roozyar-Android` (GitHub: repository **Settings > General > Repository name > Rename**). GitHub redirects the old address, but update your local clone with `git remote set-url origin https://github.com/SepehrDadgar/Roozyar-Android.git`. The URLs in `fdroid/com.sepehrdadgar.roozyar.yml`, `PRIVACY.md` and `README.md` already use the new name.
3. **Retake the screenshots** after the next build. The ones in `fastlane/metadata/android/*/images/phoneScreenshots/` were taken before the RTL arrow and duration fixes. Keep file names `1.jpg`, `2.jpg`, and so on, in the order you want them shown.
4. **Test on a phone** in both languages: switch language in Settings, check every tab in right-to-left, run the timer, and try the calendar permission.
5. The app id is `com.sepehrdadgar.roozyar` (in `app/build.gradle.kts`). It can never change after F-Droid publishes it.

Your privacy policy is `PRIVACY.md`. F-Droid does not require one, but it is good to have and links to your issue tracker for questions.

## 2. Tag the release

Raise `versionCode` and `versionName` in `app/build.gradle.kts` for every release and add `fastlane/metadata/android/<lang>/changelogs/<versionCode>.txt`. Then:

```bash
git tag v1.0.0
git push origin v1.0.0
```

F-Droid's recipe builds the commit that tag points to. The GitHub workflow also builds signed files on a tag if you add the signing secrets (only needed for Bazaar or for sharing APKs yourself, see section 4).

## 3. Submit to F-Droid

1. Make the repository public.
2. Create an account on GitLab and fork `https://gitlab.com/fdroid/fdroiddata`.
3. Copy `fdroid/com.sepehrdadgar.roozyar.yml` into your fork as `metadata/com.sepehrdadgar.roozyar.yml` and fill in `License:`.
4. Open a merge request. Reviewers (and a bot) check the build, the license and that every dependency is free software. Roozyar uses AndroidX, Compose, Room and WorkManager, has no Google services and no tracking, and does not request internet access.
5. Fix whatever the review asks for. After the merge the app appears in F-Droid within a few days. The listing text, icon, feature graphic and screenshots come from `fastlane/metadata/android/`. See F-Droid's [quick start guide](https://f-droid.org/docs/Submitting_to_F-Droid_Quick_Start_Guide/).

## 4. Optional: Cafe Bazaar

You need your own release key. Create it once and keep it forever:

```bash
keytool -genkeypair -v -keystore roozyar-release.jks -alias roozyar \
  -keyalg RSA -keysize 4096 -validity 10000
```

Back it up; never commit it. For a local build create `keystore.properties` next to `settings.gradle.kts`:

```
storeFile=roozyar-release.jks
storePassword=...
keyAlias=roozyar
keyPassword=...
```

and run `./gradlew :app:assembleRelease`. For CI, add the repository secrets `RELEASE_KEYSTORE_BASE64` (`base64 -w0 roozyar-release.jks`), `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD` and push a tag.

In the Bazaar developer panel add the app with package name `com.sepehrdadgar.roozyar`, upload the signed APK, and paste the Persian title and descriptions from `fastlane/metadata/android/fa/`. See Bazaar's [developer guides](https://developers.cafebazaar.ir/en/guidelines/app_bundle/).

F-Droid signs with its own key, so the F-Droid and Bazaar builds cannot update each other. Tell users to stay with one source.

## Checklist

- [ ] `LICENSE` added, SPDX id in the F-Droid file
- [ ] Repository renamed to `Roozyar-Android` and public
- [ ] Fresh screenshots committed
- [ ] Tested on a phone, both languages
- [ ] Version bumped, tag pushed
- [ ] Merge request opened on fdroiddata
