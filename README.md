# Tiho · Тихо

A private Android notebook for people who want to remember what happened, see what changed this week and bring the right questions to their next appointment.

**[Download for Android](https://github.com/egavrin/TihoHealth/releases/latest)** · Android 16 or newer · Russian interface · [По-русски](README.ru.md)

<p>
  <img src="docs/screens/notebook/today.png" width="30%" alt="Today with a Wednesday visit, one pending result and four nights of sleep data">
  <img src="docs/screens/notebook/listen.png" width="30%" alt="Foreground recording with a timer, a local-only notice, Stop and Cancel">
  <img src="docs/screens/notebook/choose.png" width="30%" alt="Editable transcript with two of three suggestions selected, ready to save">
</p>

*Today → speak → keep two notes. Real Android screens with fictional data. This example adds and edits text locally. Cloud transcription is optional.*

## Try it in a minute

1. Install the signed APK from [Releases](https://github.com/egavrin/TihoHealth/releases/latest). You can start offline without an account or an API key. To upgrade, install over your current copy. Uninstalling erases local data.
2. Tap **Написать** on any main screen. Enter a thought and tap **В дневник** to save it locally. **Отменить** undoes the save. Use **Говорить** to record instead. You can listen, add text or keep the audio on the phone.
3. Ask **Как прошла неделя?** and tap **Ответить здесь**. With sleep records, you can open the dates behind the chart. With gaps, Tiho shows how many nights are missing. You choose which sections it can use.

<img src="docs/screens/notebook/week-wide.png" width="650" alt="Expanded dialogue next to the source chart. Four nights average 7 hours 10 minutes. Three nights have no data.">

*The same question on an expanded window. Open a dated record to check or correct it.*

## What stays on your phone

Your journal, [food log](docs/ASSISTANT.md#еда), local answers, [visit notes and reminders](docs/CARE.md) work without a server. Share a [PDF or image](docs/LABS.md) to Tiho from another app. Search readable PDF text and check a result against the original before saving. [Health Connect and calendar](docs/SOURCES.md) reads require permission and run on request.

**Optional OpenAI features.** In **Настройки → Настроить OpenAI**, enter your own key for transcription, cloud conversation or image analysis. OpenAI charges your API project. Recording alone never starts a request. Automatic transcription on Stop and automatic photo analysis are separate choices. Check [what each request includes](docs/ASSISTANT.md) and [protect your key](https://help.openai.com/en/articles/8304786-keeping-your-openai-account-secure).

Tiho cannot diagnose conditions or guarantee delivery of a time-critical alert. Verify extracted numbers, units and dates. An exported ZIP contains readable notes and attachments. Keep it private. There is no full restore from ZIP.

## Build and contribute

[Build and test on Windows](CONTRIBUTING.md) · [Verification and limits](docs/VERIFICATION-0.10.md) · [Design](docs/DESIGN.md) · [Backlog](docs/BACKLOG.md) · [Release process](docs/RELEASE.md) · [Report a security issue](SECURITY.md) · [Apache-2.0](LICENSE)

[Alphy](https://github.com/egavrin/Alphy) informed the key and update flows. Tiho is an independent native Android app. Android 15 and earlier can use the [archived 0.1.1 release](https://github.com/egavrin/TihoHealth/releases/tag/v0.1.1) on compatible devices. It no longer receives fixes.
