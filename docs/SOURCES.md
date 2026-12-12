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

On first connection a writer can return sessions before Android has an aggregate for steps. Look under Health Connect → Manage data → Data sources and priority → Activity, then request the import again. A missing aggregate stays unknown. Never sum raw overlapping sources to fill a gap. See the [two-writer check](VERIFICATION-0.10.md).

## Календарь

В разделе «Забота» нажмите «Найти визиты в календаре». Поиск доступен и в настройках.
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
названием или принять немедицинское событие с таким словом. Список всегда можно
проверить в «Заботе», исправить или удалить. Повторный поиск не создаёт копию
того же события и не перезаписывает вручную исправленную встречу.

Кнопка «Убрать прежний импорт календаря» после подтверждения удаляет из Тихо
только незавершённые и неизменённые встречи, импортированные из календаря.
Их можно вернуть следующим ручным поиском. Ручные, завершённые и вручную
исправленные встречи сохраняются. События в самом календаре не удаляются.
Отдельно удалённая в Тихо встреча не появится снова при повторном импорте.

### Переносы и повторения

При первом подтверждении сохраняются идентификаторы выбранных календарей. Новые календари можно добавить в настройках поиска. В следующем поиске участвуют только выбранные источники, которые по-прежнему видимы. Для визита сохраняются название, день, время при наличии и технические идентификаторы. Описания, адреса, участники и организаторы не запрашиваются. Календарные записи исключены из списка контекста диалога.

Снова нажмите «Обновить визиты» после переноса. Обычная встреча с тем же идентификатором обновит существующую запись и напоминание. Ссылка из ранее сохранённой заметки останется прежней. Её текст сам не переписывается. Повторяющиеся встречи различаются по исходному моменту каждого экземпляра. Если поставщик создал новый идентификатор вместо переноса или переписал всю серию, проверьте записи вручную. Старые неоднозначные совпадения не объединяются по названию.

После обновления с версий до 0.8 выполните поиск один раз, чтобы получить часы. Если уже сопоставленная встреча перестала находиться в выбранном диапазоне, приложение предлагает проверить её. Местная запись и напоминание сохраняются. Измените или удалите ненужную встречу вручную. Старые встречи без идентификатора календаря могут потребовать ручной сверки.

Для чтения используется [Android Calendar Provider](https://developer.android.com/identity/providers/calendar-provider) и его [экземпляры событий](https://developer.android.com/reference/android/provider/CalendarContract.Instances). Тихо запрашивает только чтение календаря. Команда «Передать в календарь» открывает создание нового события с названием и началом. Встреча без часов передаётся как целый день. Личные заметки и вложения не передаются. Подтверждение в приложении календаря остаётся за вами.
