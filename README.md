[![Cirrus for Android, macOS, Windows and Linux](docs/artwork/cirrus.jpg)](https://github.com/klaibercore/cirrus/releases/latest)

# Cirrus

**Chat with your models, work across conversations and preview local sites.** Choose Ollama,
OpenAI, Claude, your own server or Modal. Cirrus runs on Android, macOS, Windows and Linux.
You bring a model endpoint. You can use Cirrus without a Cirrus account.

[Download](#install) · [Connect a model](#connect-a-model) · [Screenshots](#screenshots) · [Privacy](#privacy) · [Build](#building)

[![CI](https://github.com/klaibercore/cirrus/actions/workflows/ci.yml/badge.svg)](https://github.com/klaibercore/cirrus/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/license-Apache%202.0-blue.svg)](LICENSE)
[![Kotlin](https://img.shields.io/badge/kotlin-2.4.10-7F52FF.svg?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Compose](https://img.shields.io/badge/Compose-Multiplatform-4285F4.svg?logo=jetpackcompose&logoColor=white)](https://www.jetbrains.com/compose-multiplatform/)
[![Android](https://img.shields.io/badge/Android-minSdk%2029-3DDC84.svg?logo=android&logoColor=white)](https://developer.android.com)
[![Desktop](https://img.shields.io/badge/Desktop-macOS%20·%20Linux%20·%20Windows-111111.svg)](#install)

## Install

Download the package for your device from [GitHub Releases](https://github.com/klaibercore/cirrus/releases/latest).
Each file has a matching SHA-256 checksum. See [verification](#releasing) before installing.

| Platform | Package | Installation |
|---|---|---|
| Android 10 or later | Signed APK | Open the APK or track stable releases with [Obtainium](https://github.com/ImranR98/Obtainium) |
| macOS on Apple Silicon | ARM64 DMG | Open the disk image and drag Cirrus to Applications |
| Windows x64 | MSI | Run the installer |
| Linux x86-64 | DEB | Run `sudo apt install ./cirrus-2.5.1-linux-amd64.deb` on a Debian-based distribution |

The desktop packages are unsigned. macOS and Windows may show trust warnings.
Use a package only if you trust its source. Intel Mac users can [build from source](#building).
The separate [Android Fieldnote edition](https://github.com/klaibercore/cirrus/tree/release/android-fieldnote)
uses a different application ID and its own data. [F-Droid preparation](#f-droid) covers the standard Android app.

## Screenshots

![Cirrus on macOS with a workspace tool result, a photo brief and highlighted CSS](docs/screenshots/macos/chat.png)

| Choose a provider | Chat and review tools | Preview a site |
|:---:|:---:|:---:|
| ![Setup with five provider choices](fastlane/metadata/android/en-US/images/phoneScreenshots/2.png) | ![Android chat showing the file a model read](fastlane/metadata/android/en-US/images/phoneScreenshots/1.png) | ![Workspace with local preview controls and shared files](fastlane/metadata/android/en-US/images/phoneScreenshots/3.png) |

[Explore the gallery](https://klaibercore.github.io/portfolio/projects/cirrus/#screens) ·
[See how these screens were captured](docs/screenshots/README.md)

## Why Cirrus?

- **Know where a message goes.** The address beside the composer opens details about the
  active provider and connection. Switching services clears the previous key and default model.
- **Decide which tools can run.** Focus pauses tools, skills and memory recall for a conversation.
  Turn it on in chat parameters. Android also protects the chat window from screenshots.
- **Keep the files you need.** Each conversation has a scratch area. Move selected files to
  [Workspace](#shared-workspace-and-local-sites) to use them across chats on the same device.

## Features

| Task | What you can do |
|---|---|
| Choose a model | Search by name, inspect capabilities and set a default. Ollama can provide parameter size, quantization and context details. Other providers may expose less information. |
| Read and refine | Stream Markdown, code, math and reasoning summaries where supported. Stop a response, edit and resend, branch a conversation or export Markdown. |
| Adjust generation | Change reasoning effort, sampling, output length and context settings where the provider supports them. Leave a setting off to keep the provider default. |
| Work with files | Browse scratch files, save copies, edit shared text files, export to Downloads and serve a local site. Review any code before running it. |
| Add tools | Connect [GitHub](#github-integration) and [MCP](#mcp-servers), install instructions from [skills.sh](https://skills.sh), or enable device tools. Review access and write permissions before use. |
| Run a recurring task | Create an agent with a prompt, schedule and tool settings. Results stay in the agent’s thread. Desktop agents require an open app. |
| Listen | Use system text-to-speech or ElevenLabs. Android supports dictation. Desktop offers [Spotify Soloist](#spotify-soloist-on-desktop) controls with a review step for model suggestions. |
| Work on the go | Share text or a supported image to an Android draft. Inspect it before sending. A foreground notification lets you stop a running answer. |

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

For a key-based connection, paste the raw key. **Test connection** in setup saves your entries and
requests the model list. It sends no prompt. A public list can load even if the key cannot generate
text. Choose a model or enter an exact ID if discovery is unavailable. **Continue** saves the
current step. **Skip** keeps earlier saves and discards unfinished entries.

**Settings → Connection → Test** can incur charges. It asks for up to 16 output tokens on the
OpenAI API and one on the other key-based routes. The ChatGPT plan check only verifies that
the model is listed. OpenAI and Claude API billing is separate from consumer subscriptions.
Automatic titles, suggestions, memory jobs and scheduled agents can also generate requests.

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

Compatible servers need streaming Chat Completions with SSE and a finish reason followed by a final `[DONE]` event.
Model discovery uses `GET /v1/models`. Capabilities are estimates when no Ollama manifest
is available. Tool calling, images, reasoning and structured output depend on the deployment.
Ollama web search, fetch and runtime options such as keep-alive are specific to Ollama.
Custom Modal functions with arbitrary input formats need a compatible API in front of them.

### Focus and device controls

Choose **Focus** beside the composer and enable **Focus mode** in chat parameters to suppress tools, installed skill instructions
and memory recall. Cirrus refuses tool calls in this mode and skips focused threads during
memory consolidation. Existing messages, attachments and your system prompt still go to
the service. Focus applies to subsequent turns and does not erase history or stop other agents.
Resetting generation parameters preserves the Focus switch.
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
Select a text file to edit it. Change its path to save a copy. Use the file menu to export or
delete it. A search field appears when the folder has more than eight files. Desktop stores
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
3. After editing a site file, choose **Refresh** and open the new link. The old snapshot stays
   visible until you refresh. Turn the switch off to stop serving. Deleting a file also stops the server.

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
Only the manual buttons can activate the player or query playback state. Truncated suggestions
are discarded. The separate Spotify Web API integration has its own setup and permissions.

## GitHub integration

Give Cirrus a token and the model can navigate your codebase mid-answer.

1. Create a token at [github.com/settings/tokens](https://github.com/settings/tokens).
   Prefer a fine-grained token limited to the intended repositories. Grant read access to
   *Contents*, *Issues* and *Pull requests* as needed. Limit write permission to specific tasks.
2. In **Settings → GitHub and MCP**, paste the token and turn on **GitHub tools**.
   Saving a GitHub token during setup enables these tools.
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

Android and Compose Desktop compile the transport, model catalogue, setup steps, workspace,
code highlighting and chat destination controls from `shared/src/main/kotlin`. Platform modules
provide persistence, window and activity lifecycle, navigation and device integrations. Both consume
the same stream of chat deltas and completed tool calls. The transport binds a request to the
endpoint selected when it started. Incomplete or ambiguous tool calls stop the turn.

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
        Tools[WebSearch · WebFetch · Download<br/>GitHub · Spotify · MCP<br/>skills · shell · workspace · memory]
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
    Note over C: application scope, foreground service on Android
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

`ChatEngine` tests exercise tool rounds against a mock server. Recorded-style fixtures cover
provider-specific authentication, streaming, cancellation, model discovery and tool results.

---

## Platform differences

See [the desktop build](CLAUDE.md#the-desktop-build) for implementation details.

| | Android | Desktop |
|---|---|---|
| **Secrets at rest** | DataStore, AES-GCM with a key that never leaves the Keystore | Cirrus's own data folder, **in the clear** — there is no Keystore to wrap them in |
| **Conversations** | Room database, app-private | A JSON file per store, in the same folder |
| **Scheduled agents** | WorkManager, so a missed 07:30 fires late | Run while Cirrus is open. Missed windows are skipped. |
| **Dictation** | Android `SpeechRecognizer`, on-device when available | Unavailable |
| **Location** | Coarse, opt-in | Not available |
| **Read aloud** | Android TTS, or ElevenLabs | `say` / `spd-say` / `espeak` / SAPI, or ElevenLabs |
| **Playback** | Android media controls | Soloist on loopback |
| **Spotify sign-in** | `cirrus://` app link | Loopback redirect on `127.0.0.1:8888` |
| **Packages** | Signed APK, stable fingerprint | Unsigned DMG / MSI / DEB — verify the checksum |

App discovery uses Android packages, macOS bundles, Windows Start Menu shortcuts or Linux
desktop entries. Device capabilities depend on operating system permissions and installed software.
Data does not sync between installations.

---

## Releasing

The [release workflow](.github/workflows/release.yml) builds each installer on its target OS.
Download a package and its matching checksum into the same folder. On Linux, verify the APK with
the following commands. The second command uses the Android SDK build tools.

```bash
sha256sum -c cirrus-2.5.1-release.apk.sha256
apksigner verify --print-certs cirrus-2.5.1-release.apk
```

Compare the APK signing certificate with a trusted earlier release. A checksum checks the
download against the published file. It cannot verify the publisher independently.
[Release instructions](docs/RELEASING.md) cover signing and verification on the other platforms.

### F-Droid

The [English and German listings](fastlane/metadata/android) include Android release notes,
artwork and phone screenshots. The separate
[build recipe](https://github.com/klaibercore/fdroid-cirrus-metadata) tracks stable Android tags.
These files prepare Cirrus for review. There is no official F-Droid listing yet. If F-Droid
uses its own signing key, switching between channels will require a reinstall.

## Building

Use **JDK 17** and the Android SDK for **API 37** to build Android.

```bash
./gradlew :app:assembleDebug          # debug APK
./gradlew :app:testDebugUnitTest      # JVM unit tests
./gradlew :app:lintDebug              # Android lint
./gradlew :app:assembleDebugAndroidTest  # emulator test APK
./gradlew :app:installDebug           # onto a connected device
```

Use **JDK 17** for desktop development. Native packaging also needs the host packaging tools.

```bash
./gradlew :desktop:run                # launch it
./gradlew :desktop:test               # JVM unit tests
./gradlew :desktop:packageDmg         # or packageMsi / packageDeb
```

Each desktop package can only be built on its own platform — `jpackage` produces a native installer
and cannot cross-compile — which is why the release workflow runs a job per OS.

`compileSdk`/`targetSdk` 37, `minSdk` 29. AGP 9 ships built-in Kotlin support; the root
`buildscript` raises KGP to 2.4.10. Compose, KSP and the serialization plugin must all track that
same release. See `gradle/libs.versions.toml`.

For emulator journeys, the macOS gallery and store validation, see the
[capture guide](docs/screenshots/README.md). Local tests use fixtures without paid provider keys.

---

## Privacy

The selected model endpoint receives prompts, the history window, attachments, the device
family, applicable memory and skills, and tool results. The endpoint operator controls retention.
Additional network destinations can include GitHub, Spotify, ElevenLabs, configured MCP servers,
the skill registry and download URLs. The model bearer is attached only to model requests.
Those requests refuse redirects. Treat model responses and external documents as untrusted.
Review tool permissions before using a new service. See [SECURITY.md](SECURITY.md).

On **Android**, DataStore holds API keys and integration tokens encrypted using Android
Keystore. ChatGPT tokens use a separate encrypted file excluded from backups. Room holds
conversation records. Attachment files live in private app storage.

On **desktop**, the application data directory holds settings and credentials, including the
separate ChatGPT session file, in plain JSON. Protect your OS account and backups. Any process
with read access to these files can read the credentials.

| Platform | Location |
|---|---|
| macOS | `~/Library/Application Support/Cirrus/` |
| Linux | `${XDG_DATA_HOME:-~/.local/share}/cirrus/` |
| Windows | `%APPDATA%\Cirrus\` |

Android needs network access and uses a foreground service and wake lock to keep answers
streaming. Notifications can be requested during setup. Microphone and coarse location
permissions are optional. Cirrus requests no background location. Desktop has no dictation
or location tool and uses the system tray for notifications.

Cirrus includes no analytics SDK or crash reporter. See [SECURITY.md](SECURITY.md) for
credential handling, supported versions and vulnerability reporting.

## Contributing

Pull requests are welcome — please read [CONTRIBUTING.md](CONTRIBUTING.md) first. It covers the
layering rules, the comment style, and why `GenerationParams` fields are nullable on purpose.

Participation is governed by the [Contributor Covenant](CODE_OF_CONDUCT.md).

---

## Licence

[Apache License 2.0](LICENSE) © 2026 Kevin Paul Klaiber.

Cirrus is an independent project and is not affiliated with or endorsed by Ollama, OpenAI, Anthropic, GitHub or Modal.
