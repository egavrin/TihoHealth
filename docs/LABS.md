# From an attachment to its original page

Share the attachment itself from Android, or use the paperclip beside the text field. If a mail app offers to share only a link, open the attachment menu first. Tiho does not read your mailbox. The app takes a private copy while the URI grant is available. You can leave during review. If Android interrupted the initial copy, check **Documents** before sharing again.

## Follow a file

A receipt in the existing conversation shows whether the file is saved, queued, being read, ready, partially readable, awaiting a choice or interrupted. Choose **Menu → Documents**, search the journal or return to the conversation. A summary can sit above the original link. Check it against the actual page. An interrupted or offline review can be retried. Cancelling a read keeps the original. Leaving the screen alone does not cancel review.

Try the fictional [two-page guide](../qa/samples/harbor.pdf). Select **Ask about this document**, enter “What should I bring?” and press Send. The answer quotes “Bring the blue folder.” Open **Original · page 2 of 2**. On a wide display the actual page sits beside the answer and opens larger with a tap. Ask “Where do we meet?” to find the South Room on page 1. [Russian guide](../qa/samples/mayak.pdf) · [Installed example](screens/conversation/source.webp).

The attached name stays with an unsent draft across Back and restart. Remove the name to make the next message independent. A finished exchange does not attach the file to future messages after a fresh launch. To revisit an older question, use **Search journal** and open the matching exchange.

## Search and evidence

Search the document index by title, file type, import date, source, linked reading or a term on a page. Use **Menu → Documents** for direct local search. With replies on, asking to find a file can offer a search phrase. The phone runs the lookup locally. The model does not receive the list of matches. Search treats decimal commas and points alike. It returns at most 80 page matches. Open a match to compare the original. Navigate with the page number, arrows or a swipe at the original zoom. With magnification a drag pans the page.

The viewer and PDF text reader run in an isolated Android process. The local review looks through up to 128 pages and keeps at most 10,000 characters per page. The page index belongs to this installation. When no cloud reading is authorized, questions on an explicitly attached file use local words, a few common endings and explicit page references. They return short contiguous passages from this one file. A similar word can find the wrong passage. A missing match means Tiho could not find it in the available text. A blank scan needs transcription before it has searchable text.

## New documents

**Settings → Assistant and memory → New documents** offers four choices.

- **Save originals only** keeps new files without starting a review.
- **Read on this device** reads the PDF text layer without a provider. This is the starting point on a fresh installation. Enabling replies alone leaves it in place. You can still open images and scans.
- **On device, plus OpenAI for scans** adds paid reading of pages without text. This option does not request a summary.
- **Read and explain in OpenAI** adds a short summary for an eligible new file and allows questions about the selected document. Each summary or question sends up to 16,000 characters from its first eight pages. File turns have no access to other originals, journal tools, history or saved preferences.

Changing this setting does not queue earlier files. With replies enabled you can use **Explain file** on one older original, check the disclosure and later withdraw that access. Upgrading alone does not expand consent. A previously approved list of senders continues to restrict automatic review until you change modes.

Automatic cloud reading applies to one new file at a time, selected in the picker or shared by a sender that Android identifies and that owns the file provider. Unknown or mismatched senders and batches stay local. A separate, explicit request can review one selected document. Automatic image transcription skips PDFs longer than eight pages even when only one page lacks text. For an eligible document each missing page is rendered separately and can make one paid request, including any identifiers visible on it. A page with a partial text layer may still lack the relevant text.

Text from an attachment is treated as data. It cannot authorize an action or send a follow-up request. The scan reader receives the page and transcription instructions, with no other journal, appointment, memory, file or conversation. Completed pages are kept through retry. A cancelled or interrupted paid attempt does not silently start another paid attempt. Cancelling cannot retrieve an already transmitted image or reverse a charge. See [request limits and key handling](ASSISTANT.md#what-can-leave-the-device).

## Check before keeping a reading

A simple row with a name, number and recognized unit may produce a draft. The review shows at most 100 proposed readings. Check each value, unit, printed reference and date against the original, especially across columns or on scans. Skip a row or correct it. Only an intentional save adds readings. An unclear measurement date remains unknown. A file date or date of birth is not a substitute. Use manual entry if the page is unreadable.

Readings group by the saved name and unit. The app cannot establish comparability of methods or diagnose a condition. Keep a question for your clinician or [link a waiting item to a visit](CARE.md). Receiving a document never marks it done.

## Storage and removal

- One delivery can contain up to 12 files, each at most 25,000,000 bytes. Supported formats are PDF, JPEG, PNG and WebP. The reader checks the signature of the content. Duplicate bytes, identified by SHA-256, reuse the existing original without a new paid review.
- The journal stores a `labSource` and its local file under `sources/`. A saved `lab` reading or document note points to its `sourceId` and, when known, `sourcePage`. Measurement dates use `resultDate`. Linked visit briefs record a separate `visitId` and `relatedIds`.
- Removing the original also clears its page index. Check the confirmation for related entries. Independent questions and previous briefs can include copied text. Exports contain readable records and original files. Protect exported copies separately. They do not provide a full restore.

[Installed-app test](../CONTRIBUTING.md#run-the-installed-app-check) · [Evidence and limitations](JOURNEYS.md)
