# What a source can supply

Check Android Settings → Health Connect → Data and access on the phone.
Look at individual entries and their writer. A connected app may have read access
only, a type may be empty, and a product's own score can differ from a session
duration. Provider documentation describes capability. It cannot establish what
a particular watch, account or region actually supplied.

| Source | Evidence | What to look for |
| --- | --- | --- |
| [WHOOP](https://support.whoop.com/s/article/Google-Health-Integration-For-Android) | Documents sleep flowing to Health Connect and activity imports into WHOOP | Check for actual sleep sessions. Do not assume WHOOP exports steps, every workout, Recovery or Strain. |
| [Google Health](https://support.google.com/googlehealth/answer/14506680?hl=en-AO) | Lists steps, exercise and sleep sessions among writable types | Enable the relevant writer permissions and sync the source first. |
| [Strava](https://support.strava.com/en-us/articles/15401554-health-connect-and-strava) | Documents sharing time, distance and calories for GPS activities | Only a populated exercise session can appear here. There is no direct Strava connection. |

## Connecting once

In Settings, choose Calendar or Health Connect independently. Existing 0.10 manual imports remain local, with the same selection and reminders. They do not enroll you for scheduled access. Changes to the list of visible calendars never add sources automatically.

Calendar reads appointment-like titles and start times in the selected window. It excludes declined or cancelled events. One event can move without changing the local visit ID or creating another notification. Only enable reminders for new visits if you want them. A missing occurrence is retained as a historical copy and no longer drives an alarm. User edits and individual deletions win over later reads. Disconnecting leaves existing records in place. Removing previous imports also disconnects the source.

Health Connect reads only the approved types. The last seven days include today. Daily steps use [Android aggregates](https://developer.android.com/health-and-fitness/health-connect/aggregate-data) with the user's source priority. A missing aggregate is a gap, never a zero. Sleep represents elapsed session time including interruptions. Concurrent sessions may overlap. The provider package name identifies a source. Tiho requests no write permissions.

Reopen the app for a fresh read. Android can also run [local background reads](https://developer.android.com/health-and-fitness/health-connect/read-data) when supported and explicitly enabled for Health Connect. Calendar refresh is included with the connection. A single periodic job has an initial delay of one hour and a three-hour interval. Android can defer it. There is no continuous listener, network request or paid provider call. A disconnected or disallowed source is skipped. Status and the last successful read are shown on Today and in Settings. Tap a source to change scope, review Android access or disconnect. Old copies are retained after a permission change.

No laboratory, clinical-record or wearable-score integration is included.

## Troubleshooting and limits

A writer can return sessions before Android has computed an activity total. Check Health Connect → Manage data → Data sources and priority → Activity. Reopen Tiho once totals are available. Compare the [two-writer check](VERIFICATION-0.10.md). Never sum raw overlapping sources to fill a gap.

[Calendar instances](https://developer.android.com/reference/android/provider/CalendarContract.Instances) are matched by calendar, event and original occurrence for a series. A title filter in Russian and English can miss vague appointments or include a false match. Review the title, exclude a calendar in the chooser or delete an individual copy. All-day visits keep their date across time zones. Timed visits use the local clock. Changes outside the selected period are not tracked. If a selected calendar disappears, review the selection. Other calendars never replace it silently. A separate action opens the system calendar editor with the visit title and start only. You decide whether to save there.

Real devices and third-party accounts require separate verification.
