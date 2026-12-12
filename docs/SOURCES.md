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

Тихо requests read access to steps, sleep and exercise. It never requests
Health Connect write permissions. Its seven-day import includes today. Daily
steps use [Android's aggregate API](https://developer.android.com/health-and-fitness/health-connect/aggregate-data)
and respect the user's source priority. The displayed package identifiers come
from Android. Change priority in Health Connect if totals differ. Manual entries
are separate observations. Sleep is elapsed session time including interruptions.
Overlapping sleep and exercise sessions can appear separately. A subsequent
import can refresh matching records. Revocation stops new reads and does not
erase previously saved local copies. Deleting local records leaves providers intact.

No laboratory, clinical-record or wearable-score integration is included.
Actual physical devices and commercial accounts require separate verification.
