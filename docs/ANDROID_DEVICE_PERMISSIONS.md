# Android device permissions

This document records the permissions required by the current Aura AI Gallery Android feature set (application ID `ai.sakana.aura.gallery`, min SDK 26, target SDK 36). It distinguishes runtime permissions from install-time declarations. Android always owns the grant decision: Aura can explain and request access, but cannot grant a permission itself.

## Runtime permissions

| Permission | Android versions | Why Aura uses it | Required to use the feature? |
| --- | --- | --- | --- |
| `READ_EXTERNAL_STORAGE` | Android 12L / API 32 and lower | Reads the device photo and video library on legacy Android. | Yes, for full device-library indexing on those versions. |
| `WRITE_EXTERNAL_STORAGE` | Android 9 / API 28 and lower only | Publishes edited/exported media through the legacy storage model. It is not requested on Android 10+. | Needed for legacy export on API 28 and lower. |
| `READ_MEDIA_IMAGES` | Android 13 / API 33+ | Reads image rows from MediaStore for the gallery, albums, people and on-device analysis. | Yes, for broad image-library access. |
| `READ_MEDIA_VIDEO` | Android 13 / API 33+ | Reads video rows from MediaStore and enables video-library features. | Yes, for broad video-library access. |
| `READ_MEDIA_VISUAL_USER_SELECTED` | Android 14 / API 34+ | Supports Android's selected-photos-and-videos access mode when the user chooses limited access. Aura requests it alongside the image/video permissions. | Optional for broad access; needed to correctly support the limited-selection mode. |
| `POST_NOTIFICATIONS` | Android 13 / API 33+ | Shows progress and completion notifications for long-running recognition and model-download work. | Optional. Denying it does not grant extra access or disable the gallery; Android can still show foreground-service activity in system task management. |

The app requests the appropriate media permission set for the device OS version. On Android 14 and later, users may choose limited visual-media access; Aura must respect the current selection and refresh it when the app resumes. Android Photo Picker imports use user-selected URI grants and do not require broad library access for those individual items.

## Install-time permissions and dependency declarations

| Permission | Source / protection | Purpose |
| --- | --- | --- |
| `INTERNET` | App manifest; normal/install-time | Downloads selected AI models and supports user-started network/remote-AI actions. |
| `FOREGROUND_SERVICE` | App manifest; normal/install-time | Allows the app's foreground work to display a persistent system notification while it runs. |
| `FOREGROUND_SERVICE_DATA_SYNC` | App manifest; normal/install-time | Declares the `dataSync` foreground-service type used by WorkManager for model downloads and long-running local processing. Android 14+ requires the matching type permission; there is no runtime prerequisite for this type. |
| `WAKE_LOCK` | Merged from AndroidX WorkManager's library manifest | Allows eligible scheduled work to keep the device awake while required, primarily for older platform behavior. |
| `ACCESS_NETWORK_STATE` | Merged from AndroidX WorkManager's library manifest | Lets WorkManager evaluate network constraints. |
| `RECEIVE_BOOT_COMPLETED` | Merged from AndroidX WorkManager's library manifest | Lets WorkManager restore eligible scheduled work after reboot. |

These install-time permissions do not produce a user-facing runtime dialog. The final merged APK/AAB manifest remains the authoritative artifact to inspect during release verification.

## Permissions Aura intentionally does not request

The current feature set does not need camera capture, microphone recording, audio-library-wide access, precise/coarse device location, contacts, phone state, Bluetooth, nearby-device discovery, or all-files access. Audio files can be selected through Android's document picker, which grants access only to the chosen URI. `ACCESS_MEDIA_LOCATION` was removed because the current app does not read unredacted GPS EXIF coordinates.

Do not add `MANAGE_EXTERNAL_STORAGE` as a shortcut for gallery access. MediaStore permissions and Android Photo Picker are the supported, narrower access paths.

## In-app permission controls

Open **Settings → Device permissions**:

- **Photos & videos** displays whether the app has full, limited or no gallery access. The control launches Android's version-appropriate permission request; Android Settings remains available for access that can no longer be changed in a dialog.
- **Notifications** requests `POST_NOTIFICATIONS` only when the user explicitly enables it on Android 13+. On earlier Android versions, this runtime permission is not required.
- The app refreshes the displayed grant state when Settings returns to the foreground, because users can change permissions outside Aura.

Permission requests should be shown in context and must never be treated as successful until Android reports the grant. Core editing/import flows must continue to work with user-selected Photo Picker URIs where broad gallery access is unavailable.
