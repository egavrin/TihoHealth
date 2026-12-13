# Try a note for tomorrow

[Open the offline walkthrough](conversation.html) · [Watch the 58-second film](Tiho-0.12.mp4) · [English captions](Tiho-0.12.vtt)

On GitHub, use **Download raw file** on the HTML file, then open it in a browser. All examples are fictional. The walkthrough runs offline in one file. It never asks for microphone, file or notification access. Its audio is a sample. It stores nothing and cannot run the assistant or schedule a reminder.

1. **Voice** plays a sample request to call a clinic tomorrow at nine. Send it directly or stop, review and replay it.
2. **Reminder** shows the transcript and the proposed time. Check **Why now**, cancel an edit and then set the example reminder. Tap the date to find it again.
3. **Document** opens the sample visitor guide. Ask what to bring, then check the second page.
4. **Unfold** places the answer next to that same page. Enlarge it or fold back.

Try the highlighted controls on the captured screen or the larger buttons beside it. The left and right arrow keys step back and forward. Escape goes back. Switch the guide between English and Russian at any time. The Android captures are in English.

## What the film shows

The film uses Android 17 emulator screen recordings from the 0.12 development builds. We edited separate takes for time. The guide is [a two-page PDF](../../qa/samples/harbor.pdf). The conversation, transcript, reminder and cited page came from the installed app. This example had English, microphone access, replies, suggestions and automatic analysis of eligible new files enabled. It omits setup and the Android notification prompt.

An isolated host forwarded only the reviewed fictional requests to OpenAI. [ElevenLabs](https://elevenlabs.io/) supplied stock narration and the sample voice that was fed into the emulator. The soundtrack uses the clean input recording. Tiho uses the phone's speech engine for read-aloud. It does not connect to ElevenLabs. See [the verification notes](../VERIFICATION-0.12.md) for limits.

## Check and package

```powershell
py -3 qa/package_demo.py Tiho-demo.html
```

The source is [conversation.html](conversation.html). The [packager](../../qa/package_demo.py) verifies the inline script and style hashes, offline policy, translations, reachable scenes and embedded samples. It emits a byte-equivalent copy with LF line endings. After editing the script or styles, review them and update the corresponding SHA-256 CSP hash. Keep the offline policy. Exercise the whole route on a narrow and a wide display with network and permissions disabled.

The [0.11 release](https://github.com/egavrin/TihoHealth/releases/tag/v0.11.0) has its own text sandbox and 56-second film. Its [older source](index.html), sample files and [captions](Tiho-trailer.vtt) stay available for reproducing that release. Use `--legacy` only for that bundle.
