# Security review | 19 December 2026

[PASS] Scope covers the Android release graph, release artifacts, workflow and repository SQL. See [policy sources](08_PLAY_CONSOLE_CHECKLIST.md). No production requests, disclosure of credentials, live changes or external penetration testing.

## Boundaries

- [PASS] CircleRest uses platform HTTPS, publishable client key and installation membership credential. Cleartext disabled. Direct SQL access must remain restricted. Treat every APK value as public. Never put service-role, administrator, signing or moderation secrets in BuildConfig. Redact x-circle-device, authorization, request bodies and identifying fields from proxy and support logs.
- [MANUAL] MembershipKey migrates the existing UUID on use to AES-GCM with Android Keystore and scope-bound additional data. Verify across upgrades, restarts and interrupted writes. Old plaintext may remain until first use. OS key loss may prevent remote deletion. No account recovery, email login, push credential or identity proof. A compromised device can act as its owner.
- [PASS] Review AndroidManifest.xml, backup.xml and extraction.xml. Backup and transfer exclusions cover preferences and databases. Launcher entry is public. Notification routes must only select views and parsed week values. Accessibility binding requires Android permission. WorkManager platform components use library protections. No installation provider, custom installer, permissive TLS implementation or app analytics SDK found.
- [PASS] The release graph includes AndroidX Activity, Lifecycle, Compose, Material, core and graphics for UI, Room and SQLite for local records, DataStore, serialization and Okio for preferences, WorkManager and Startup for jobs, profile installer for runtime profiles, Kotlin and coroutines for execution. No Firebase, ad, attribution, external analytics, push, geocoder, Supabase SDK or crash reporter integrated. Supabase access uses the app's own HTTP client. Verify release traffic on a device including any OEM services.
- [PASS] OSV check of 108 resolved Maven coordinates found no matches during this audit. This covers known indexed findings for those versions only. Repeat against the final releaseRuntimeClasspath, review Play SDK Index and scan CI actions, build tooling and provider advisories separately.
- [MANUAL] Verify signing secret access, branch and tag protections, historical alerts and key rotation records privately. Keep the distribution identity intact. Do not upload builds, logs or keys to public scanners.

## Supabase and moderation

- [PASS] Review supabase/friend_circle.sql. Circle access uses derived membership references with RLS. An invite is a shared capability. Members can see other members' dated totals and pseudonymous references. Global uses private score storage and limited RPC results. Public report references cannot authorize writes. Input validation, uniqueness, server week checks, request counters and anomaly flags limit abuse. Device measurements and self-selected country cannot be independently guaranteed. Changing installation secrets can bypass identity-based sanctions. Apply provider-side traffic controls and monitor false positives.
- [PASS] Local disposable PostgreSQL-compatible tests exercised schema replay, duplicate submission, isolation, guest access, moderation and removal. Cron was excluded. This does not exercise the deployed REST gateway.
- [MANUAL] Stage [11](11_RELEASE_BUILD_GUIDE.md). Verify circle_guard is excluded from exposed schemas. Review grants to anon, authenticated and public, RLS and security-definer ownership/search paths. Check direct table access, cross-member denial, report confidentiality, negative and nonfinite rejection, repeated day writes, final rank immutability, cleanup and deletion through actual client roles. Verify no raw device secrets in responses or logs. Confirm project region, provider subprocessors, support retention, backup rotation and log redaction.
- [MANUAL] Assign a moderator before launch. Review pending reports daily and urgent safety issues immediately. Limit access to authorized staff. On a trusted admin connection use the following read-only queue query.

```sql
select id, category, content, created
from circle_guard.reports where decision is null order by created;
```

[MANUAL] Review the relevant evidence and current membership before action. As database owner only, call `select circle_guard.review_report(123, 'dismiss')` with the verified report ID for invalid reports. For confirmed violations use decision `'remove'`. This can rename a circle, remove a membership or remove a Global player and anonymize wins. Confirm consequences before execution. Keep reasons and appeals private. Report records expire after 90 days. Escalate credible threats and child safety concerns through appropriate authorities. Contact ashinsabu005@gmail.com. Test that blocking hides content locally and reports are actionable. Local blocks do not apply across devices. No direct messaging.

[MANUAL] Verify deletion from every membership, interrupted deletion and residual caches. Clear-history removes local totals including pending history. Submissions already in flight may finish. Full deletion requires remote acknowledgments before local app-data reset. Honor verified external requests, avoid disclosing whether an identity exists to an unverified requester, and document retained safety evidence and backup expiry. Never request secret headers by email.
