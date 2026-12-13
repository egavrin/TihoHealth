# A notebook you can talk to

Open on the conversation. Let the person say what happened before deciding how it belongs in their life. The next useful thing might be a page, a date or just the original entry. [Journeys and installed checks](JOURNEYS.md) drive the design.

## Two generated studies

Both boards use the same fictional Russian day, screen sizes and content. A question about walking is followed by a check-up that was left open, a recording about nearby appointments and an expanded comparison. Names, routes, figures and opening hours in these pictures are illustrative. They were never queried from a real directory.

[![Generated concept A. An ordinary conversation with a chart, a pending question, a voice message and an expanded place comparison.](screens/conversation/concept-a.webp)](screens/conversation/concept-a.webp)

**A · Conversation first.** The person's own words precede the response. A timestamp is secondary. A follow-up feels like the next sentence and the thumb stays close to the field. A long recording or a missing result can exist without a task.

[![Generated concept B. The same events organized around a date, a time rail, and the result above its recording.](screens/conversation/concept-b.webp)](screens/conversation/concept-b.webp)

**B · Date first.** The rail is quicker to skim after a week away. At cover width it takes space away from Russian verbs, and placing the answer above its source makes a conversation hard to follow. We chose A with B’s date groups. The date opens a short review when wanted. There is one home, one history and one field.

## From concept to Android

The following comparisons use real emulator captures with fictional records. Only the left column in the two study comparisons is generated. The illustrated map remains an exploration. The working wide interaction is a page the reader can check beside the answer.

| Question | Evidence and choice |
| --- | --- |
| Where do I begin? | [Published 0.11.0 and installed 0.12, cover](screens/conversation/before-cover.webp) and [expanded](screens/conversation/before-expanded.webp) use the same two notes after a cold start. The composer and most recent exchange take priority over summaries. |
| Do I need a chart? | [Study A beside a live answer](screens/conversation/study-cover.webp). The real week shows all seven dates, coverage and a link to the readings. A dated number is shorter than a weekday label. [Insufficient evidence](screens/conversation/missing.webp) gets a short explanation. |
| What does more space buy? | [Study A beside the actual reader](screens/conversation/study-wide.webp). Use the width for an original at readable scale. Keep a single stream when there is no related material. |
| Does the open page stay still? | [Repeated resize before and after](screens/conversation/reader.webp). A page-one summary above the page-two answer took over the preview. The repaired viewport restores the selected message after layout and releases its anchor when the person scrolls. |
| Can I still type? | [Keyboard](screens/conversation/keyboard.webp), [denied microphone](screens/conversation/draft.webp) and [200% text](screens/conversation/large.webp). Preserve the draft. Let controls stack or shorten a preview. Keep the actual entry intact. |

## Interaction decisions

