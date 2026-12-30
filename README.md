# Cirrus Fieldnote · Android edition

The Android app on this branch uses the paper and carbon palette, typography and field
studies of [Paul’s Design System](https://github.com/klaibercore/paulsdesign).
Tap the point field on the welcome screen or an empty conversation to resample it.

Build with `./gradlew :app:assembleDebug`. The app uses `dev.klaiber.cirrus.fieldnote`
with a `.debug` suffix for debug builds. You can install it alongside regular Cirrus.
Each edition has separate credentials, chats, projects and schedules. Register
`cirrus-fieldnote://spotify/callback` for Spotify sign-in. Hanken Grotesk and
JetBrains Mono ship under their bundled SIL Open Font Licenses.

See [Android prereleases](docs/RELEASING.md) for Fieldnote builds.
Only the Android app carries this design. Desktop and shared features follow the
standard branch documented below.

---

<div align="center">

# ☁️ Cirrus

**A multi-endpoint AI harness for Android, macOS, Windows and Linux. Chat, work with files
and run agents through Ollama, OpenAI, Claude, custom servers or Modal.**

[![CI](https://github.com/klaibercore/cirrus/actions/workflows/ci.yml/badge.svg)](https://github.com/klaibercore/cirrus/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/license-Apache%202.0-blue.svg)](LICENSE)
[![Kotlin](https://img.shields.io/badge/kotlin-2.4.10-7F52FF.svg?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Compose](https://img.shields.io/badge/Compose-Multiplatform-4285F4.svg?logo=jetpackcompose&logoColor=white)](https://www.jetbrains.com/compose-multiplatform/)
[![Android](https://img.shields.io/badge/Android-minSdk%2029-3DDC84.svg?logo=android&logoColor=white)](https://developer.android.com)
[![Desktop](https://img.shields.io/badge/Desktop-macOS%20·%20Linux%20·%20Windows-111111.svg)](#install)

</div>

---

## Install

<!-- The F-Droid link stays dead until the fdroiddata merge request is accepted. -->
[![Get it on F-Droid](https://fdroid.gitlab.io/artwork/badge/get-it-on.png)](https://f-droid.org/packages/dev.klaiber.cirrus/)
&nbsp;
[![Get it on GitHub](https://img.shields.io/badge/Get%20it%20on-GitHub%20Releases-24292f?logo=github&logoColor=white)](https://github.com/klaibercore/cirrus/releases)

### Android

- **[Obtainium](https://github.com/ImranR98/Obtainium)** — add
  `https://github.com/klaibercore/cirrus` and it tracks each release automatically. The
  recommended path.
- **[GitHub Releases](https://github.com/klaibercore/cirrus/releases)** — signed APK with a
  `.sha256` beside it.
- **F-Droid** — recipe written, submission pending. See [F-Droid](#f-droid).

### Desktop

Every release carries a package per platform, each with a `.sha256` beside it:

| Platform | File | Notes |
|---|---|---|
| macOS | `cirrus-<version>-macos-arm64.dmg` | Apple Silicon only; unsigned and not notarized — see below |
| Linux | `cirrus-<version>-linux-amd64.deb` | `sudo apt install ./cirrus-<version>-linux-amd64.deb` |
| Windows | `cirrus-<version>-windows-x64.msi` | Unsigned — SmartScreen will warn |

> **Intel Macs.** There is no prebuilt package: GitHub has retired its Intel macOS runners, and a
> DMG bundles a JRE for one architecture, so the Apple Silicon build genuinely will not run. Build
> it yourself with `./gradlew :desktop:packageDmg` on the machine — it needs only a JDK 17.

> **On signing.** The Android APK is signed with a key whose fingerprint is identical across every
> release. The desktop packages are **not** code-signed: an Apple Developer ID and an Authenticode
> certificate are annual costs this project does not carry. macOS will refuse the first launch —
> right-click → Open, or `xattr -d com.apple.quarantine /Applications/Cirrus.app` — and Windows
> SmartScreen will warn. Verify the `.sha256` instead, and build it yourself if that is not good
> enough for you. It is one command.

Or build either yourself — see [Building](#building).

---

## Screenshots

| | | |
|:---:|:---:|:---:|
| ![Model picker filtered to vision-capable models, each card showing capability chips](docs/screenshots/01-model-picker.png) | ![Parameters sheet with reasoning effort and sampling controls](docs/screenshots/02-parameters.png) | ![A Python code block with syntax highlighting](docs/screenshots/03-markdown-code.png) |
| **Filter to the models that can actually do the job** — chips come from `/api/show`, not the name | **Every knob explained, and off unless you turn it on** — the server's own default is used otherwise | **Markdown that survives streaming**, with a real lexer for code |
| ![GitHub settings showing tool switches with write actions off](docs/screenshots/04-github-tools.png) | ![Connection settings showing the key stored encrypted](docs/screenshots/05-keystore.png) | |
| **Let the model read your repositories** — writes are a separate switch, off by default | **Your key never leaves the device**, encrypted with an Android Keystore key | |

---

## Why Cirrus?

- Choose Ollama, OpenAI (GPT and Codex), Claude, a Chat Completions server or Modal.
  The active destination appears above the composer.
- Give models access to selected tools, from GitHub and MCP to device actions.
  Use Focus for a conversation without tools or recalled memory.
- Keep your settings and conversations on each device. Review [privacy](#privacy)
  and [platform differences](#platform-differences) before connecting a hosted service.

---

## Features

| | |
|---|---|
| 🧠 **Capability-aware model picker** | Cards showing parameter count, quantization, on-disk size and context window, with labelled capability chips. Filter by vision, reasoning, tools, cloud or local. |
| ⚡ **Streaming** | Read NDJSON from Ollama and server-sent events from Responses, Messages and Chat Completions. Billing after cancellation depends on the provider. |
| 📵 **Answers finish without you** | Switch threads or leave the screen mid-answer and the reply keeps streaming. On Android that means a foreground service you can stop from the notification; on the desktop the window simply is not the thing that owns the turn. |
| 🤔 **Reasoning traces** | `thinking` deltas stream into a collapsible section, with effort control for models that support it. Collapsed while it is being written — a trace is usually longer than the answer it precedes, and rendering one that grows by a token every few milliseconds costs a layout pass over the whole of it each time. Open it and you get the opening — where a model states the problem and picks an approach, which is the part that explains the answer — with all of it once it finishes. |
| 🔧 **Tool calling** | Bounded multi-round tool loops. Web search, page fetch and the GitHub tools. Spend the round budget and the model is asked once more without tools, so a turn ends on an answer rather than on a call nobody ran. A turn's calls collapse into one line in the transcript — how many steps, which tools, how long — because provenance should not out-weigh the answer it belongs to. |
| 🐙 **GitHub integration** | Read code in public *and* private repos, search, browse trees, read issues and PR diffs. Opening issues, commenting, posting reviews and committing files are behind a separate, default-off switch. |
| 🔌 **MCP servers** | Attach any Model Context Protocol server and its tools join the model's set. Both HTTP transports (streamable and SSE), auto-detected, each server's token sent only to it. A short catalogue of known servers — GitHub, Spotify, Sentry, Linear — makes attaching one a tap rather than a URL to go and find. |
| 🧩 **Skills** | Install a page of instructions for one kind of job from the public library at [skills.sh](https://skills.sh) — the registry behind `npx skills` — and browse it from an Explore page that opens on subjects rather than an empty search box. The model is told only what each installed skill is *for*; it loads the instructions when it picks one, so a library costs a line per skill until one is actually the right one. Most of the registry is written for coding agents with a terminal, so the instructions arrive with a note to take the method and drop everything that assumes a development machine. |
| 📤 **The model can hand you a file** | It writes into a private scratch space, so a path in there was never something you could act on — `save_file` copies what it made into your Downloads and tells you the name it landed under. |
| 🗂️ **A file browser for the scratchpad** | Everything the shell has written in a conversation, grouped by the job it belongs to, with a viewer that knows the difference between formats: markdown as prose, CSV as a table with its quoted fields intact, JSON and HTML and source highlighted, images decoded, and an honest "nothing to show" for anything binary. A download button on every file puts it in your Downloads. Before this the only way to see your own working files was to ask the model to print them back at you one `cat` at a time. |
| 📥 **Download a file, as it is** | `web_fetch` flattens a page to prose, which is right for reading it and wrong for everything else. `download_file` saves the actual bytes — HTML, CSV, JSON, a log — into the shell's scratch folder, so the model can then `grep`, `head` and `wc` over the real thing rather than a summary of it. |
| 🔊 **Read aloud, abridged** | An answer built to be skimmed is six minutes of audio read out in full, with no way to skip the part you did not need. Long answers are condensed by your own model into a minute or so — what it concluded, the reasoning that matters, and where the rest is — while short ones are read word for word. Turn it off and get every word. ElevenLabs if you want a better voice; the device's own if you do not. |
| 🎵 **Spotify** | Search, your playlists and saved music, what is playing, playback control, and playlist edits. Signs in with OAuth/PKCE using a client ID you create, so no secret ships in the app. Playback control needs Premium — when Spotify refuses, Cirrus falls back to the phone's own media buttons, which work on any account and with any player. |
| 🖥️ **A shell, safely** | Run commands on the phone for the small mechanical jobs. What may run is decided *before* anything does, from an allow list you can read in one sitting: no unlisted program, no absolute paths, no `..`, no `$(…)`, nothing that runs another program on the command's behalf. The working directory is a scratch folder in Cirrus's own cache, and it is the entire reachable world. Text to work on is piped to the command rather than quoted into it, files are grouped by the job they belong to, and idle jobs are cleared up without being asked. It is also honest about what it is not: compilers, package managers, runtimes and web servers are refused by name with the reason, so a model does not spend your turn discovering that a phone cannot build a website. |
| 🕰️ **The clock, the calendar, this machine** | A model has no clock, so left alone it answers "how long until Friday?" from the year it was trained in. It can now ask: the exact time in your zone, a month laid out, and what this device actually is — down to which shell programs this particular machine ships with. |
| 📍 **Where you are** *(Android)* | For the weather, what is nearby, travel time. Coarse accuracy only, by design rather than as a fallback, and off until you turn it on. Never in the background, and never from a scheduled agent. |
| 🔐 **One switch for write actions** | Anything that changes something outside Cirrus and cannot be undone from inside it — a GitHub issue, a commit, a Spotify playlist, an MCP tool that has not declared itself read-only — is behind a single default-off switch. Reversible things, like pausing music, are not writes and stay available. |
| 🧭 **The model knows its own settings** | Refused a tool because a switch is off, it is told *which* switch and where to find it, instead of concluding the app cannot do the thing at all and telling you so. |
| 🎙️ **Voice dictation** *(Android)* | Speak into the composer with a live level meter. Prefers Android's on-device recogniser, so audio need never leave the phone. |
| ✍️ **Markdown that survives streaming** | A hand-written CommonMark subset tolerant of half-finished input, with a real lexer for syntax highlighting — not regex passes that mistake `//` inside a string for a comment. LaTeX maths is *typeset* — real fractions, radicals and stretched delimiters, laid out by TeX's rules in miniature — while still copying as text. |
| 🏷️ **Self-maintaining titles** | Threads are named from their content and re-summarised as they grow, throttled so a long session costs a handful of short requests. Rename one yourself and it is never overwritten. |
| 🌿 **Branch any conversation** | Fork from any message, edit-and-resend, regenerate, export to Markdown. |
| 🎛️ **Full sampling control** | Temperature, top-p, top-k, min-p, penalties, seed, `num_ctx`, `num_predict`, stop sequences, JSON schema output, `keep_alive` — each independently overridable, each explained. |
| 🎨 **A design system, not a theme** | Monochrome by design, after ollama.com: hairline borders instead of shadows, a full pill on anything pressable, two radii, and a rounded display face over the platform's own body face. No dynamic colour — deriving a scheme from the wallpaper is precisely destructive of a design that committed to zero chroma. |
| ⏰ **Agents that run without you** | A prompt on a schedule — a morning briefing, a Friday review, a nightly watch on something. Every attempt is recorded with its duration, tool calls and token count, so an agent that has been failing all week says so instead of showing you last Tuesday. Their answers are real threads you can read, branch and reply to, kept out of your conversation list until you do. |
| 🚀 **A setup that proves itself** | A first-run wizard that walks from "where are your models?" to a working request, links out to create the key, and ends by offering an agent to start with. It can be skipped, and re-run later from Settings. |
| 🖥️ **The same app on your desktop** | macOS, Linux and Windows, from the same codebase — a shared transport, platform-specific tools, the same monochrome design system, laid out for a window rather than a phone. Conversations, agents and memory are per-install, without automatic sync. |
| 🔒 **No telemetry, ever** | No analytics, no crash reporter, no third-party backend. Every network destination is one you switched on yourself, and each has its own HTTP client so no service can ever be handed another's key. |

---

## Quick start

```bash
git clone https://github.com/klaibercore/cirrus.git
cd cirrus

./gradlew :app:installDebug           # onto a connected Android device
./gradlew :desktop:run                # or just run it here
```

### Connect a model

Choose a destination in setup or **Settings → Connection**. Cirrus uses one active endpoint
per installation. Bookmark an address to reuse it later. Bookmarks contain no keys.
Selecting a bookmark fills the editor. Apply the URL before entering a key. Changing it clears the old key and
default model. Review existing agents and memory settings before switching services.
Start a new chat to avoid sharing a previous thread with the new provider.

| Service | Address | Credential |
|---|---|---|
| Ollama on this desktop | `http://localhost:11434` | Usually none |
| Ollama Cloud | `https://ollama.com` | [Ollama key](https://ollama.com/settings/keys) |
| OpenAI (GPT and Codex) | `https://api.openai.com/v1` | **Continue with ChatGPT** or [OpenAI API key](https://platform.openai.com/api-keys) |
| Claude | `https://api.anthropic.com/v1` | [Anthropic API key](https://platform.claude.com/settings/keys) |
| Chat Completions server | `https://host.example/path/v1` | Server bearer token if required |
| Modal Model API | Dashboard service URL with `/v1` | Proxy token in `wk-ID.ws-secret` form |

Android requires HTTPS for model endpoints. Use a trusted HTTPS gateway for a local
server. Desktop supports keyless HTTP for local servers. HTTP sends messages in clear text.

#### Choosing a model

Select a provider in setup. For key-based connections, paste the raw key. **Test connection** in setup lists models
without generating text. Type a model ID to narrow the results or enter an exact ID if model
listing is unavailable. Access depends on your API account. OpenAI and Claude API billing is
separate from consumer chat subscriptions. Settings **Test** generates a short reply and can
incur charges (up to 16 output tokens on OpenAI, one elsewhere). Suggestions, titles, memory
jobs and scheduled agents can also generate requests.

| Provider | Discovery and generation | Tool follow-up |
|---|---|---|
| [Ollama](https://docs.ollama.com/api/chat) | `GET /api/tags`, `POST /api/show`, `POST /api/chat` (NDJSON) | Assistant tool calls and named tool messages |
| [OpenAI](https://developers.openai.com/api/docs/guides/function-calling) | `GET /v1/models`, `POST /v1/responses` (SSE) | Output items with encrypted reasoning and matching function call IDs |
| [Claude](https://platform.claude.com/docs/en/build-with-claude/streaming) | `GET /v1/models`, `POST /v1/messages` (SSE) | Assistant blocks and grouped user tool results |
| Custom servers and Modal | `GET /v1/models`, `POST /v1/chat/completions` (SSE) | Tool messages with matching call IDs |

#### OpenAI and ChatGPT plans

Choose **OpenAI → Continue with ChatGPT** in setup or Settings. The system browser
asks you to authorize Cirrus. Return to Cirrus on the same device, choose a model
from your account and continue. [OpenAI’s open-source sign-in preview](https://developers.openai.com/siwc/token-sharing-open-source)
requires plan permission. Check [usage limits and credit settings](https://chatgpt.com/settings/usage)
before enabling automatic requests. No API key fallback occurs when you hit a limit.
Plan discovery uses your account’s listed models. [Preview limits](https://developers.openai.com/siwc/token-sharing-open-source/preview-limitations)
require streaming and prevent Cirrus from setting output token caps and temperature.
Sign out and forget the account before switching accounts or entering an API key.
Claude uses Anthropic API keys only.

For [Codex](https://developers.openai.com/api/docs/models/gpt-5.3-codex), select OpenAI and
choose a compatible ID available to your signed-in account or API project. Cirrus runs its own tools
without requiring the Codex CLI. OpenAI requests set
`store: false`. Provider retention and abuse monitoring policies still apply.

#### Modal

1. Open the [Modal dashboard](https://modal.com/model-apis) and copy the service URL
   and exact model name from the request example for your Model API.
2. Select **Modal Model API**. Paste the HTTPS service URL ending in `.modal.direct`
   or `.modal.run`. Cirrus adds `/v1` automatically and accepts URLs already ending in
   `/v1` or `/v1/chat/completions`. For a custom domain choose **Ollama or custom endpoint**
   and include `/v1`. Tap **Continue**.
3. Enter the proxy token ID, a period and the proxy token secret as one key. Omit
   the word `Bearer`. Use a token scoped to the intended environment.
4. Choose a discovered model or enter the model ID manually. The setup probe lists
   models. **Test** in Settings sends a short generation capped at one output token.
   Shared Model API tokens are billed separately from monthly compute credits. Check [current rates](https://modal.com/docs/guide/model-api-pricing).
   Automatic titles, suggestions, memory consolidation and scheduled agents can also use credits.

Compatible servers need streaming Chat Completions with SSE and a final `[DONE]` event.
Model discovery uses `GET /v1/models`. Capabilities are estimates when no Ollama manifest
is available. Tool calling, images, reasoning and structured output depend on the deployment.
Ollama web search, fetch and runtime options such as keep-alive are specific to Ollama.
Custom Modal functions with arbitrary input formats need a compatible API in front of them.

### Focus and device controls

Turn on **Focus mode** in chat parameters to suppress tools, installed skill instructions
and memory recall. Cirrus refuses tool calls in this mode and skips focused threads during
memory consolidation. Existing messages, attachments and your system prompt still go to
the service. Focus applies to subsequent turns and does not erase history or stop other agents.
On a blank chat, parameters set the defaults for new chats.

Cirrus includes the client OS family in the chat system message, separately from the inference
server. This automatic hint excludes hostnames, usernames, paths and hardware identifiers.
Tools can provide additional information when enabled.

| Platform | Device features |
|---|---|
| Android | Focus requests screen capture protection in the chat window. Voice input, location, media controls and app actions use Android facilities. |
| macOS | Cmd+Shift+F toggles Focus. App tools discover application bundles and launch them with the system opener. |
| Windows | Ctrl+Shift+F toggles Focus. App tools discover Start Menu shortcuts. Unix shell execution is unavailable. |
| Linux | Ctrl+Shift+F toggles Focus. App tools read freedesktop launchers. Shell tools use a scratch workspace. |

---

## Shared workspace and local sites

**Settings → Workspace** opens a persistent directory shared across chats on one device.
Create and edit UTF-8 files, export a copy to Downloads or remove a file. Desktop stores
them in `projects/` under the application data directory. Android keeps them in private
storage outside the reclaimable scratch cache. Deleting a conversation leaves them intact.
To keep a chat file, open it in **Files**, select the folder icon, and choose a destination.
This works with model access off. Existing files are protected against accidental replacement.

Model access starts off. Enable **Allow model access** and switch on tools in the conversation
to use `workspace_read`. **Settings → Tools → Allow write actions** additionally enables
`workspace_write` for text or a file copied from that chat’s scratch topic. Focus mode blocks both.
Keep secrets out of this folder. Enabled agents can also access it. Cirrus limits writes to 256
files, 1 MiB per file and 16 MiB total.

1. Choose **Start a site** and save the example, or ask Cirrus to write `site/index.html`
   with relative links to CSS, JavaScript and images under `site/`.
2. Review the files, enable **Local web server**, then choose **Open site**.
3. After edits, choose **Refresh** and open the new link. Turn the switch off to stop serving.

The server binds to a random port on `127.0.0.1` and uses an unguessable path. Only a
snapshot of supported site assets is served. Keep URLs relative. Remote dependencies,
backend code, service workers and directory listings are unavailable. A process restart
turns the server off. The link only works on that device.

## Spotify Soloist on desktop

Follow [Spotify’s setup instructions](https://developer.spotify.com/personal/documentation/soloist/tutorials/getting-started)
for Linux, Apple Silicon macOS or x64 Windows. Soloist requires a personal Premium key.
Configure the key directly with Soloist and run `soloist --ws 127.0.0.1:9090`.
Select the device in Spotify Connect. Its control port has no authentication. Keep it on loopback.

Under **Settings → Music**, click **Refresh** to see playback status or use the controls.
To ask for a change such as “turn shuffle on”, choose **Suggest control**. Cirrus sends
your instruction to the selected model, then shows the proposed action. Only **Apply**
sends it to Soloist. This panel keeps playback metadata local. Model usage can incur charges.
The separate Spotify Web API integration still has its own setup and permissions.

## GitHub integration

Give Cirrus a token and the model can navigate your codebase mid-answer.

1. Create a token at [github.com/settings/tokens](https://github.com/settings/tokens).
   - **Classic**: the `repo` scope covers private repositories.
   - **Fine-grained**: read access to *Contents*, *Issues* and *Pull requests*; add write only for
     what you want the model to be able to change.
2. Settings → GitHub → paste the token, then turn on **GitHub tools**.
3. Leave **Allow write actions** off until you trust it.

| Tool | Reads | Writes |
|---|:---:|:---:|
| `github_list_repos` | ✅ | |
| `github_search_code` | ✅ | |
| `github_read_file` | ✅ | |
| `github_list_directory` | ✅ | |
| `github_list_issues` | ✅ | |
| `github_get_issue` | ✅ | |
| `github_list_pull_requests` | ✅ | |
| `github_get_pull_request` | ✅ | |
| `github_create_issue` | | ⚠️ |
| `github_comment` | | ⚠️ |
| `github_review_pull_request` | | ⚠️ |
| `github_create_or_update_file` | | ⚠️ |

> **The write gate is enforced at the HTTP client, not in the tool.** With writes disabled, the
> write tools are not even offered to the model, so it cannot try and fail — and a new mutating
> endpoint added later cannot forget the check.

Ask things like:

> *Read `ChatEngine.kt` in klaibercore/cirrus and explain how the tool loop terminates.*
>
> *What's still open on my repo tagged `bug`?*
>
> *Review PR #12 — focus on error handling, don't approve it.*

### MCP servers

Attach any [Model Context Protocol](https://modelcontextprotocol.io) server in Settings → MCP
servers and its tools join the model's set for the turn.

Both HTTP transports are supported — the current streamable-HTTP one and the older two-channel
SSE one — chosen per server and auto-detected when a server answers streamable-HTTP with the SSE
handshake. Adding a server *probes* it first: Cirrus reaches it and lists its tools before it will
let you save, because a URL that parses tells you nothing about whether attaching it would give
you anything.

Each server's token is sent only to that server. The MCP client has its own HTTP client that
attaches no credential of its own, because an OkHttp interceptor's `header()` replaces whatever the
request already carried — share a client between integrations and every attached server receives
somebody else's token.

> **MCP tools count as writes unless the server says otherwise.** `readOnlyHint` is an optional
> annotation most servers do not send, and "nobody said it was destructive" is not evidence. Every
> other tool here can be understood by reading it; an MCP tool is an arbitrary function on someone
> else's server, described by a sentence that server wrote about itself. The cost is real — an
> unannotated server offers nothing until **Allow write actions** is on — and it is the right side
> to err on.

---

## Architecture

Android and Compose Desktop compile the same transport from `shared/src/main/kotlin`.
The two modules have separate UI, persistence and device integrations. Both consume a
common stream of chat deltas and completed tool calls.

```mermaid
graph TD
    subgraph ui["ui — Jetpack Compose"]
        Chat[ChatScreen<br/>ChatViewModel]
        Settings[SettingsScreen]
        Picker[ModelPickerSheet]
    end

    subgraph domain["domain — pure Kotlin, no Android"]
        Controller[TurnController<br/>owns turns in flight]
        Engine[ChatEngine<br/>the turn protocol]
        Registry[ToolRegistry]
        Tools[WebSearch · WebFetch · Download<br/>GitHub × 12 · Spotify · MCP<br/>skills · shell · clock · memory]
    end

    subgraph data["data"]
        Ollama[OllamaClient<br/>NDJSON and SSE streaming]
        GitHub[GitHubClient<br/>REST v3]
        Mcp[McpClient<br/>JSON-RPC · both transports]
        Room[(Room · Android<br/>JsonStore · desktop)]
        Store[(Settings + secrets)]
    end

    Chat --> Controller
    Controller --> Engine
    Controller --> Room
    Service[GenerationService<br/>Android only] --> Controller
    Settings --> Store
    Picker --> Ollama
    Engine --> Registry
    Registry --> Tools
    Engine --> Ollama
    Tools --> GitHub
    Tools --> Mcp
    Tools --> Ollama
    Chat --> Room

    style ui fill:#4285F4,stroke:#1a1a1a,color:#fff
    style domain fill:#7F52FF,stroke:#1a1a1a,color:#fff
    style data fill:#3DDC84,stroke:#1a1a1a,color:#000
```

### One assistant turn

```mermaid
sequenceDiagram
    participant VM as ChatViewModel
    participant C as TurnController
    participant E as ChatEngine
    participant O as OllamaClient
    participant T as ToolRegistry

    VM->>C: start(conversationId)
    Note over C: application scope, foreground service up
    C->>E: respond(conversation, history, settings)
    E->>E: build request (system prompt, window, params, tools)
    E-->>C: RequestPrepared(json)
    E->>O: streamChat()
    loop per decoded chunk
        O-->>E: chunk
        E-->>C: ThinkingDelta / ContentDelta
        C-->>VM: live buffer, if this thread is on screen
    end
    alt model requested tools
        E->>T: execute each call
        T-->>E: results
        E->>O: streamChat() with tool messages
        Note over E,O: budget spent → ask again with no tools
    end
    E-->>C: Finished(stats)
    C->>C: persist the finished message
```

`ChatEngine` is deliberately free of persistence and UI concerns, so the whole turn protocol is
tested against a mock server rather than a device.

---

## Platform differences

The two builds are the same app, and where they are not, the reason is written down. The full
account is in [CLAUDE.md](CLAUDE.md#the-desktop-build); the parts that change what you can do:

| | Android | Desktop |
|---|---|---|
| **Secrets at rest** | DataStore, AES-GCM with a key that never leaves the Keystore | Cirrus's own data folder, **in the clear** — there is no Keystore to wrap them in |
| **Conversations** | Room database, app-private | A JSON file per store, in the same folder |
| **Scheduled agents** | WorkManager, so a missed 07:30 fires late | **Only run while Cirrus is open**; a missed window is skipped and the next one booked |
| **Dictation** | On-device `SpeechRecognizer` | Not available — a bundled model would dwarf the app |
| **Location** | Coarse, opt-in | Not available |
| **Read aloud** | Android TTS, or ElevenLabs | `say` / `spd-say` / `espeak` / SAPI, or ElevenLabs |
| **Media keys** | `media_control`, works with any player | Not available |
| **Spotify sign-in** | `cirrus://` app link | Loopback redirect on `127.0.0.1:8888` |
| **Packages** | Signed APK, stable fingerprint | Unsigned DMG / MSI / DEB — verify the checksum |

App discovery uses Android packages, macOS bundles, Windows Start Menu shortcuts or Linux
desktop entries. Device capabilities depend on operating system permissions and installed software.
Data does not sync between installations.

---

## Releasing

Every `vX.Y.Z` tag builds a signed APK and a desktop package for each platform, and publishes them
to the [Releases page](https://github.com/klaibercore/cirrus/releases) with a `.sha256` beside
each.

[Obtainium](https://github.com/ImranR98/Obtainium) tracks those releases directly — add
`https://github.com/klaibercore/cirrus` as an app and it updates itself from then on. Or download
the APK and install it by hand.

Verify what you downloaded:

```bash
sha256sum -c cirrus-1.7.0-release.apk.sha256          # or the desktop package's .sha256
apksigner verify --print-certs cirrus-1.7.0-release.apk
```

The APK's certificate fingerprint is identical across every release. If it ever changes, the build
did not come from here. The desktop packages are unsigned, so the checksum is the only check there
is — and it is published from the same workflow run that built them.
[docs/RELEASING.md](docs/RELEASING.md) covers cutting one.

### F-Droid

The build recipe is written and kept in
[klaibercore/fdroid-cirrus-metadata](https://github.com/klaibercore/fdroid-cirrus-metadata). It
is **not submitted yet**; once it goes to [fdroiddata](https://gitlab.com/fdroid/fdroiddata) as a
merge request, this section will carry the link. F-Droid packages the Android build only.

Note that F-Droid signs with its own key, so an F-Droid install and a GitHub Releases install
cannot be upgraded into one another — pick one channel and stay on it.

---

## Building

**Android** — requires **JDK 17** and the Android SDK for **API 37**:

```bash
./gradlew :app:assembleDebug          # debug APK
./gradlew :app:testDebugUnitTest      # JVM unit tests
./gradlew :app:lintDebug              # Android lint
./gradlew :app:installDebug           # onto a connected device
```

**Desktop** — requires **JDK 17** and nothing else:

```bash
./gradlew :desktop:run                # launch it
./gradlew :desktop:test               # JVM unit tests
./gradlew :desktop:packageDmg         # or packageMsi / packageDeb
```

Each desktop package can only be built on its own platform — `jpackage` produces a native installer
and cannot cross-compile — which is why the release workflow runs a job per OS.

`compileSdk`/`targetSdk` 37, `minSdk` 29. AGP 9 ships built-in Kotlin support; the root
`buildscript` raises KGP to 2.4.10. Compose, KSP and the serialization plugin must all track that
same release — see `gradle/libs.versions.toml`.

---

## Privacy

The selected model endpoint receives prompts, the history window, attachments, the device
family, applicable memory and skills, and tool results. The endpoint operator controls retention.
Additional network destinations can include GitHub, Spotify, ElevenLabs, configured MCP servers,
the skill registry and download URLs. The model bearer is attached only to model requests.
Those requests refuse redirects. Treat model responses and external documents as untrusted.
Review tool permissions before using a new service. See [SECURITY.md](SECURITY.md).

**Secrets at rest differ by platform, and the difference is real.**

On **Android**, your API key, GitHub token, ElevenLabs key and Spotify tokens are stored in
DataStore, encrypted with AES-GCM using a key generated in and never released from the Keystore.
ChatGPT tokens use a separate Keystore-encrypted file excluded from backups.
Conversations, messages and attachments live in an app-private Room database.

On the **desktop** there is no Keystore, and Cirrus does not pretend otherwise: secrets sit in
plain JSON in the application data folder, protected by nothing but the file permissions your
account already has. Anything that can read your files can read your endpoint key and the separate ChatGPT session file. The onboarding
wizard says so at the point you paste one. If that is not acceptable for your threat model, use the
Android build, or run against a local Ollama that needs no key at all.

| Platform | Location |
|---|---|
| macOS | `~/Library/Application Support/Cirrus/` |
| Linux | `${XDG_DATA_HOME:-~/.local/share}/cirrus/` |
| Windows | `%APPDATA%\Cirrus\` |

The **Android permissions** are `INTERNET`, plus
`FOREGROUND_SERVICE`/`FOREGROUND_SERVICE_DATA_SYNC` and `WAKE_LOCK` — which is how a reply keeps
streaming after you leave the screen, and which are used only while one is. `POST_NOTIFICATIONS` is
asked for at your first generation, and only buys the notification that shows it running;
`RECORD_AUDIO` is requested the first time you tap the microphone, and `ACCESS_COARSE_LOCATION`
when you turn Location on. There is deliberately no background-location permission. The desktop
build asks for nothing: it has no dictation, no location, and its notifications are a tray icon.

There is no analytics SDK, no crash reporter, and no telemetry of any kind. See
[SECURITY.md](SECURITY.md) for the full threat model.

---

## Contributing

Pull requests are welcome — please read [CONTRIBUTING.md](CONTRIBUTING.md) first. It covers the
layering rules, the comment style, and why `GenerationParams` fields are nullable on purpose.

Participation is governed by the [Contributor Covenant](CODE_OF_CONDUCT.md).

---

## Licence

[Apache License 2.0](LICENSE) © 2026 Kevin Paul Klaiber.

Cirrus is an independent project and is not affiliated with or endorsed by Ollama, OpenAI, Anthropic, GitHub or Modal.

<div align="center">
<sub>Built with Kotlin, Compose Multiplatform and a lot of opinions about context windows.</sub>
</div>
