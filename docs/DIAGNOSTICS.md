# App diagnostics and log retrieval

Aura writes every log record emitted through its app-owned Timber logger to private internal storage in every build variant. The file tree accepts all Timber priorities:

- VERBOSE
- DEBUG
- INFO
- WARN
- ERROR
- ASSERT (Timber.wtf)

Debug builds also mirror logs to Android logcat. Release builds keep the private file log without enabling the development logcat tree.

## On-device location and retention

The active file is stored at:

files/diagnostics/aura-debug.log

When it reaches 1 MiB, Aura rotates it into aura-debug.1.log and shifts older segments through aura-debug.7.log. The active file and up to seven archived segments are retained, with a nominal maximum of about 8 MiB. If a rotation operation fails, Aura continues appending new records rather than intentionally discarding them; storage can temporarily exceed that nominal cap.

## Performance and memory measurements

Aura logs a `PERF metric=device_memory_profile` event at user launch with Android's low-RAM flag and normal/large app memory classes. Memory snapshots record Java heap use/capacity, native heap allocated/free bytes, and total, Dalvik, native and graphics PSS in KiB. These readings describe different parts of the process footprint; none alone proves a leak or a device-wide memory shortage.

Scroll sessions separately record frame count, percentage of frames within 16 ms, Android frame deadlines where available, dropped frame reports and the peak observed Java heap. A short sample is not an acceptance benchmark. The project performance gate requires repeatable warmed physical-device runs with enough frames to calculate median/p95/p99 and compare the 95% within-16-ms target.

## Export

Open **Settings → Diagnostics → Export all logs**. Aura creates one chronological UTF-8 text report containing all retained log segments, app version and basic device/build details. Android's share sheet opens only after the report has been created. Nothing is uploaded or shared automatically.

## Privacy protections

Before persistence, Aura redacts content URIs, file URIs, common shared-storage paths, bearer credentials, Hugging Face-style tokens, and values assigned to fields such as api_key, token, password, secret and authorization. The report intentionally does not include image or video contents. Review the report before sharing because arbitrary third-party exception text can contain information that a general redactor cannot recognize.

## Scope and limitations

This is a complete export of records emitted through Aura's Timber logger, not a full Android system logcat dump. Android system services, other apps, and native-library messages that bypass the app logger are not included. Aura's current NCNN JNI bridge does not emit its own native log messages. When adding new native or third-party logging, route relevant app-owned messages through Timber if they need to appear in this report.

Unhandled Java/Kotlin exceptions are written through Timber before the prior Android uncaught-exception handler is invoked. As with any in-process logger, an abrupt power loss or forced process termination can prevent the final buffered operating-system writes from reaching storage.
