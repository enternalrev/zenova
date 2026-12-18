# Zenova

**Zenova is a hands-free AI voice assistant for Android with a 3D anime companion (Zenova, a Latina girl), built from the ideas and voice-service architecture of the AntiGem 2.0.9 source.**

Say **"Zenova"** from anywhere — even with the screen off — and she wakes up, listens, answers out loud and can control your phone.

## Download

Grab the latest signed APK from [Releases](https://github.com/enternalrev/zenova/releases/latest/download/zenova.apk) or build it from Actions.

Package / application ID: `ai.zenova.assistant`

---

## What she can do

### Voice & wake word
1. **Wake word "Zenova"** — say "Zenova" (also "hey Zenova", "ok Zenova", "oye Zenova", "hola Zenova") to activate.
2. **Fuzzy wake-word matching** — common mishearings (zenovia, senova, xenova, zenover, zanova…) still wake her.
3. **Background foreground service** — keeps listening with an ongoing notification, mic foreground-service type.
4. **One-shot talk** — "Zenova, open YouTube" runs immediately after the wake word; or just say "Zenova" and she waits for your command.
5. **Natural voice conversation** — speech recognition with partial results and silence auto-send.
6. **Text-to-speech replies** — adjustable voice speed and pitch, selectable language (en-US, es-ES, hi-IN…), test-voice button.
7. **Quick Settings tile** — pull down the shade and tap Zenova to talk from any app.
8. **Floating "Z" orb** — draggable overlay bubble: tap to talk, long-press to open the app.
9. **Boot auto-start** — hands-free mode and the orb come back after reboot/update.
10. **Haptic feedback** — soft vibration when she wakes.

### Phone actions (work offline, no model needed)
11. **Open any installed app** by name ("open WhatsApp", "launch Instagram", "open settings").
12. **Open URLs / websites** and **Google / YouTube search**.
13. **Set alarms** ("set alarm for 7:30 am") and **timers** ("set timer for 10 minutes").
14. **Call / dial** numbers and open the **SMS composer** with a message.
15. **Flashlight** on/off, **volume** up/down/mute/max, **media** play/pause/next/previous.
16. **Notes** — "take a note: buy flowers" and "read my notes".
17. **Calculator** — safe on-device math evaluator ("calculate 128 * 4", percentages, sqrt…).
18. **Weather** for any city via Open-Meteo ("weather in Miami").
19. **Battery, time, date and device info**.
20. **Accessibility actions** — type text into the focused field, Home, Back, Recents and notification shade via the optional "Zenova device control" accessibility service.
21. **Clipboard** — copy dictated text when accessibility typing is off.

### AI & models
22. **Built-in providers** — OpenAI, OpenRouter, Anthropic Claude, Google Gemini, DeepSeek, Groq, Mistral, xAI Grok, Antigem / FreeLLMAPI gateway, Ollama, LM Studio and any OpenAI-compatible endpoint.
23. **Add custom models** — Settings → Custom models: name, base URL, comma-separated model list, optional API key; added models appear in the provider picker like built-ins.
24. **Streaming replies** with temperature, max-token, model quick-pick chips and an editable system prompt/personality.
25. **Encrypted API keys** — stored with AES-GCM keys in the Android Keystore, never in plain text.
26. **AI device directives** — the model can emit `[[ACTION:open_app|youtube]]` (and other actions) to control the phone mid-conversation.
27. **Voice conversation memory** — the last exchanges are kept for context (unless Private mode is on).

### 3D companion & UI
28. **3D Zenova anime model** — a procedural Latina anime girl rendered in three.js inside the app (bundled, works offline): warm tan skin, long wavy dark hair, big brown anime eyes, gold hoop earrings, hibiscus flower, coral off-shoulder top and denim.
29. **Animated states** — idle breathing/sway/blink, listening pose (hand raised, head tilt), thinking pose (hand on chin, eyes up), speaking lip-sync driven by TTS amplitude.
30. **5 accent themes + dark/light/system** — Sunset Coral, Electric Violet, Neon Mint, Ocean Blue, Rose Gold.
31. **Chat screen** with streaming text, conversation history and new-chat.
32. **History screen** — saved conversations, notes, voice command log and remote-config preview.
33. **Private mode** — nothing is saved when enabled.
34. **User name memory** — Zenova knows who she is talking to.

### Updates & remote config
35. **In-app OTA updater** — checks GitHub Releases, downloads the new signed APK and opens Android's installer over the current app (same key + applicationId), keeping chats and settings.
36. **Remote config ("secrets")** — `config/zenova.json` on GitHub is fetched at launch and cached: edit it to push announcements, wake phrases, system-prompt additions, extra model providers and feature flags to installed apps **without reinstalling**.
37. **GitHub Actions APK workflow** — push a `v*` tag or run the workflow with a version to build, sign and publish `zenova.apk` + `zenova-<version>.apk`; pushes/PRs build a debug APK artifact.

---

## Releasing an update (no reinstall)

The workflow is `.github/workflows/android.yml`:

- **Tag `v1.0.1`** (or **Actions → Android → Run workflow** and enter a version) → signed release APK attached to a GitHub Release marked latest. `versionCode = major*10000 + minor*100 + patch`.
- **Push to `main` / PR** → unsigned debug APK artifact (`zenova-debug.apk`), no release.
- Installed apps check `releases/latest` on launch (Settings → Updates), show the update card, download and install in place.

### Signing secrets

Release builds need these repository secrets (already configured on `enternalrev/zenova`, same upload key as Enternalrev AI so the keystore backup is shared):

| Secret | Value |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | base64 of the upload keystore (`.jks`) |
| `ANDROID_KEYSTORE_PASSWORD` | keystore password |
| `ANDROID_KEY_ALIAS` | key alias (`enternalrev`) |
| `ANDROID_KEY_PASSWORD` | key password |

Keystore backup lives at `~/.keystores/enternalrev-ai-release.jks` on the setup machine. Losing it means users must uninstall/reinstall once.

### Remote config

Edit `config/zenova.json` on `main` — installed apps pick it up on next launch (or Settings → Remote config → Sync now):

- `announcement` — banner text on Home
- `system_prompt_append` — extra personality/instructions
- `wake_phrases` — extra wake phrases
- `providers` — extra model providers shown in Settings
- `feature_flags` — flags displayed in Settings

API keys are **not** placed in the repo; each user enters their own, encrypted on-device.

---

## Permissions

| Permission | Why |
| --- | --- |
| Microphone | Wake word and voice commands |
| Notifications | Foreground service status and update alerts |
| Camera | Flashlight control |
| Display over other apps | Optional floating Z orb |
| Install unknown apps | In-app OTA updates |
| Accessibility (optional) | Type text and press Home/Back/Recents |
| Battery optimization exemption (optional) | Keep listening in the background |

## Build locally

```bash
cd android
./gradlew assembleDebug
# release:
ANDROID_KEYSTORE_FILE=/path/to/release.jks \
ANDROID_KEYSTORE_PASSWORD=... ANDROID_KEY_ALIAS=enternalrev ANDROID_KEY_PASSWORD=... \
./gradlew assembleRelease
```

## Credits

Voice-service architecture and product ideas adapted from the AntiGem 2.0.9 source (GPLv3); Zenova is an independent app with its own package, UI, avatar and voice pipeline. Built with Jetpack Compose, three.js and OkHttp.
