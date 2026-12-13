# Preparing for a visit

Use Care to plan a visit, track an expected result or find a past note. The next unfinished appointment appears first. Expand the list to see the others. A timed visit has an instant and displays in the current time zone. An all-day visit has only a date. [Calendar and Health Connect](SOURCES.md) explains importing and refresh.

## From an expected result to tomorrow’s visit

1. Choose **Track a pending result** in Care. Give it a recognizable name. Choose **Link to a visit** when a future visit exists. The list shows dates and times. Only you can decide which visit it belongs to. You can also change or remove the link later in the waiting item.
2. Share the actual file to Tiho or attach it in the composer. Link that file to the named waiting item. If several are open, choose one. Linking is independent of accepting draft readings. Cancelling a review keeps the original and any links you already saved.
3. The day before the selected visit, tap the date to open Today. Tiho can suggest adding the original to a visit brief. Open the file, check **Why now**, or edit the preview. This preview uses just that visit, waiting item and original. Only Save adds a brief. Cancel writes nothing. Saving a brief leaves the item waiting.
4. To decline, dismiss the suggestion, pause until tomorrow or turn off **Documents for tomorrow’s visit** under **Settings → Assistant and memory → Quiet hours and pause**. A move, cancellation, missing link or revoked Calendar access stops the suggestion. Dismissal is remembered for the same action and evidence. The choice of visit enables this local suggestion unless you have explicitly disabled it.

A waiting item has no deadline or alarm. Only a person marks it done. You can reopen it. A message saying a result arrived identifies no visit. Removing a document does not remove the waiting item. In a ZIP, `sourceId` identifies the original message, `resultIds` lists attached documents and `upcomingVisitId` points to the selected future appointment. A saved brief has a `visitId` and a separate list of `relatedIds`. Later source edits do not rewrite an approved brief.

## Ordinary briefs and visit notes

**Gather questions** prepares a broader local draft from recent questions, open items, readings and observations. Review the sources before saving. Remove irrelevant text and add your own questions. History can search or filter visits, results, original documents, notes and next steps. A missing measurement date stays unknown. An upload date is labelled separately. Existing briefs are excluded from new drafts.

**After a visit** accepts text, voice and a photo of instructions. Leaving the foreground stops the microphone. Review any transcript before inserting it. Transcribing sends the full selected clip to OpenAI. Drafting from text can include a separately chosen photo. Both are optional. Entering a waiting item saves it with a link to the source. Leaving it blank saves only the original. Undo removes the unchanged pair together.

## Reminders

If you choose to receive reminder ideas, a recent direct message about booking a visit or a clinician requesting a test can offer a date and time picker. The source is visible. The message may be out of date. A later confirmation or withdrawal can retire the offer. For example, “I no longer plan to book a routine visit” hides a booking suggestion and keeps the note. With replies and **Suggest next steps** enabled, a model may link a change of plan to one open intention. Check the linked message. An interpretation can be wrong. It never cancels an approved reminder. To change one, open it and edit or delete it. Tiho never chooses a test or interprets a result. Only confirming a date and time creates a reminder. When the date and time are known you can save the preview directly. Otherwise, enter the missing information. Opening Today displays existing suggestions without making a new request. Suggestions do not send notifications. You can hide them from 22:00 to 08:00. A separately approved [later review](ASSISTANT.md#what-can-leave-the-device) can revisit the original plan on its chosen date.

The manual visit editor offers reminders 15, 30, 60, 120 or 1,440 minutes before the appointment, or none. Without a time, you can choose around 09:00 on the selected day. Imported visits have a separate opt-in for new reminders. The notification omits the title and note. Tapping it opens the record.

Tiho uses [inexact Android alarms](https://developer.android.com/develop/background-work/services/alarms/schedule). The system can delay them. Check notification permission and use an independent reminder for time-critical events. Editing, completing or deleting a visit cancels its previous alarm. Reopen Tiho after a force-stop to restore upcoming reminders. Missed alerts are not replayed.

## Reproduce with fictional data

Use two appointments and two different documents. Compare ZIP exports before preview, after cancellation and after an edited save with [check_next_step.py](../qa/check_next_step.py). Verify that exactly the selected sources appear, one brief exists, the two appointments keep their times and the waiting item remains open. Repeat after a source change and permission loss. See the [current matrix](JOURNEYS.md).
