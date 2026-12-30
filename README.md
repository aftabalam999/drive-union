# Drive Union

An Android app that joins several Google Drive accounts into one view.

**[Download the app (APK)](https://github.com/aftabalam999/drive-union/raw/main/downloads/drive-union.apk)** · [Privacy policy](store/privacy-policy.md)

To install: open the downloaded file on an Android phone and allow installing from this source. At sign-in Google shows "Google hasn't verified this app": tap Advanced, then continue.

- Sign in with a primary Google account, then add more with "Add another Google account".
- The home screen shows the combined storage (3 free accounts = 45 GB) and each account's share.
- An upload goes to the first account, primary first, that has room for the file; a nearly full
  account is skipped and the next one is used. The rule is `core/Placement.kt`, tested in `PlacementTest`.
- Browse, search, open, create folders and move files to trash across all accounts.

There is no server. The phone talks to Google Drive directly with tokens from Google Play services;
the only thing stored is the list of connected emails, on the phone.

## Google Cloud setup (needed before sign-in works)

In the Google Cloud project:

1. Enable the **Google Drive API**.
2. OAuth consent screen: add the scope `https://www.googleapis.com/auth/drive`. While the app is in
   "Testing", add each tester's Gmail address as a test user.
3. Credentials → Create OAuth client ID → **Android**, package `com.driveunion.application`, and the
   SHA-1 of the key the APK is signed with (`./gradlew signingReport`). One Android client per key:
   debug key, upload key, and the Play app-signing key from Play Console.

Nothing is pasted into the code: Google matches the app by package name and SHA-1.

## Build

    ./gradlew testDebugUnitTest assembleDebug

## Known limits

- One file cannot be split across accounts; it needs one account with enough free space.
- Each account's 15 GB is shared with Gmail and Google Photos.
- Uploads run while the app is open (no background upload yet).
- Files open in the Drive app or browser; there is no in-app download or move between accounts yet.
- "Shared with me" files are not listed.

## Testing on a phone over USB

Needs Android platform-tools (`adb`) and USB debugging turned on in the phone's developer options.

    adb devices                                  # the phone must show as "device"
    adb install -r downloads/drive-union.apk     # the signed build from this repo
    adb shell monkey -p com.driveunion.application 1 # open the app
    adb logcat -d -t 500 | grep -i -E "driveunion|AndroidRuntime|GoogleAuth"

To check by hand: sign in, add a second account, combined storage total, file list, search,
upload of a small file (lands in the primary account), new folder, move to trash.
Not yet verified on a real device as of 0.1.2.

To rebuild a signed APK, unzip the private key file into `release-keys/` (never commit it);
without it `./gradlew assembleDebug` still works, but its fingerprint differs from the one
registered in Google Cloud, so sign-in will fail.
