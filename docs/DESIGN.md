# A notebook for an ordinary day

Read [the journeys and first-party research](JOURNEYS.md) first. The test is whether someone can leave a thought, correct the record or decide nothing needs doing, then carry on.

## 0.11 · from a thought to its source

[Study A · daily notebook](screens/log/concept-a.png) and [study B · conversation journal](screens/log/concept-b.png) are generated interface concepts, including the illustrative PDF. None of the text, observations or controls shown in a concept is an app result. Both use a lunch note, an upcoming appointment, a two-page file and missing sleep data. We selected A to give an upcoming visit and an unanswered question distinct positions. Keep B's time ordering in the conversation and its reachable action row above the keyboard.

- The [ChatGPT dictation example](https://help.openai.com/en/articles/12168547-voice-dictation-faq) makes audio editable before Send. Use a distinct mic beside the text field. Omit the adjacent live voice mode. A read-only review of Alphy's Composer, VoiceControls and InlineVoiceWorkflowTest also showed why cancellation, an edited draft and a delayed result need separate checks. Use one editor with removable attachments and at least 48 dp targets. Retain native Views.
- The [Day One Android example](https://dayoneapp.com/guides/tips-and-tutorials/audio-recording/) puts audio inside an attachment menu. Keep replay on the saved entry and give recording a direct path from each destination. Preserve the first useful action when the keyboard opens.
- In [Oura Trends](https://support.ouraring.com/hc/en-us/articles/360055983614-Using-Trends), a selected day gives context to the chart below it. Open that day's source from the plot and keep gaps visible. A score or a threshold would imply evidence the notebook lacks.
- Follow [Android list-detail guidance](https://developer.android.com/develop/ui/views/layout/canonical-layouts) when the same selected document can sit next to the question. Use one selection and source identity after folding. Follow [Android per-app locales](https://developer.android.com/guide/topics/resources/app-languages) across the whole activity and notification resources.

## The chosen layout on Android

The two studies above were generated before the implementation. The right column below contains native Android captures on an emulator. The study's example report is imaginary. The installed app uses a fictional guide and a recording with the same decision points.

| Generated study A | Running 0.11 on Android |
| --- | --- |
| [![Generated sequence with a prompt, audio review, saved note and expanded file](screens/log/concept-a.png)](screens/log/concept-a.png) | [![Installed app with an expandable original page beside the answer](screens/log/source-wide.png)](screens/log/source-wide.png) |

| Case | Published 0.10 | 0.11 development builds |
| --- | --- | --- |
| First minute, 380 × 820 dp | [Russian Today on an English system](screens/log/before-launch.png) | [English](screens/log/welcome.png) · [Russian](screens/log/welcome-ru.png) · [Return with a reminder](screens/log/today.png) |
| First minute, 800 × 800 dp | [Single vertical page](screens/log/before-wide.png) | [Language and start](screens/log/welcome-ru-wide.png) · [One next step and recent changes](screens/log/waiting.png) |
| Keep a thought | [Separate send and save](screens/log/before-sent.png) | [Voice draft](screens/log/voice-draft.png) · [Original and audio](screens/log/voice-saved.png) · [Today offer](screens/log/suggestion.png) |
| Shared original | [Receipt](screens/log/before-share-cover.png) · [Review dialog](screens/log/before-pdf-wide.png) | [Question with a source](screens/log/citation.png) · [Initial empty column](screens/log/before-preview.png) · [Cited page after revision](screens/log/source-wide.png) |
| Settings | [Priorities first](screens/log/before-settings.png) | [Without a key in English](screens/log/settings-en.png) or [Russian](screens/log/settings.png) · [With transcription](screens/log/settings-key.png) |

**Reading order.** Put the dated lead before everything else. A waiting item has no urgency by default. One source-linked option can take the lead if there is no more pressing item. The landscape has no hidden controls. A blank week has no fabricated baseline. A saved source can open the exact selection in the [expanded Timeline](screens/log/timeline-wide.png).

**Working components.** The activity and conversation both mount [MessageBar](../app/src/main/java/app/tiho/health/MessageBar.kt) against the same draft. A filled pine circle signals the immediate action. Its emphasis moves from recording to sending as content appears. The independent Send target stays in place. Use native controls, 48 dp targets and accessible names. The file chip makes scope removable before sending. Keep the keyboard below the active editor. Narrow or large-text configurations [stack actions underneath](screens/log/keyboard.png) and preserve the [expanded selection](screens/log/large-type.png). A voice draft has full-size replay and Send controls. Use system transitions. Do not add a timed splash or animate a health metric.

**Paper and type.** Keep the warm surface, dark serif titles and plain system text for body copy. Reserve pine for actions, selected states and dates. Use a hairline or extra space between groups. Keep charts native, with a textual summary and a way to open the dated record. No text or actionable element belongs in the landscape image. Documents are the exception for showing the actual image of an original. Provide the extracted quote and named page control alongside it.

**What moved in Settings.** Language leads even after upgrade. Connection rows replace recurring manual reads and show access and last success. Key, Document review and Memory and summaries are grouped under AI and privacy. Transcribe on Stop appears only with a key. A question-specific OpenAI switch is beside Send. Existing priorities, visibility, one-tap return to welcome, update settings, export and deletion remain available. Today suggestions includes pause and quiet controls. The shared composer replaces the two bottom entry buttons. No second assistant was added. See [the permission boundaries](ASSISTANT.md#optional-openai-use).

**Revisions after observation.** A cold restart left an empty file scope attached to an unrelated note. Store that scope only with its actual draft. The first wide answer put two links in an empty side column. Show the cited original there and keep the page number as a separate action. The initial [preview](screens/log/review.png) could cut through a word. It now marks omissions at a sentence or word boundary. A graphic cover exposed a disagreement between the excerpt and its link. Open its [actual page](screens/log/cover-original.png). A translated interface had left system-generated source labels in their old language. Translate the label for display and search, while preserving filenames and the user's words.

## Public introduction

[LocalSend](https://github.com/localsend/localsend) places downloads ahead of contributor details. [Aegis](https://github.com/beemdevelopment/Aegis) makes the Android audience and trust model explicit. [Loop Habit Tracker](https://github.com/iSoron/uhabits) pairs a brief explanation with actual screens. Borrow the short route to a working offline example. Skip the storefront grid, dense change history and badge wall. Put historical release checks, the full data boundaries and build instructions in linked guides. Keep the trailer, browser demo and Android screenshots clearly distinguished.

## One name across Android, download and Share

Keep **Tiho** in English and **Тихо** in Russian. Use **Private life journal for Android** as the English descriptor. In Russian, try “Тихо дневник Android”. A reader hearing *TEE-ho* may try *Teeho* or *Tikho*. Include both scripts in the README so a user can copy the correct spelling and check the publisher. The pronunciation risks below are hypotheses, pending speaker tests.

| Choice | Launcher EN / RU | GitHub heading | README and download | Trade-off |
| --- | --- | --- | --- | --- |
| Keep Tiho | Tiho / Тихо | TihoHealth | Tiho · Download for Android · Tiho-0.11.0.apk | Short even in the share row. Use the descriptor to disambiguate. |
| Add a noun | Tiho Journal / Тихо Дневник | tiho-journal | Tiho Journal · Download Tiho Journal | Indicates purpose in English. Russian share targets would lose part of the name. Journal also overlaps existing listings. |
| Match the repo | TihoHealth / Тихо Здоровье | TihoHealth | TihoHealth · Download TihoHealth | Easy to verify against the repository. Health suggests a narrower, more clinical product and is harder to spell from audio. |

**Collision check, 12 December 2026.** GitHub name searches for [Tiho](https://github.com/search?q=Tiho+in%3Aname&type=repositories) matched unrelated projects and [TihoHealth](https://github.com/search?q=TihoHealth+in%3Aname&type=repositories) matched this one. The [tiho-journal](https://github.com/search?q=tiho-journal+in%3Aname&type=repositories) query gave no clear project match. Web and store searches for Tiho, Тихо, Tiho Journal and TihoHealth found close matches in exactly this field, including [a Russian energy journal](https://apps.apple.com/ru/app/id6837381827), [an English mood journal](https://apps.apple.com/bo/app/mood-tracker-journal-tiho/id6824595710), [baby sleep](https://apps.apple.com/jo/app/tiho-baby-sleep-tracker/id6773020216) and [meditation on Google Play](https://play.google.com/store/apps/details?id=com.syne.tiho). The bare name also competes with [TiHo Hannover](https://www.tiho-hannover.de/en/university/the-tiho/about-tiho) in German. The Croatian [tiho](https://hr-en.dict.cc/?o=d&s=tiho) carries the intended quiet association but the common word weakens search.

Public trademark indexes returned [Kazakhstan 98444](https://openpatent.kz/trademark/98444-tiho) for Tiho including class 42 and [a US TIHO record](https://www.trademarkia.com/tiho-71609515) in construction. Queries for the longer names were inconclusive. [WIPO](https://branddb.wipo.int/en/quicksearch) required an interactive check and [Rospatent](https://searchplatform.rospatent.gov.ru/trademarks) did not return a searchable result here. These checks establish collision risk only. Obtain a territory and class review before a store expansion. No legal clearance or name availability is implied.

Keep the GitHub slug, update endpoint, package, certificate and single Tiho APK naming scheme. Proposed About text is “Private life journal for Android. Record a thought, find a document and follow up offline.” Suggested topics are android, kotlin, journal, offline-first and health-connect. Check both locale labels in Android, the APK digest, signature, in-place update and existing links before release.

[Two generated launch studies](screens/log/launch-concepts.png) pair the first screen with a leaf or a book. Keep the leaf. Its cut-out vein and small seed survive at share-sheet size without enclosing a second miniature page. The previous [cropped seed](screens/log/launch-crop.png) prompted a redraw inside Android's [adaptive mask](https://developer.android.com/develop/ui/compose/system/icon_design_adaptive). Use a themed monochrome layer and let the [system splash](https://developer.android.com/develop/ui/views/launch/splash-screen) end when the first frame is ready. These are frame samples from two actual returning-user launches on emulators, [narrow](screens/log/launch-narrow.png) and [expanded](screens/log/launch-wide.png). The icon, native window and page share the paper surface. There is no second launch screen or delay.

The material below documents the **0.10 baseline**. See the [live journey matrix](JOURNEYS.md) for the current pass.

## Two generated concepts

Both boards use a compact Today screen, a Russian voice draft, two selected observations out of three and a square conversation with four recorded nights. These are image-generated studies. Text, times and chart details in them are illustrative. See the installed app below for the actual behavior.

**A · Editorial notebook, selected.** A single next step sits above waiting and change. A question comes before its evidence. The bottom edge stays available for speaking and writing.

![Generated concept A. Warm paper, forest drawing, large headings, one appointment and a reviewable voice draft.](screens/notebook/concept-journal.jpg)

**B · Day ribbon.** Times anchor the left edge, with a current event and a date rail. This makes sequences easy to scan. It makes an undated result look like a scheduled event and puts a sparse calendar between the person and the question.

![Generated concept B. Cool white timeline, blue time markers, a date rail and conversation beside the day.](screens/notebook/concept-ribbon.jpg)

**Decision.** Choose A for the daily page and dialogue. Use the chronological line from B only in Timeline, where time is the organizing fact. A person waiting for a result should see its source, with no invented due date or score. Keep the landscape as a quiet divider on Today and beside a wide answer. Omit it during recording and selection. The original illustration is the only generated asset in the product. Controls, labels, chart data and icons remain native.

## The installed Android app

All captures below use fictional records. [Evidence and limits](VERIFICATION-0.10.md) lists the revisions, conditions and checks.

| Journey | Published 0.9.0 | Signed 0.10.0 |
|---|---|---|
| About 360 dp wide | [Waiting item and a row of top actions](screens/notebook/before-360.png) | [Wednesday visit, waiting and a reachable draft](screens/notebook/rc3-360.png) |
| Expanded to 800 × 800 dp | [Today before](screens/notebook/old-wide.png) | [Visit on the left, coverage and changes on the right](screens/notebook/today-wide.png) |
| Reopen a recording | [Immediate replacement prompt](screens/notebook/old-draft.png) | [Playback and continuation first](screens/notebook/resume.png) · [wide](screens/notebook/rc3-800-draft.png) |
| Review a thought | [Previous Today](screens/notebook/old-today.png) | [Record](screens/notebook/listen.png) · [edit and choose](screens/notebook/choose.png) · [wide](screens/notebook/choose-wide.png) · [return and undo](screens/notebook/rc3-saved.png) |
| Week | Four nights displayed as a rounded decimal | [Hours and minutes, missing nights and sources](screens/notebook/week.png) · [dialogue and evidence together](screens/notebook/week-wide.png) |

<p>
  <img src="screens/notebook/timeline.png" width="30%" alt="Timeline search, date line and manual add button">
  <img src="screens/notebook/care.png" width="30%" alt="Care shows the visit, documents and an undated waiting item">
  <img src="screens/notebook/settings.png" width="30%" alt="Settings gives priority, local context and optional suggestions first">
</p>

The implemented version keeps a single filled primary action in the dock. The text entry remains outlined and both have labels at normal sizes. A chart shows hours and minutes from the actual records. Dates and blank days are available as a text alternative. A separate [document search result](screens/notebook/search.png) opens the correct page. Screen text never comes from an illustration.

## Reuse these pieces

- [Notebook](../app/src/main/java/app/tiho/health/Notebook.kt) owns the surfaces, rules, headings, action styling, landscape and `JournalDock`. Default paper is `#FBF8F1`, ink `#202822`, secondary text `#535E56` and pine `#095C4B`. Computed contrast against paper is 14.3, 6.4 and 7.5 to one respectively. White on pine is 7.9 to one. Error text also states the problem in words.
- Use the system bold serif for page and section headings, the Android sans face for reading and buttons. Leave room for longer Russian verbs. Primary mic and text targets are at least 54 dp high. Preserve content descriptions when labels collapse. At [320 dp and 200% text](screens/notebook/rc3-max-editor.png), the mic uses its accessible icon and the main verb stays on one line.
- [AdaptiveColumns](../app/src/main/java/app/tiho/health/AdaptiveColumns.kt) measures the space a view actually gets. Its defaults are 602 dp minimum and a font scale up to 1.35 for two panes. Callers may require more space. Place the decision first and its evidence second. Stack for large text. Keep the field, selection, source ID and current screen through resize.
- [DialoguePage](../app/src/main/java/app/tiho/health/DialoguePage.kt) is a presentation surface for the existing [CompanionDesk](../app/src/main/java/app/tiho/health/CompanionDesk.kt). It follows the editor when the IME appears. Keep Back and Cancel tied to the entry point. A completed reply is different from a draft awaiting a choice.
- [VoiceDraft](../app/src/main/java/app/tiho/health/VoiceDraft.kt) records and combines local audio. [Conversation](../app/src/main/java/app/tiho/health/Conversation.kt) separates meal and dialogue drafts. [LocalIntake](../app/src/main/java/app/tiho/health/LocalIntake.kt) receives direct user words only. [CaptureReview](../app/src/main/java/app/tiho/health/CaptureReview.kt) keeps partial choices and asks for missing information. [Store](../app/src/main/java/app/tiho/health/Store.kt) owns atomic writes and guarded undo.
- [TodayOverview](../app/src/main/java/app/tiho/health/TodayOverview.kt) and [LocalReply](../app/src/main/java/app/tiho/health/LocalReply.kt) share daily priorities and [dated series](../app/src/main/java/app/tiho/health/DaySeries.kt). A PDF and its values count as one change. Use a source or a concrete next action, and preserve gaps. Dates of import, observation, waiting and scheduled events have different meanings.

## Before changing a pattern

Reproduce the original journey, inspect the compact and expanded versions with a keyboard, turn off animations and increase type. Verify controls are reachable by label, give charts a dated text equivalent and test taps on the installed app. Record where the flow returns after cancellation. Treat TalkBack reading order and a physical hinge as separate device checks. Do not infer those results from the emulator screenshots.
