# Pettagam

An offline-first Android app for your money: spending and income, bank accounts, cards, loans, investments (FD, RD, chit
funds, mutual funds, gold, PPF and more), budgets and goals. Reads bank SMS on the phone, answers questions with an AI
assistant (your own key, typed or spoken), and backs up to your own Google Drive or an encrypted file. No account, no server.

Native Kotlin with Jetpack Compose. Android 8+. App id `com.pettagam.app`.

## Build

    export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
    ./gradlew :app:testDebugUnitTest
    ./gradlew :app:assembleDebug          # "Pettagam Dev": installs beside the real app, with its own data
    ./gradlew :app:assembleRelease        # app/build/outputs/apk/release/app-release.apk

Releases are signed with the key described in `~/Documents/Pettagam-keys` (never in git; back it up). Without it, builds use the
machine's debug key and can't update an installed release. Raise `versionCode` in `app/build.gradle.kts` for each release.

Needs the Android SDK (platform 37) and a `local.properties` with `sdk.dir=…`, which Android Studio writes for you.

## Layout (`app/src/main/java/com/pettagam/app`)

| | |
|---|---|
| `screens/`, `components/`, `ui/`, `theme/`, `nav/` | Compose screens, shared pieces, the design kit, navigation |
| `db/` | SQLite: schema and migrations, queries, live queries |
| `sms/`, `quickadd/` | Bank SMS parser, import, and the pop-up card for a new alert |
| `ai/`, `voice/` | Assistant: lookups, reports, drafts, providers (Claude, OpenAI-compatible), speech |
| `sync/` | Google Drive backup and field-by-field merge, encrypted backup files |
| `lib/`, `reports/`, `budget/`, `reminders/`, `security/` | Money maths, report queries, budgets, reminders, app lock |

Change the schema by appending a step in `db/Schema.kt`; never edit or reorder one that has shipped.

## Google Drive backup

Needs an Android OAuth client in Google Cloud for the app id above and the SHA-1 of the signing key
(`./gradlew :app:signingReport`), with the `drive.appdata` scope on the consent screen.

## Gmail import

Reads payment emails from the banks of your own accounts (More → Gmail), through the same review as bank SMS. Needs, in the same
Google Cloud project: the Gmail API turned on, the `gmail.readonly` scope under Data Access, and an Android OAuth client per app id
(`com.pettagam.app`, `com.pettagam.app.dev`) with that build's SHA-1. `gmail.readonly` is a restricted scope: unverified, it works for
up to 100 people who accept Google's warning; "Testing" status signs them out after 7 days, so publish the app there.

## The earlier app

The first version was an Expo / React Native app. Its code is on the `expo-backup` branch. Its backup files still restore here
(`ExpoBackupTest` checks this).
