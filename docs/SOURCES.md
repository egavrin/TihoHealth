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

## Календарь

В «Настройках → Календарь · найти визиты» можно вручную запустить поиск встреч.
Перед первым поиском приложение показывает подтверждение с периодом и видимыми
календарями. По умолчанию используются все видимые календари и следующие 30 дней.
В «Календарь · настройки поиска» можно выбрать 7, 30 или 90 дней и один раз
отметить нужные календари. Выбор сохраняется. Последующие поиски запускаются
одним нажатием. Отмена или запрет доступа ничего не импортируют. Фоновой
синхронизации нет. Отменённые события и встречи, от которых вы отказались,
пропускаются.

Тихо сохраняет только события, в названиях которых явно встречаются медицинские
слова (например, «врач», «стоматолог», «клиника», «doctor» или «dentist»).
Проверка выполняется локально, без AI. Она может пропустить встречу с неясным
названием или принять немедицинское событие с таким словом; список всегда можно
проверить в «Заботе», исправить или удалить. Повторный поиск не создаёт копию
того же события и не перезаписывает вручную исправленную встречу.

Кнопка «Убрать прежний импорт календаря» после подтверждения удаляет из Тихо
только незавершённые и неизменённые встречи, импортированные из календаря.
Их можно вернуть следующим ручным поиском. Ручные, завершённые и вручную
исправленные встречи сохраняются. События в самом календаре не удаляются.
Отдельно удалённая в Тихо встреча не появится снова при повторном импорте.
