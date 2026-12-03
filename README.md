# Volley Keeper for Android

**Version 1.0.6** is available as source code. Follow the steps below to build and install it with Android Studio. See [GitHub Releases](https://github.com/RichardWu2168/volleyball-scorekeeper/releases) for release notes and source archives.

Record points offline and export one JSON per volleyball set for the Windows Volleyball Scoreboard batch exporter. The DJI camera and the phone operate independently.

## Install on your phone

1. Install Android Studio and open this folder as a project. Let Studio sync Gradle and install Android SDK Platform 35 and the build tools if prompted. The project supports Android 8.0 or later.
2. Enable USB debugging in your phone's Developer options, connect it to Windows with a data-capable USB cable, and approve the connection on the phone.
3. Choose your phone in Android Studio and click **Run**. The app can run offline after installation.
4. To build a debug APK without a connected phone, run **gradlew.bat assembleDebug** from this folder once the SDK is configured. The APK is written to **app/build/outputs/apk/debug/**.

See [Android's guide to running apps on a phone](https://developer.android.com/studio/run/device).

## Record and export a set

1. Choose **New Set** and enter **Our Team**, **Opponent**, the game number, and the sets each team has won before this set. Leave the JSON filename blank to use the current date and the format **yyyy_MM_dd_Game1_Opponent_Set1.json**, or enter your established filename. Use **Set Up Next Set** to carry forward the teams and set totals.
2. Start recording on the DJI. Tap **Mark Camera Start** on the phone as soon as practical.
3. Tap **Start Scoring**, then tap the winning team's score button after each rally. **Swap Sides** moves the score panels to match the court. The opponent still supplies the generated filename, and team identities stay the same in JSON. **Undo Last Point** removes a mistaken tap and its timestamp. Points are saved as you go, and you can reopen a set from **Saved Sets**.
4. Tap **Finish Set**. Use **Sync Adjustment** if needed. A positive adjustment moves all recorded points later in the clip, and a negative adjustment moves them earlier. The starting score stays at the beginning.
5. Tap **Export JSON**, choose **Downloads** in Android's save picker, and save the file. Copy the JSON to your match folder on Windows alongside the DJI MP4. Set the JSON's **video_file** to the matching MP4 filename, then add the JSON to **Batch Generate Videos**.

The score clock starts at the camera marker. Waiting to start scoring or locking the phone does not shorten the exported timestamps. If Android restarts during a set, you can finish and export points saved before the restart. Use a fresh camera marker and a new set for continued recording.

To remove a set from the phone app, open it from **Saved Sets**, tap **Delete Saved Set**, and confirm. Use your file manager to delete exported JSON copies.

## Record interruptions

After marking the camera start, tap **Start Break** when play stops and **Resume Play** near the restart. You can set the category during the break or edit and delete entries under **Review Breaks**. Scoring is disabled while a break is open. Review missing end times before trimming on Windows.

The same set JSON contains both scoring events and the breaks list. Sync Adjustment shifts both. Breaks marked before **Start Scoring** are identified as pre-game.

## Credit

The live two-team scorekeeping and undo workflow is adapted from [Volleyball Autopilot](https://github.com/kauyoung/volleyball-autopilot) by Kau Young and contributors. This project implements it as a native Android app with video-relative timestamps and a desktop-compatible export. See **THIRD_PARTY_NOTICES.txt** for the upstream MIT notice.
