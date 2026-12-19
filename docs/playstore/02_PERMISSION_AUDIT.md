# Release permissions • 19 December 2026

[PASS] Inspected the release manifest, including merged library components. References in [08](08_PLAY_CONSOLE_CHECKLIST.md). Normal permissions do not have a runtime dialog. Feature declarations and Data safety are separate.

| Status and exact name | Purpose and necessity | Runtime / Play action | Narrower alternative |
|---|---|---|---|
| [PASS] android.permission.INTERNET | Supabase HTTPS for voluntary social use, reports and deletion | Normal / disclose flows | Omit only in a local-only distribution |
| [PASS] android.permission.ACCESS_NETWORK_STATE | Network-constrained work and validated reconnect | Normal / no dedicated form identified | Scheduling alone would lose immediate reconnect |
| [PASS] android.permission.POST_NOTIFICATIONS | Optional limit and result alerts | Ask on 33+ in context / no separate permission declaration identified | In-app results remain without it |
| [PASS] android.permission.WAKE_LOCK | WorkManager manages bounded scheduled work | Normal / monitor Vitals | No direct app wake lock |
| [PASS] android.permission.RECEIVE_BOOT_COMPLETED | WorkManager rescheduling after reboot | Normal / no dedicated form identified | No custom boot service |
| [PASS] com.anonymous.scrollmeter.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION | AndroidX signature-only internal receiver protection | Automatic / none | Keep compat protection |
| [MANUAL] android.permission.BIND_ACCESSIBILITY_SERVICE | Exported service guarded by Android. Binding permission, not requested by Flick | System Settings opt-in plus Play API declaration, listing, video and consent | Usage events cannot replace scroll deltas |
| [FIXED] android.permission.FOREGROUND_SERVICE | Removed merged WorkManager foreground service and permission | None / no foreground-service type | Ordinary constrained workers only. Reassess before long-running or expedited jobs. |

[N/A] No ACCESS_COARSE_LOCATION, ACCESS_FINE_LOCATION, ACCESS_BACKGROUND_LOCATION, SYSTEM_ALERT_WINDOW, REQUEST_INSTALL_PACKAGES, QUERY_ALL_PACKAGES, READ_CONTACTS, READ_PHONE_STATE, SCHEDULE_EXACT_ALARM, USE_EXACT_ALARM, MANAGE_EXTERNAL_STORAGE, READ_EXTERNAL_STORAGE, WRITE_EXTERNAL_STORAGE, REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, PACKAGE_USAGE_STATS or com.google.android.gms.permission.AD_ID. No runtime requests or Play declarations for these absent permissions.

[PASS] MAIN plus LAUNCHER intent query enumerates launchable choices for arbitrary app selection. Labels and bounded icons stay local. A fixed package allowlist would break user-selected apps. The overlay is a bounded accessibility window. MainActivity is a launcher. Android binds the accessibility component. JobService requires BIND_JOB_SERVICE. WorkManager diagnostics and ProfileInstaller receivers are DUMP protected. Startup provider and internal receivers are not public entry points. Recheck merged output for every SDK change.
