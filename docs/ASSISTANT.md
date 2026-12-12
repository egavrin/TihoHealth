# One conversation, one journal

On **Today**, **Timeline**, **Care** and **Settings**, type in **Ask or leave a note**, speak with the microphone or attach a document with the paperclip. You can start during the welcome step. **Send** keeps an ordinary message on this device. The conversation opens at the result. Android Back returns to the previous section. **Undo** restores the last unchanged capture while the receipt is visible. It cannot unsend a network request.

Find the words again in Timeline. Open the item to play its audio or return to the conversation. Editing a category leaves the original words alone. When a voice note has no caption, its audio is still the original. The document name above the editor is the current source for a [file question](LABS.md). Remove that attachment to ask about something else.

## Speaking

1. Tap the microphone once. Android asks for access if needed. If access is declined, keep typing. The timer starts only in the foreground. There is no wake word.
2. **Stop** leaves the recording ready to replay and edit. **Cancel** abandons this take. Appending preserves earlier audio. Leaving the app stops the recorder and keeps the draft locally. An unfinished segment can be lost if the OS kills the process during capture. The maximum draft is ten minutes.
3. With a key, request transcription for this recording or enable **Settings → Transcribe on Stop**. With that switch on, pressing Stop starts a paid request for the new audio. Backgrounding, cancellation or the time limit alone do not authorize transcription. When appending to a transcribed clip, only the new segment is sent. A network error leaves the clip for retry. There is no offline speech recognition.
4. Replay the audio, correct the words and press Send. To keep working later, leave it as a draft. Clearing a draft and removing a saved entry are separate actions. If Android speech playback is used, the selected system speech service controls its own processing.

## What a message can do

- **Keep a thought.** No answer or categorization is required. “I just wanted to talk” requests reflection without a task. A temporary conversation does not silently discard a voice draft.
- **Separate a few things.** Try “Плохо спал, на обед опять не было времени. И пришёл результат, который ждал”. Review the offered entries and keep only the ones you want. They link to the original message. A missed lunch is not a meal, an unmeasured night has no duration and a result does not identify a visit.
- **Answer a local question.** Try “How was my week?” or “Как прошла неделя?”. Check the coverage and open a dated source. A missing record means the app does not have it. “Find folder in my documents” searches readable pages here. The local commands also include **My meals**, **Prepare for my visit**, **A quiet pause** and **What do you remember?** Recognition is phrase based.
- **Plan.** “Напомни завтра в 14:35 взять папку” can prepare a reminder. Choose a missing time and approve it. See [Care](CARE.md) for local suggestions based on a plan or waiting item. A draft, an opt-in suggestion and an approved alarm are different things.

## Priorities and memory

Choose a focus or leave it empty in **Settings → My priorities**. Change which sections appear on Today and which sources the assistant can use. **Today suggestions** controls reminder ideas, visit preparation and quiet hours. You can inspect why a suggestion appeared, open its evidence, pause or dismiss it. These checks use local facts. They do not poll a cloud model.

**Settings → Memory and summaries** lets you review, edit or forget preferences and manage conversation history. You can also write “Remember that I prefer short lists”. The preference list is separate from journal entries. It supports up to 20 short entries, with a character limit. Including preferences in requests is a separate, initially disabled switch. Removing a preference does not change an old answer. Retention controls and unfinished drafts are separate. The readable ZIP includes saved messages, their saved answers and source files. It excludes the API key, local preference list and unsent drafts.

## Meals

Use the meal or camera action on Today for food. A photo can stay on the device, with no estimate in the daily total. Add a description or request an estimate. Automatic photo processing is a separate choice for new meal photos. It gives no permission to process documents. Review the portion and correct any values against the package. Scaling a portion uses local arithmetic.

You can save a meal without numbers. The total for a day includes only confirmed portions and counts known values separately from missing ones. Ranges sum their lower and upper bounds separately. A total describes the entries and does not set a target. The export stores `nutrition.kcal`, `protein`, `fat` and `carbs` as ranges per full portion, with `portionPercent` for the amount.

A barcode or QR code can identify a previously saved meal. The first time, give the item a name or use its label. Later scans compare a digest on the phone. Tiho does not follow links or look up a product online. Check for recipe changes. Repeating a meal adds a new dated entry.

With a food priority, a visible food section, suggestions enabled and a suitable recent meal, Today can offer a repeat. Review the evidence, change the plan or skip it. Changing your plans can pause meal ideas. Nothing is added without a tap.

## Optional OpenAI use

Bring your own API key through **Settings → Connect AI**. API use is paid through that project. Verification tries the models endpoint. For a restricted key a 403 can trigger a small “Reply OK” probe with a 128-token output limit. It sends no journal entries. Failure does not replace a working key. Android Keystore protects the key using AES-GCM. Removing the local key does not revoke it at the provider.

| Choice | What can leave the phone |
| --- | --- |
| Connect a new key | The verification request. For a fresh configuration this also enables [automatic scan reading](LABS.md#scan-settings) on eligible **new** documents. Change or disable it in Document review. Existing document preferences take precedence. |
| Transcribe now or Transcribe on Stop | Only the new audio, using `gpt-transcribe` and the app language. |
| Switch on OpenAI beside a general question ending in `?` | The question and, only if separately included, saved preferences. The switch remembers the choice. It does not automatically add prior messages, files, readings or calendar entries. An ordinary question with the switch off stays local. |
| Choose context for OpenAI | Review the listed parts of the conversation or summary before approving. Including a summary can reveal selected health information. |
| Review a scan, meal or appointment photo | The selected images or page renderings and any explicitly supplied description. Identifiers visible in a photo can be legible to the provider. |

The [client](../app/src/main/java/app/tiho/health/Cloud.kt) uses `gpt-6.1-terra` for meals (1,600 output tokens), `gpt-6.2-sol` for conversation (2,400), and `gpt-6.3-astra` for a scanned page (6,000) or visit task (1,200). These are upper bounds per response. The Responses requests set `store: false`. Access and billing depend on the project. Stopping a request prevents further use of a late answer but cannot reverse a charge for data already sent. A provider answer cannot schedule an alarm or change a clinical record by itself.

[Source controls](SOURCES.md) · [Current checks](JOURNEYS.md) · [Private reporting](../SECURITY.md)
