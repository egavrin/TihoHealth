# Tiho · Тихо

A private journal for Android. Write a thought, speak or share a document. Come back to the original, ask a follow-up or turn an idea into a reminder.

**[Install the stable APK](https://github.com/egavrin/TihoHealth/releases/latest)** · Android 16 and later · English and Russian · [По-русски](README.ru.md)

## A minute with the 0.12 candidate

[Watch the 58-second film](docs/demo/Tiho-0.12.mp4) · [Try the offline demo](docs/demo/conversation.html) · [How to open it](docs/demo/README.md) · [Captions](docs/demo/Tiho-0.12.vtt)

<p>
  <img src="docs/screens/conversation/voice.webp" width="31%" alt="Record a voice note, then send it directly or stop and listen">
  <img src="docs/screens/conversation/reminder.webp" width="31%" alt="Check the time and the source of a proposed reminder before saving">
  <img src="docs/screens/conversation/guide.webp" width="31%" alt="The guide summary links to its original and offers a follow-up">
</p>

*Installed Android emulator builds with fictional data. The film uses a synthetic voice and real screen recordings. The interactive demo uses sample screens, runs offline and makes no changes. Download the raw HTML file and open it locally. The latest published version at review time was [0.11.0](https://github.com/egavrin/TihoHealth/releases/tag/v0.11.0). The changes below are in the 0.12 candidate.*

1. **Leave a thought.** Choose **Start without AI**. Tap the field, write “Meet at the river gate” and send. Search the journal for “river”. Tap the mic to record, stop to review, or send the recording directly. The original stays available.
2. **Find the source.** Share the [sample guide](qa/samples/harbor.pdf) from Android or attach it with the paperclip. Ask about the document with “What should I bring?” and open the blue folder instruction on page 2. Local text search works without an API key.
3. **Decide what needs doing.** Tap the date to see plans, waiting items and recent changes. If you enable replies, try “Remind me tomorrow at nine to call the clinic”. Check the proposed time, edit it or dismiss it. Only approving an action creates a reminder.

<img src="docs/screens/conversation/source.webp" width="720" alt="The expanded view pairs the answer with page two of the actual fictional guide">

## Privacy and control

Notes, audio, [documents](docs/LABS.md), meals, [visit preparation](docs/CARE.md), search and manual reminders work without an account. Connect [Calendar and Health Connect](docs/SOURCES.md) independently. Missing readings stay missing. Switch languages in Settings at any time.

**OpenAI is optional and billed to your project.** Read the disclosure under **Settings → Connect AI** before enabling replies. Send can include recent conversation context and open plans. Review memory separately. New files, calendar titles and routine information have separate controls. [Exactly what may leave the device](docs/ASSISTANT.md#what-can-leave-the-device) · [Key safety](https://help.openai.com/en/articles/8304786-keeping-your-openai-account-secure).

Check suggestions, dates and readings against their sources. Tiho cannot diagnose a condition or guarantee a time-critical alarm. Keep exported ZIPs private. They are readable and cannot fully restore an installation. Install signed updates over your existing copy. Uninstalling deletes local data.

## Project

[Build and test](CONTRIBUTING.md) · [Journeys](docs/JOURNEYS.md) · [Installed evidence and limits](docs/VERIFICATION-0.12.md) · [Design studies](docs/DESIGN.md) · [Backlog](docs/BACKLOG.md) · [Releases](docs/RELEASE.md) · [Security](SECURITY.md) · [Apache-2.0](LICENSE)

Tiho is an independent native Android app. [Alphy](https://github.com/egavrin/Alphy) informed the composer, key and update flows. The [0.1.1 archive](https://github.com/egavrin/TihoHealth/releases/tag/v0.1.1) for older devices is unmaintained.
