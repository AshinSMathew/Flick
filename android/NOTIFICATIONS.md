# Flick notifications

WorkManager schedules the evening summary at 20:30, the Sunday recap at 09:00 and a connected community check at 13:00 in local time. Jobs expire at 22:00, noon and 19:00 respectively. Global final results follow the backend's Tuesday 00:00 UTC cutoff and expire after 24 hours. A final rank already included in a recap is suppressed.

The coordinator allows two engagement posts per local date, with at least 30 minutes between posts and quiet hours from 22:00 to 08:00. A skipped event does not enter a delivery queue. Existing limit alerts remain independent. A first board snapshot establishes a baseline. Within a week, Global movement must reach both five places and 10% of the previous rank. Circle movement must reach two places. A membership increase takes priority over rank changes. The connected check selects at most one update across all memberships.

Journey distance crossings use lifetime micrometres. Startup establishes a silent baseline. Only a journal entry that the route classifies as reached can generate an arrival. Nearby places remain visible on the map. With road geometry that misses a town centre, the user may see a distance milestone without a town alert.

## Verification on a device

Use a test profile and the debug build. Run the automated suite from the android directory with `./gradlew :app:testDebugUnitTest`. The following checks require a device or an emulator. Use normal Android controls for all permission changes.

| Scenario | Check |
| --- | --- |
| Tracking | Complete onboarding, select apps and enable Flick under Accessibility. Disable it for a few minutes during a payment, then restore it. Confirm no reminder. Disable it for over 30 minutes with Flick backgrounded. Check the action opens Accessibility and restoring the service removes the alert. |
| Dismissal | Swipe the reminder away. Leave tracking disabled for over 24 hours and confirm the outage remains muted. Repeat without dismissing and confirm at least 24 hours between alerts. |
| Opt-out | Pause tracking or turn off tracking in Flick and disable the service. Confirm no reminder. Repeat with consent declined. |
| Process and reboot | Repeat with Flick removed from Recents and after reboot and unlock. Check for stale reports and duplicates. Record Android version, battery policy and actual delivery delay. Force-stop is a separate system state. |
| Local reports | Compare the evening report with Home and Sunday's report with the prior History week. Include days with no data, a timezone change and airplane mode. Check taps with a cold and warm activity. |
| Community | Use consenting test memberships. Compare movement with the live boards, verify a join opens the right circle and verify muted channels, blocked circles and withdrawn memberships stay silent. Check offline recovery before and after the job window. |
| Journey | Compare new alerts against actual journal progress. Confirm an existing route restored on upgrade does not replay past arrivals. |
| Battery | Compare matched idle and active days before and after installation using Android battery stats and WorkManager diagnostics. Record worker starts and network traffic separately for zero, one and multiple circles. Check Doze deferral and recovery. |
