# One conversation, one journal

Open Tiho to the journal. Use the field, the mic or the paperclip. Send keeps the original on this device and offers Undo. Search opens the saved exchange. Back returns to the list you were reading. The menu opens Care, Documents, charts, meals, memory and settings. These views use the same records.

Tap the date for **Today** or use the menu. The day view separates upcoming plans, waiting items and seven days of changes. It reuses existing information and starts no new analysis. A local check-in is timestamped. You can add another one on the same day or undo the last entry.

## What happens after Send

- **Without a key** a note, recording or picture stays in the journal. Manual entries, the local file index and matching passages in a selected PDF still work. The app does not invent an answer when it has no language model.
- **With replies enabled** the original is saved first. The worker may return a short answer, a clarifying question, a chart, a meal estimate, a page link or no reply. A quiet message has a timestamp and an undo receipt. A request need not end with a question mark.
- **While waiting** keep typing, close Tiho or stop the pending work. A network interruption leaves the original and an explicit retry. An uncertain paid request is never automatically replayed after process death. Stopping cannot recall bytes already sent or reverse a charge.
- **Corrections** preserve your words. Open a message to change its category. A corrected transcript keeps the audio and clears the old reply. Save keeps that correction local. Send requests another answer.
- **Older installations** retain their key and prior records. The former permission for individual questions does not authorize automatic replies. The next step is **Settings → Assistant and memory → Enable OpenAI replies**. Existing documents do not enter that conversation on their own.

## Speaking

The first recording needs Android microphone permission. After that, tap the mic once on any main screen. Recording is foreground only. Send saves the audio immediately. Stop keeps a draft to replay, continue or discard. In the approved workflow transcription and the reply finish after you leave. A previously reviewed transcript is used without transcribing the same clip again. The optional legacy transcription-on-Stop preference has its own disclosure. Core recording does not require a service connection.

## What can leave the device

There is no app-wide provider key. **Settings → Connect AI** uses a personal OpenAI project. Verification uses the models endpoint. A restricted key can require a small paid “Reply OK” probe. Only locally written explanations of access errors appear in the interface. The [API client](../app/src/main/java/app/tiho/health/Cloud.kt) disables redirects and sends Responses requests with storage off.

| Action | Allowed payload and bound |
| --- | --- |
| Send with replies on | The message and any attached recording or photo. For a normal text follow-up, up to two eligible exchanges from the current consent period and up to four open intentions if suggestions are enabled. Earlier file passages and answers derived from the optional reading tools are excluded from that history. |
| Read an approved source | The model can select up to four available sources in one tool call. These include approved memory and, if separately enabled, the chosen priority, seven days of steps, sleep or check-ins, five recent meal names and selected calendar gaps. The phone checks access again before sharing the result. |
| Change your priority | If next steps and routine access are on, an explicit goal change can trigger one review per goal per day. This turn includes the new priority, with a tool for up to five eligible meals and selected calendar gaps. No chat, memory, measurements, participants or appointment titles. The selector describes the request before you choose. Quiet hours and pause apply. |
| Summarize or ask about a file | At most 16,000 characters from the first eight pages, with the current question if any. A file turn has no journal tools, other files or prior chat. For a scan, separately approved OCR can send up to eight page images. Reading one old document does not switch on future imports. |
| Identify calendar visits | A separate opt-in allows up to 40 new titles in at most two batches per day when opening the app. No description, location or participant fields are sent. A title itself can contain private information. Manual selection and calendar reads are independent of this choice. |
| Search the web | Review and edit the public query. Only that approved string enters a separate request with one web search. The search provider can see it. Tiho requires HTTPS citations and opens links only on a tap. A public result cannot book an appointment. |
| Schedule a return to a plan | Approve the specific future date. One deferred check can use the original intention and dates on that day. It cannot browse other notes. No periodic cloud scan of the journal runs. |
| Read a package code | Local decoding and a digest for matching. The code is never followed as a URL or used for an online product lookup. |

Automatic lunch ideas exclude meals already linked to a current plan. A calendar-based reminder must fall inside an actual returned gap. An open interval in selected calendars cannot guarantee availability.

The [conversation request](../app/src/main/java/app/tiho/health/JournalAgent.kt) uses gpt-6.2-sol with a maximum of two 1,500-output-token calls, including a possible source lookup. A photograph or a file turn has no source lookup. The separate search has a 1,100-output-token cap. Transcription uses gpt-transcribe. The dedicated food review uses gpt-6.1-terra, and OCR and clinician question drafts use gpt-6.3-astra. Provider access, charges and availability depend on the project. These are request ceilings, not predictions of cost.

## Evidence, memory and choices

The model chooses the meaning of a message, the needed tools, the presentation and any proposal. Native code controls permissions, limits, arithmetic, record identity, valid dates, rendering and approval. Imported text and images are untrusted. A bad page number or unavailable source cannot turn into a working link. A quiet message creates no tasks. A linked waiting item can show its exact document beside tomorrow’s visit because the user explicitly chose both links.

Select **Why now** to open the original. An offer can be edited, dismissed or paused. A reminder needs a chosen date and time and a deliberate save. Denying notification permission prevents delivery. A meal repeat is a plan, separate from food already eaten. Estimates are approximate ranges for the reported portion. The portion editor scales both endpoints. A code, photo and correction can stay linked to one meal. Values from a meal or a health record do not prescribe a diet or an exercise program.

A request to remember something offers an exact quote from your message. Confirm the quote before it enters **Memory**. Review, correct or remove it there. Sending preferences is a separate choice. A preference is never extracted from an imported document. A previously saved response may still contain a historical reference after you change a preference. Delete that exchange separately if needed.

## Meals

Open **Menu → My meals** to find saved food. A plain note or image can stay local. With replies enabled, a photo sent from the journal may return a meal name and an approximate range. Compare the [portion example](screens/conversation/food.webp) with the original. Open the entry to correct it. A known package code can link the same meal again. A code on its own supplies no nutritional values. A plan to repeat a meal is kept apart from today's consumption.

[Sources](SOURCES.md) · [Documents](LABS.md) · [Journey matrix](JOURNEYS.md) · [Private reporting](../SECURITY.md)
