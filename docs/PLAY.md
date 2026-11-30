# Publishing on Google Play

## 1. Developer account
1. Sign up at https://play.google.com/console/signup as a personal account and pay the one-time fee.
   Developer name: **Tinkerr Labs**. Contact email: tinkerr.labs@gmail.com.
2. Verify your identity, contact details and, if asked, an Android device in the Play Console app.

## 2. Create the app
Play Console > Create app: name **Rainerr Weather**, app, free. Accept the declarations.

## 3. Signing key (before the first upload)
Test and release > App integrity > Play app signing: choose to use your own existing key, download Google's
tool and encryption key from that page, and run the command it shows on `rainerr.jks`.
This keeps the Play and GitHub versions signed alike. It cannot be changed after the first release.

## 4. Bundles
GitHub > Actions > **Play bundles** > Run workflow, enter the version, download the `play-bundles` artifact.

## 5. Internal test
Test and release > Testing > Internal testing: upload the phone bundle, add testers' emails, roll out.
Add the Wear OS form factor (Advanced settings > Form factors) and upload the watch bundle to its track.

## 6. App content
- Privacy policy: https://github.com/Ihnatov-yuri/rainerr/blob/main/docs/PRIVACY.md
- Ads: none. App access: no sign-in needed.
- Content rating questionnaire, target audience (13 and over), news app: no, government app: no.
- Data safety: location (approximate and precise) leaves the device, for app functionality only, optional,
  encrypted in transit. Check each answer against Google's definitions of "collected" and "shared".

## 7. Store listing
Text is below. Graphics: 512x512 icon, 1024x500 feature graphic, at least 2 phone screenshots and 1 square
watch screenshot (see docs/screenshots).

**Short description** (80 characters at most)

> Know when rain starts and how sure the forecast is. Widgets, rides, Wear OS.

**Full description**

> Rainerr tells you when the rain starts and how sure the forecast is.
>
> - The best weather model for your place, 14 days ahead
> - Rain timing in 15-minute steps and a radar map
> - Agreement between 7 independent models
> - Motorcycle ride planner with the weather along your route
> - Rain alerts, a daily summary and home screen widgets
> - Wear OS app with a tile and complications
>
> Free and non-commercial: no ads, no tracking, no account.
> Weather data by Open-Meteo.com and MET Norway (CC BY 4.0). Radar by RainViewer. Map data © OpenStreetMap contributors.

## 8. Closed test, then production
A new personal account needs a closed test with at least 12 testers opted in for 14 days in a row.
Then apply for production access on the Dashboard, and promote the release to production.
