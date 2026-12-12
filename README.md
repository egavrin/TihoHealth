# Tiho · Тихо

A private life journal for Android. Leave a voice note, find the page you need for a visit and decide what deserves a reminder.

**[Download for Android](https://github.com/egavrin/TihoHealth/releases/latest)** · Android 16 or later · English and Russian · [По-русски](README.ru.md)

[Watch 56 seconds of the app](https://github.com/egavrin/TihoHealth/releases/download/v0.11.0/Tiho-trailer.mp4) · [Download the offline demo](https://github.com/egavrin/TihoHealth/releases/download/v0.11.0/Tiho-demo.html) · [How the demo works](docs/demo/README.md)

<p>
  <img src="docs/screens/log/voice-draft.png" width="31%" alt="A three-second clip and an editable transcript about booking a visit, ready to send">
  <img src="docs/screens/log/suggestion.png" width="31%" alt="Today offers a time picker, the dated original message, Why now and Dismiss">
  <img src="docs/screens/log/citation.png" width="31%" alt="The answer quotes the blue folder instruction and offers the original on page 2">
</p>

*Android 16 emulator, Tiho 0.11, fictional records. The video shows the installed app. The browser demo uses sample audio and pages, runs offline and uploads nothing.*

## Try it in a minute

1. Download **Tiho-0.11.0.apk** from the release. For an update, install over your copy. Uninstalling erases local data.
2. Choose **Start without AI**. Tap **Ask or leave a note** on any main screen. Type “I need to book a routine visit” and tap **Send**. Go back to **Timeline** to find the original. You can also record, replay and keep audio without a key.
3. To get a follow-up, choose **Suggest reminders on Today** under that note. **Why now** shows your words and their date. Only you choose whether to set a time.
4. Attach the [sample PDF](qa/samples/harbor.pdf) with the paperclip. Choose **Ask about this document** and send “What should I bring?”. Tap the source to check page 2.

<img src="docs/screens/log/source-wide.png" width="680" alt="On an expanded Android window the quote appears beside the original page, which says to bring the blue folder">

*The same question with room to read the original. [How Tiho handles PDFs and scans](docs/LABS.md).*

## Your data and your choices

The journal, [meals](docs/ASSISTANT.md#meals), [visit preparation](docs/CARE.md), reminders, text PDFs and weekly summaries work on your phone without an account. [Calendar and Health Connect](docs/SOURCES.md) refresh separately after you connect them. Missing days stay visible.

**Optional OpenAI access** uses your own paid API key. Open **Settings → Connect AI**. On a fresh setup, eligible new scans can go to OpenAI automatically. To keep them local, choose **Document review → Read on this device**. Transcription on Stop, meal photo analysis, cloud questions and including preferences have separate controls. [What each request sends](docs/ASSISTANT.md#optional-openai-use) · [Protect your key](https://help.openai.com/en/articles/8304786-keeping-your-openai-account-secure).

Check extracted text, dates and numbers against the original. Tiho cannot diagnose a condition or guarantee a time-critical alert. Exported ZIP files are readable and have no full restore function. Keep them private.

## Project

[Build and test](CONTRIBUTING.md) · [Verification](docs/VERIFICATION-0.11.md) · [Design](docs/DESIGN.md) · [Backlog](docs/BACKLOG.md) · [Releases](docs/RELEASE.md) · [Security](SECURITY.md) · [Apache-2.0](LICENSE)

[Alphy](https://github.com/egavrin/Alphy) informed parts of the composer, key and update flows. Tiho is an independent native Android app. For older devices the [0.1.1 archive](https://github.com/egavrin/TihoHealth/releases/tag/v0.1.1) is unmaintained.
