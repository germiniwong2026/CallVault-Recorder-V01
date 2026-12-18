# CallVault Recorder

Android application (`com.callvault.warecorder`) configured to detect and locally record incoming and outgoing WhatsApp & WhatsApp Business calls, with automated APK compilation via GitHub Actions.

## Build APK on GitHub

1. Push this directory to a new GitHub repository on the `main` branch.
2. Open the **Actions** tab in your GitHub repository.
3. Wait ~2 minutes for **Build Android APK** to finish, then download `app-debug.apk` from the **Artifacts** section.

## Android Setup After Installing APK

1. Open the app and grant **Microphone** & **Notifications** permissions.
2. Tap **Enable** next to **Accessibility Call Detector** and turn it on in Android Accessibility Settings.
3. Tap **Enable** next to **Notification Access** and allow access for CallVault.
4. On Android 13+, if Android greys out Accessibility for sideloaded APKs, open **Settings → Apps → CallVault Recorder → ⋮ (top right) → Allow restricted settings**.
