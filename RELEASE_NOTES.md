# Chinlearn 2.9.6

- Full profile backups now include saved texts and their revisions, dictionary bookmarks, study settings, and unfinished vocabulary sessions. You can restore a profile or merge the backup into your current library.
- Dictionary search ranks exact matches and relevant meanings higher and respects tones when you enter tone marks or numbers in pinyin.
- A first-run guide explains how to start studying and how to select Hanping or the device’s Chinese voice.
- Editors, search, sign-in, and reader dialogs handle the keyboard and system bars more consistently. Account settings include privacy and account deletion links.

## Moving from the previous GitHub APK

Version 2.9.6 (version code 21) changes the Android application ID from `com.example.chinlern` to `org.example.chinlearn`. Android installs `app-release.apk` alongside the old app. Keep the old app until you have checked your library in the new one.

1. In the old app, open **Настройки → Резервная копия → Экспорт всех данных** and save the JSON file.
2. Install `app-release.apk`. In the new app, open **Настройки → Резервная копия → Импорт резервной копии** and select the file. For a backup from GitHub version 2.9.4, choose **Объединить данные** to transfer vocabulary and study progress. Use **Восстановить все данные** for backups that contain the full profile.
3. If you have reader texts in GitHub version 2.9.4, sync them in the old app and sign in to the same account in the new app. Save separate copies of the texts if you cannot use sync. The 2.9.4 backup format covers vocabulary and progress.
