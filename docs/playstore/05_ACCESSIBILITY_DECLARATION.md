# AccessibilityService declaration draft

[MANUAL] Ashin Sabu Mathew • Flick • com.anonymous.scrollmeter • 19 December 2026. Check current form wording against [Google Play](https://support.google.com/googleplay/android-developer/answer/10964491).

[PASS] Purpose. Flick estimates vertical scrolling distance in apps chosen on the device. It shows the result in a live counter, daily summaries and weekly history. It is not primarily for disability assistance. Select No for accessibility tool.

[PASS] Necessity. UsageStats can show app usage transitions but lacks cross-app vertical offsets and page indices. In-app scroll listeners observe our own views only. Screen capture or input monitoring would be more intrusive. Flick needs neither. See [UsageEvents](https://developer.android.com/reference/android/app/usage/UsageEvents.Event) and [AccessibilityEvent](https://developer.android.com/reference/android/view/accessibility/AccessibilityEvent).

[PASS] Data. The service uses TYPE_WINDOW_STATE_CHANGED to suppress the widget and reset the active context. TYPE_VIEW_SCROLLED and TYPE_VIEW_SELECTED provide supported vertical movement and page changes. App and class identifiers, window ID, timing, indices, counts, horizontal and vertical offsets, deltas, bounds and screen density help eliminate duplicates and estimate distance. It checks password flags and system contexts to suppress processing. There is no window tree, text, screenshot, gesture injection, automated interaction, permission manipulation or uninstall control.

[PASS] Local and shared. The device keeps per-app aggregates and timing. Raw event objects, screen content and the app list are not uploaded. An explicit join shares a nickname and finalized daily aggregates with Supabase. Circles have shared titles and invite codes. Global also uses a manually selected country and displays rankings and archived winners. Reporting sends a moderation reference and reason.

[MANUAL] Demonstrate consent in setup and Settings → Tracking. Show Agree and Continue, Not Now and the separate system toggle. Declining leaves previously saved statistics available. Pause on Home, turn off tracking in Settings or revoke the system service. Turning off measurement does not cancel previously agreed membership uploads. Provide an accessible video URL and store listing disclosure. Approval remains a Play decision.