- [Alphy’s composer](https://github.com/egavrin/Alphy/blob/72cd6f0d795c087a3f159553636056b5ff42c641/app/src/main/java/com/alpha/assistant/ui/Composer.kt#L111-L184), its voice controls and inline voice tests informed the transition between writing, recording, replay and sending. [ChatGPT dictation](https://help.openai.com/en/articles/12168547-voice-dictation-faq) makes an editable transcript familiar. Keep the mic beside the field. Offer a direct Send and an optional Stop and review. Omit a live-call control. Verify late results after cancellation.
- [Day One audio](https://dayoneapp.com/guides/tips-and-tutorials/audio-recording/) keeps the recording with an entry. Its [search examples](https://dayoneapp.com/guides/tips-and-tutorials/search-in-day-one/) make words useful later. Keep replay and search, give voice a dedicated one-tap target and leave filing until after capture. A simulated search failed at an icon named Timeline. The same goal found **Search journal**.
- [Gentler Streak](https://gentlerstories.com/gentlerstreak) treats a person's current circumstances as relevant. Keep rest and silence valid, allow a changed priority and omit streaks. [Oura Trends](https://support.ouraring.com/hc/en-us/articles/360055983614-Using-Trends) connects a period to a chart. Show one change with its missing days and sources. Avoid a universal health score.
- [Oura Meals](https://support.ouraring.com/hc/en-us/articles/40264659421843-Meals) accepts photos and text. Keep the [portion correction](screens/conversation/food.webp) beside the estimate and allow the original to be checked. Omit a mandatory calibration routine. [Oura Advisor](https://support.ouraring.com/hc/en-us/articles/39512345699219-Oura-Advisor) and [OpenClaw memory](https://docs.openclaw.ai/concepts/memory) informed a distinction between recent exchanges and editable, approved preferences. No silent extraction of durable personal attributes.
- [Google Health Coach](https://blog.google/products-and-platforms/products/google-health/google-health-coach/) places a question near an observation. Use a dated source with a proposed next step and support changing plans. [OpenClaw scheduling](https://docs.openclaw.ai/automation/cron-jobs/schedules) inspired a specific approved revisit with quiet hours. Omit periodic cloud polling.
- [Android adaptive layouts](https://developer.android.com/develop/adaptive-apps/guides/adaptive-dos-and-donts) and [list-detail](https://developer.android.com/develop/ui/views/layout/canonical-layouts) informed the single selection and paired document view. Use actual width and font scale. Preserve the return point when the input method or window changes. Check physical hinges separately.
- [Alphy’s artifact protocol](https://github.com/egavrin/Alphy/blob/72cd6f0d795c087a3f159553636056b5ff42c641/app/src/main/java/com/alpha/assistant/tools/ArtifactProtocol.kt) and [A2UI component catalogs](https://a2ui.org/concepts/catalogs/) informed the limited range of views. A model may request an approved native chart or proposal. No arbitrary HTML, scripts or device commands run from a response.

## Components to extend

- [Notebook](../app/src/main/java/app/tiho/health/Notebook.kt) owns warm paper (#FBFAF5), ink (#172F29), muted text (#535E56), pine (#095C4B), thin rules, system serif headings and sans-serif body text. Use a muted green surface for the person’s own words. Mark headings for accessibility. Give every icon an accessible verb and a 48 dp target. Allow long text to wrap and use no motion to communicate required state.
- [MessageBar](../app/src/main/java/app/tiho/health/MessageBar.kt) and [CompanionDesk](../app/src/main/java/app/tiho/health/CompanionDesk.kt) share the draft, selected attachment, recording and Send. [JournalFeed](../app/src/main/java/app/tiho/health/JournalFeed.kt) places time, the original, progress, outcome and correction together. [JournalViewport](../app/src/main/java/app/tiho/health/JournalViewport.kt) owns the scroll anchor. A second history would break that relationship.
- [JournalAgent](../app/src/main/java/app/tiho/health/JournalAgent.kt) requests a bounded decision. [JournalContext](../app/src/main/java/app/tiho/health/JournalContext.kt) scopes the data. [JournalResults](../app/src/main/java/app/tiho/health/JournalResults.kt) renders the supported choices. [Evidence](../app/src/main/java/app/tiho/health/Evidence.kt) checks whether a proposal is still grounded. The app always validates permissions, dates, record identities and actions. [Data boundary](ASSISTANT.md#what-can-leave-the-device).
- [Today](../app/src/main/java/app/tiho/health/TodayOverview.kt) and [dated series](../app/src/main/java/app/tiho/health/DaySeries.kt) reuse existing records. Keep the [day](screens/conversation/today.webp), [care evidence](screens/conversation/care.webp), [routine idea](screens/conversation/goal.webp) and [settings](screens/conversation/settings.webp) reachable without introducing another assistant.

[Previous studies and launch identity](https://github.com/egavrin/TihoHealth/blob/7793c47e0860152d13e6b947ed389bf0a2c3a516/docs/DESIGN.md) · [Current evidence and limitations](VERIFICATION-0.12.md) · [Film and interactive demo](demo/README.md)
