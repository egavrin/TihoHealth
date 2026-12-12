# Try the journal without an Android installation

Open the single **Tiho-demo.html** asset from the [0.11 release](https://github.com/egavrin/TihoHealth/releases/tag/v0.11.0) in a browser. The sample is in English with a Russian switch. It keeps everything in the current page. Reload or restart to clear it. Please use fictional input.

1. Send the prepared note, or tap the microphone to play the sample and check the words. Undo restores the draft.
2. Enable suggestions and open **Why now**. Inspect the note, dismiss it or try saving a time. This creates a sample entry in the demo timeline. There is no system alert.
3. Use the paperclip. Ask **What should I bring?** Check page 2, then ask **Where do we meet?** and check page 1. The two predetermined answers demonstrate the path through the [English](../../qa/samples/harbor.pdf) and [Russian](../../qa/samples/mayak.pdf) guides. The original page images are local renderings of those PDFs. Other questions get a no-match message.

The demo does not run the Android implementation, use a model or request microphone, calendar, health, camera or file access. It has no analytics. Network connections are denied by its content security policy. The Android app implements the actual capture, document reading and local matching independently.

## Reproduce the standalone file

From the repository root, run with Python 3.10 or newer.

```powershell
py -3 qa/package_demo.py Tiho-demo.html
```

The [builder](../../qa/package_demo.py) embeds the styles, script, existing lake illustration, audio and four page renderings. Open the result in airplane mode and repeat the three steps with both language choices. Exercise Enter to send and Escape to return, denial of device permissions, a missing answer and a reset. Compare 390 × 844 with 1536 × 1024.

## About the trailer

The **Tiho-trailer.mp4** release asset is a 56.3-second edit of real Android screen recordings on a disposable Android 16 emulator. The fictional appointment, PDF and recording are the same ones used here. The app was already configured for English, microphone permission and OpenAI transcription on Stop. Reminder suggestions and notifications are turned on in the film. The PDF has a text layer and is read locally. The footage is from the 0.11 development build. The viewer can enable the English subtitle track or use the [WebVTT captions](Tiho-trailer.vtt).

The sample speech and narration use synthetic stock voices by [ElevenLabs](https://elevenlabs.io/). No live microphone or real health records were used. The demo audio is pre-recorded. The Android app does not call ElevenLabs.
