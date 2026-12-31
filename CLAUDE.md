# Cirrus — multi-endpoint AI harness

Cirrus connects Android, macOS, Windows and Linux to Ollama, OpenAI, Claude, custom servers and Modal
Model APIs. Both builds include `shared/src/main/kotlin`. Keep URL validation,
credential handling and protocol translation there. See the [connection guide](README.md#connect-a-model).
The system prompt names the client OS. Focus must disable both tool advertisement and execution,
omit skills and recalled memory, and exclude focused threads from memory consolidation.

Two modules ship it. `:app` is the Android build and is what the rest of this file describes.
`:desktop` is the Compose Multiplatform build for macOS, Linux and Windows — the same domain
layer, platform tools and the same design system, with the platform pieces replaced. See
[The desktop build](#the-desktop-build) for what differs and why.

## Build & test

```bash
./gradlew :app:assembleDebug          # build the debug APK
./gradlew :app:testDebugUnitTest      # run the JVM unit test suite
./gradlew :app:lintDebug              # Android lint
./gradlew :app:installDebug           # install on a connected device/emulator

./gradlew :desktop:run                # launch the desktop app
./gradlew :desktop:test               # its own JVM test suite
./gradlew :desktop:packageDmg         # or packageMsi / packageDeb
```

- `compileSdk`/`targetSdk` 37, `minSdk` 29, JVM target 17.
- AGP 9 ships built-in Kotlin; the root `buildscript` raises KGP to `2.4.10`. Compose, KSP and
  serialization plugin versions must all track that same release (see `gradle/libs.versions.toml`).
- Secrets are never committed. The endpoint key and the GitHub token live in DataStore, encrypted
  with an Android Keystore AES-GCM key (`SecretCipher`). `secrets.properties` and
  `local.properties` are gitignored.

## Architecture

Both Gradle modules compile **shared/src/main/kotlin**. The common source includes
`ApiCredentials`, `OllamaClient`, wire DTOs and protocol adapters, `ModelRepository`,
`OnboardingModel`, `SetupSteps`, `ChatDestination`, `ProjectWorkspace`, `SitePreview`,
`WorkspacePanel`, `CirrusMark` and syntax highlighting. A common file can depend on a
platform type if the qualified name and API match on both platforms. Keep those contracts
aligned. Android owns the Hilt ViewModel and notification permission. Desktop owns its
window chrome. Keep shared API and UI behavior in a single implementation.

Endpoint identity includes the saved credential. Pin each catalogue refresh, details batch,
connection probe and turn to its starting endpoint. Discard stale work on endpoint changes.
Provider tests use loopback or local interceptors. Credentials, real conversations and paid
requests never belong in the gallery. The showcase source set is test-only.

Layered, with Hilt wiring it together. Dependencies point inward: `ui → domain → data`.

```
app/src/main/java/dev/klaiber/cirrus/
├── MainActivity.kt          # entry point; maps ACTION_SEND share intents to a SharedPayload
├── service/
│   └── GenerationService.kt # foreground service that keeps a streaming turn alive off-screen
├── ui/                     # Compose screens + components
│   ├── CirrusApp.kt        # NavHost + modal drawer (chat / settings routes)
│   ├── chat/               # ChatScreen, ChatViewModel, ChatUiState, ConversationExporter
│   │   └── components/     # MessageItem, ToolActivity, Composer, ModelPickerSheet, ...
│   ├── conversations/       # ConversationDrawer + ConversationsViewModel
│   ├── memory/             # MemoryScreen + MemoryViewModel (browse, edit, pin, retire)
│   ├── skills/             # SkillsScreen (installed) + SkillsExploreScreen + SkillsViewModel
│   ├── files/              # FilesScreen — the scratchpad explorer and its file viewer
│   ├── agents/             # AgentsScreen, AgentEditorSheet (AgentDraft), history/template sheets
│   ├── onboarding/         # OnboardingScreen + OnboardingViewModel — the first-run wizard
│   ├── settings/           # SettingsScreen + SettingsViewModel
│   │   └── mcp/            # McpServersScreen, McpServerEditorSheet (probe), McpViewModel
│   ├── components/         # HelpTooltip / HelpBadge, shared across screens
│   ├── voice/              # VoiceInput — SpeechRecognizer hoisted into Compose state
│   ├── markdown/           # MarkdownParser, MarkdownInline, SyntaxHighlighter, CodeBlock
│   │   └── math/           # LaTeX: MathParser → MathTypesetter → MathBox, plus MathSpeech
│   └── theme/              # Color, Type, Shape, Theme — the design system (see below)
├── domain/
│   ├── ChatEngine.kt       # the turn protocol: build request → stream → service tool calls
│   ├── SpeechController.kt # read-aloud: chunking, ElevenLabs or the device engine, playback
│   ├── SpokenSummary.kt    # what gets spoken: a summary of a long answer, not the whole of it
│   ├── agents/             # AgentRunner (headless turn) + AgentScheduler/AgentWorker
│   ├── memory/             # MemoryRetriever (pure ranking), MemoryConsolidator, nightly worker
│   ├── notify/             # Notifier interface + AndroidNotifier
│   ├── TurnController.kt   # owns running turns on the application scope; persistence + errors
│   ├── ConversationTitler.kt # when a thread is named, from what, and what to do on failure
│   ├── ErrorMessages.kt    # the one place a failure becomes a sentence (Throwable.userMessage)
│   ├── model/              # Conversation, ChatMessage, GenerationParams, ModelInfo, ...
│   ├── SuggestionGenerator.kt # openers and agent ideas, written by the user's own model
│   ├── settings/           # SettingsCatalog — every capability switch, and where to find it
│   ├── spotify/            # SpotifySession — token refresh, sign-in, and where they persist
│   └── tools/              # CirrusTool interface, ToolRegistry, web tools, McpTool/McpToolSet
│       ├── SkillTools.kt   # list_skills / use_skill — the chooser, and the brief behind it
│       ├── DownloadFileTool.kt # a URL's raw bytes, into the shell workspace
│       ├── github/         # 11 GitHub tools + shared schema/argument plumbing
│       ├── spotify/        # 5 tools: search, now playing, library, playback, playlist edit
│       ├── device/         # LocationTool, MediaControlTool
│       └── shell/          # CommandPolicy, ShellWorkspace/Runner, the clock, calendar, apps
├── data/
│   ├── remote/             # OllamaClient (OkHttp + NDJSON/SSE), DTOs, ApiCredentials, exceptions
│   │   ├── github/         # GitHubClient (REST v3), DTOs, GitHubCredentials
│   │   ├── spotify/        # SpotifyClient + SpotifyAuth (PKCE), DTOs, SpotifyCredentials
│   │   ├── elevenlabs/     # ElevenLabsClient (text-to-speech), ElevenLabsCredentials
│   │   └── skills/         # SkillsRegistryClient (skills.sh search + download)
│   ├── mcp/                # McpClient + transports, McpCatalog (known servers)
│   ├── local/              # Room database, DAOs, entities, mappers
│   ├── repository/         # Conversation/Settings/Model + Mcp/Skill repositories
│   └── prefs/              # SecretCipher (Keystore-backed envelope encryption)
└── di/                     # AppModule, NetworkModule, DatabaseModule, Qualifiers
```

### Key components

- **`ChatEngine`** — the heart of the app. Runs one assistant turn as a cold `Flow<TurnEvent>`:
  builds the wire request, streams `ThinkingDelta`/`ContentDelta`, then loops to service any
  `tool_calls` the model makes (bounded by `maxToolIterations`). Deliberately free of
  persistence/UI concerns so it can be tested against a mock server.
- **`OllamaClient`** — thin HTTP transport. Handles HTTP and JSON independently of
  conversations or tool loops. `streamChat` returns a cold `Flow<ChatChunkDto>` from NDJSON or SSE
  frames. Cancelling the collector cancels the underlying OkHttp call. `showModel` reads
  Ollama's `/api/show`. Other providers use their own model lists and capability estimates.
- **`TurnController`** — owns every turn in flight, keyed by conversation, on the application
  scope. A turn used to run in `ChatViewModel`'s scope, which dies with its back-stack entry, so
  switching threads or letting Android reclaim the screen killed the answer halfway. The
  ViewModel now only *watches* `turns`/`errors` for the thread it is showing; starting, stopping,
  throttled persistence and finalization all live here. `GenerationService` follows the same
  `turns` flow and is what stops the OS freezing the process mid-stream.
- **`ConversationTitler`** — owns auto-titling: whether a thread is due one, the digest that gets
  summarised, and the local fallback when the model cannot answer. It runs on the application
  scope on purpose — titling happens just after an answer lands, which is exactly when people
  switch threads, and a request cancelled there used to leave the thread called "New chat"
  forever. `Conversation.autoTitledAt` is the record: null means the name is the user's.
- **`ToolRegistry`** — maps tool names to `CirrusTool` implementations. `definitions` is
  **computed per turn**, not fixed at construction: which tools are offered depends on the user's
  toggles, whether a GitHub token exists, and which MCP servers are currently attached and
  reachable. Sending a schema for a tool that cannot run wastes context and invites the model to
  call it and fail. `find` resolves built-ins before MCP tools, so a remote server cannot take
  over `web_search` by naming a tool after it.
- **`CommandPolicy`** — decides whether a shell command may run, *before* it runs. An allow list of
  program names, not a deny list: a deny list is a list of the dangerous programs somebody thought
  of, and Android ships a multi-call binary with a hundred applets behind it. Three rules do the
  work — only listed programs, no absolute paths (so the workspace is the whole reachable world),
  and no `$(…)`/backticks/`..`/background jobs. Anything that runs another program on the command's
  behalf (`sh`, `xargs`, `awk`, `env`, `find -exec`) is refused by name. Pure Kotlin; carries tests.
- **`ShellRunner` / `ShellWorkspace`** — the process, and the one directory it may write to. A
  watchdog coroutine kills the process at the deadline *and* in its `finally`, so a cancelled turn
  takes the process with it. The output is read on a **plain daemon thread that is abandoned** at
  the deadline rather than waited on, because that read cannot be ended from outside: `sh -c` execs
  a lone command but forks for a pipeline, and on Linux the surviving grandchild holds the write end
  of the pipe, so neither `destroyForcibly` nor closing the stream unblocks it. The deadline is
  therefore enforced on `Thread.join`, which *is* interruptible. macOS kills the whole group and
  hides all of this, which is why it passed on a laptop and hung for the full command on CI. Stdin
  is written on a daemon thread for the mirror-image reason: a pipe write blocks just as
  uninterruptibly once the buffer fills, so a command that never reads its input would hold the turn
  open past its own deadline. The environment is built rather than inherited, because Android's
  `date` reports UTC unless `TZ` is set. Output is capped at both ends rather than the first 8,000
  characters — most text jobs here end in their answer (`wc` after a pipeline, the last hunk of a
  diff), so a head-only cap throws away the line the command was run for.
- **Nothing gets built here.** `CommandPolicy.toolchainPrograms` names every compiler, package
  manager, runtime, web server and container tool by name — none of which is installed, so the allow
  list already refused them. Naming them is the point: "npm is not available, runnable here: base64
  basename cat …" reads to a model as an *inventory* problem, and the next command is `yarn`, then
  `pnpm`, then a hand-written `package.json` nobody can ever build. `toolchainRefusal` answers the
  question actually being asked — can I build this here? — with the reason the answer is no, and
  with what to do instead: put the file's contents in the answer. On Android that reason is
  physical (no toolchain, and since API 29 no way to install one); on the desktop it is structural
  (the workspace cannot reach a real project, background jobs are refused, so a build or a server
  started in a chat turn could neither finish nor be reached). `git` is in the map on Android and
  deliberately absent on the desktop, where the read-only subcommand rule is the authority on it.
  The same rule is stated once more in `ToolRegistry.standingBrief`, because every refusal costs a
  round trip to discover and a plan abandoned six commands in has already spent the user's turn.
- **`ShellWorkspace.budgetProblem`** — a per-topic byte and file cap, checked *before* a command
  rather than enforced after one. `trimTo` does enforce a total, but it deletes oldest-first across
  the whole workspace, so the price of one runaway command is somebody else's job, paid silently. A
  refusal in front names the topic, the size and `clean_workspace`, and the next call is a cleanup
  rather than another megabyte. Two caps because they catch different mistakes: bytes catch the
  model writing a website into a scratch directory, the file count catches `part-001.txt` through
  `part-400.txt`, which stays under any byte cap while making the topic listing useless.
- **`ShellWorkspace` / `Scratchpad`** — the workspace is divided by *conversation*, and each
  conversation's `Scratchpad` is divided by job. A flat workspace shared by every thread was wrong
  twice over, and both failures read from the transcript as the app losing your work: two threads
  using a topic called `notes` wrote into one directory, so `clean_workspace` in either took both;
  and one shared topic cap meant a busy conversation swept the topics of a thread the user was
  still in the middle of. Scoping to the thread fixes both with no new rules — a scratchpad's
  lifetime is its conversation's, its budget is its own, and cleaning one cannot reach another.
  `TurnContext` is how a tool learns which conversation it is in; see below for why it is an
  argument rather than a field.
- **Topics** — a scratchpad is divided by job, and every command runs inside one. A single flat
  scratch directory across a long session becomes `out.txt`, `out2.txt`, `tmp.txt`, and the model
  starts reading the wrong one; a topic also *isolates*, since `..` is refused and one job therefore
  cannot reach another's files. Names are normalised rather than rejected (`Invoice Totals (Q3)` →
  `invoice-totals-q3`), which is also what stops a topic — a tool argument, so never seen by
  `CommandPolicy` — naming somewhere else. Cleanup is arranged at three levels because a rule the
  model has to remember at the end of a session is the rule it will not remember: `clear` on process
  start, `sweep` before every command (idle topics, and a cap on how many can be live), and
  `clean_workspace` for the model to call when a job is actually over. A sweep says what it took, so
  a missing file is a sentence rather than a puzzle.
- **Nothing is cleared on a timer by default.** `AppSettings.scratchpadRetention` is
  `ScratchpadRetention.NEVER` out of the box, and that is a reversal worth understanding. These
  files were treated as disposable — idle sweep, wipe on process start — back when nothing in the
  app could show them, which made "disposable" a decision taken on the user's behalf about work they
  had never been shown. The Files screen changed that, so the setting exists and it defaults to
  keeping everything. Two rules survive whatever it says: a scratchpad whose *conversation* has been
  deleted still goes, because it has no screen left that could reach it and keeping it is a leak
  rather than a promise kept; and `trimTo` still caps the whole workspace, because filling the
  device is the one outcome worse than losing a scratch file. One number drives both the idle-topic
  sweep and the whole-scratchpad prune — splitting them would be asking the user about an
  implementation detail.
- **Cleanup runs between jobs, not during them.** `sweep` used to run before *every* command with a
  forty-five-minute idle window, which meant a topic crossing that line between two steps of one job
  vanished underneath the model — it wrote `totals.csv`, thought for two commands, and found it
  gone. It is now rate-limited to `SWEEP_INTERVAL_MS` (stamped on a marker file, so a process
  restart does not reset it) with a day's idle window, so no realistic job spans a sweep at all. And
  the process-start `clear()` is now `prune()`: what goes is scratchpads whose conversation has been
  deleted, plus anything untouched for a week. Wiping everything on start meant a conversation
  picked up the next morning had lost the file it was working on. An empty live-id set means "not
  loaded yet", never "the user deleted everything".
- **`SuggestionGenerator`** — asks the configured model for the four openers on an empty chat and
  for agent ideas, telling it exactly which tools this install has so nothing is suggested that
  would fail on the first tap. Generated once per process per capability signature. The static
  `StarterPrompt`/`AgentTemplate` lists are the floor, not the plan: they show while a request is in
  flight and stay if it fails.
- **`SpotifySession`** — the answer to "is there a usable token right now?". Separate from
  `SpotifyClient` because refreshing is not transport: it persists, it must happen exactly once when
  four tools find an expired token together (hence the `Mutex`), and it distinguishes a token that
  aged out (refresh) from one that was revoked (sign in again). Auth is **PKCE**, so there is no
  client secret anywhere — an app the user can unzip cannot keep one. The client ID is the user's
  own, from developer.spotify.com; Cirrus ships none.
- **`SettingSwitch`** — the catalogue. Every capability switch with its title, the path to it, what
  it unlocks, and how to read its state. `ToolRegistry` turns a refusal into a sentence naming the
  switch, and `describe_settings` hands the whole list over. The paths are load-bearing and
  `SettingsCatalogTest` asserts each one names a section that exists — a path that has drifted is
  worse than none, because it sends someone looking for a row that is not there.
- **`GitHubClient`** — REST v3 transport. Has its own `OkHttpClient` (`@GitHubHttp`) because the
  model transport binds its bearer to the selected URL, and that key must never reach a third
  party. All mutating calls funnel through `requireWrites()`.
- **`McpClient`** — `initialize` → `tools/list` → `tools/call`, over either HTTP transport
  (`McpTransport`). Handles both a plain JSON body and an SSE frame, and retries on the older
  transport when a server answers streamable-HTTP with the SSE handshake. Server-initiated
  requests, sampling and resources are not implemented; a client that only consumes tools never
  needs them.
- **`McpServerRepository`** — the attached servers (DataStore, tokens encrypted with
  `SecretCipher`) *and* the tools resolved from them. The two live together because a tool list is
  only meaningful for the config version it was fetched against. `probe(url, token)` is discovery:
  it reaches a server without saving it, which is what the add/edit sheet requires before it will
  let you save. `bindings` is a snapshot `ToolRegistry` can read synchronously mid-turn — that is
  the wrong moment to find out a server is down.
- **`SettingsRepository`** — single source of truth for config (DataStore). Mirrors the connection
  fields into `ApiCredentials` and `GitHubCredentials` (volatile fields) so the OkHttp
  interceptors can read them without suspending.
- **`ModelRepository`** — caches the catalogue and enriches it in the background from `/api/show`,
  four models at a time, giving up after the first few failures so a host without that route is
  not hammered.
- **`ConversationRepository`** — Room-backed conversation/message/preset persistence, plus
  fork/truncate/rename operations.
- **`MemoryRepository` / `MemoryRetriever`** — cross-session memory. Writes fold into a near
  duplicate rather than appending, or the store fills with five phrasings of one fact. Retrieval is
  term overlap weighted by term rarity, nudged by recency and by how often a memory has proved
  useful — no embedding model, because running one on-device for a few hundred short sentences
  costs more than it returns. `MemoryRetriever` is pure, and carries the tests.
- **`MemoryConsolidator`** — the nightly pass. Harvests durable facts from threads touched since
  the last run, then merges duplicates and retires what has been superseded. Nothing is deleted;
  retiring is archiving, and the memory screen can restore anything.
- **`AgentRunner`** — runs a scheduled prompt with nobody watching and writes the answer into an
  ordinary conversation *stamped with the agent's id*, which is what lets every existing transcript
  feature work on it for free while keeping it out of the drawer. One run happens at a time (a
  `Mutex`), it is bounded by `RUN_TIMEOUT_MS`, and it returns an `Outcome` so the worker can tell a
  dropped socket from a rejected key. Every attempt is written to `agent_runs`, success or not.
- **`OnboardingViewModel` / `OnboardingScreen`** — the first-run wizard. Its actual job is not
  collecting settings but ending on a request that demonstrably worked: `testConnection` saves the
  host and key *first*, because the credential holder the HTTP layer reads is fed from the same
  store, and then fetches the catalogue. Skipping counts as finishing.
- **`AgentScheduler` / `ConsolidationScheduler`** — one-shot WorkManager requests that re-book
  themselves. Periodic work has a fifteen-minute floor and drifts against the wall clock, which is
  fine for a sync and useless for "07:30 on weekdays".
- **`MathTypesetter`** — lays out a parsed formula as a tree of `MathBox`es, each a width plus a
  baseline splitting an ascent from a descent. The rules are TeX's in miniature: fractions and
  stretched delimiters centre on the *axis* (¼ em above the baseline) rather than on the baseline,
  scripts shrink to 0.72 and then stop, and the space between two atoms comes from their classes —
  `a+b` looser than `ab`, `a=b` looser still. That last rule is most of what separates maths from a
  row of symbols. Delimiters and radicals are stroked paths, not glyphs, so their weight stays
  constant however far they stretch. `MathParser` is pure Kotlin and carries the test suite;
  layout is judged by eye.
- **`SpeechController`** — owns read-aloud on the application scope, for the same reason
  `TurnController` does: audio outlives the screen. One message speaks at a time. Long answers are
  split at sentence ends, and the hosted path synthesises one chunk ahead of the one playing so
  there is no gap at the seam. ElevenLabs needs a key and is opt-in; without one it falls back to
  Android's own engine rather than failing.
- **`SpokenSummary`** — decides *what* is spoken, which is usually not the whole answer. Speech is
  linear and runs at about two and a half words a second, so an answer written to be skimmed —
  headings to jump between, a table to glance at, a code block to ignore — is six minutes of audio
  with no way to skip the part you did not need. Past `VERBATIM_CHARS` the answer is summarised into
  two or three spoken paragraphs by the user's own model; below it, it is read as written, because
  summarising four sentences produces three, more slowly, having lost something. Every failure path
  — no default model, a timed-out request, an empty reply — falls through to `condense`, which is
  pure, local and instant, so the button always makes sound. `AppSettings.readAloudMode` turns the
  whole thing off for the one case it cannot serve: somebody listening to their own text to check it.
- **`SkillToolSet` / `SkillRepository` / `SkillsRegistryClient`** — skills, and the chooser for them.
  A skill is a page of instructions for one kind of job, fetched from the public registry at
  skills.sh (the index behind `npx skills`). The design is the two-step: the *names and
  descriptions* of enabled skills go into the standing brief, which is cheap and is exactly what
  choosing needs, and the body arrives only when the model calls `use_skill`. Putting every
  installed skill's instructions in the system prompt would cost thousands of tokens on every turn
  of every conversation, nearly all of it about jobs nobody is doing. `UseSkillTool.CIRRUS_CAVEAT`
  is the other half: most of the registry is written for coding agents with a terminal and a
  checkout, so the instructions arrive with a sentence saying to take the method and ignore
  everything that assumes a development machine — attached to the instructions, because a rule in
  the system prompt is read before the skill and forgotten by the time it contradicts one.
- **`SaveFileTool`** — how the model hands over a file it made. The gap it closes was invisible
  from the inside: `run_command` wrote the file, the model could read it back, and the user could
  not reach the workspace at all — so "I've saved it to expenses/totals.csv" was a sincere offer
  nobody could accept. **It is a write**, and it shipped for one release as though it were not. The
  argument for exempting it was that a file in Downloads is the thing the user asked for; the gate's
  test is mechanical and does not care what was wanted — the effect outlives the turn, it happens
  outside Cirrus (shared storage on Android, which survives an uninstall), and calling it again
  makes `totals (1).csv` rather than undoing anything. Reasoning from intent is how a gate acquires
  a hole. It is *not* external, which is a separate axis: nothing leaves the device, so the
  conversation's tools switch has nothing to say about it.
- **`ScratchpadBrowser`** — the scratchpad from the *user's* side. The shell tools could list and
  read these files from the start; the person whose phone they were on could not, so "I saved the
  totals to expenses/totals.csv" named a file with no screen in the app showing it. It reads and
  deletes and deliberately cannot write: everything in there was made by a command, and a file the
  user edited from a viewer is a file the next command's assumptions no longer hold for. `FileKind`
  is the one judgement it makes — extension first, then a NUL-byte sniff, because the extension is
  what the author meant and the bytes catch the two cases a name gets wrong (no extension at all,
  which the shell produces constantly, and a textual name on something that is not). Paths from the
  UI are contained by comparing canonical paths, not by looking for `..`: `a/../../b` is exactly the
  form a string test misses, and a path from a screen has never been near `CommandPolicy`.
- **`DownloadSink`** — where a downloaded file goes so the *user* can open it: MediaStore's
  Downloads collection on Android (no permission on API 29+, and the file outlives an uninstall),
  `~/Downloads` on the desktop. It exists because the first `download_file` did not have it and
  saved only into the private scratch workspace — "downloaded to expenses/report.csv" was a true
  sentence about a file nobody could open, which is worse than a failure because a failure would
  have been actionable.
- **`DownloadFileTool`** — fetches a URL's actual bytes into the shell workspace *and* the user's
  Downloads. `web_fetch`
  flattens a page to prose, which is right for "what does this article say" and wrong for
  everything else: the markup is gone, so is the CSV's comma structure, so is the JSON. This saves
  the file into the topic the model is already working in, so `grep`, `wc` and `head` are right
  there and it can be looked at three times without being fetched three times. Capped at the
  *topic's* budget rather than a number of its own, and read in bounded chunks rather than through
  `body.bytes()` — on a phone, from a URL a model chose, holding a whole file in memory before
  anything can decide it is too big is the one failure mode worth extra code to avoid.

### Data flow for a chat turn

1. `ChatViewModel.send()` appends the user message, then calls `TurnController.start(id)`.
2. The controller appends the assistant placeholder, publishes a `LiveTurn` — which brings
   `GenerationService` up — and collects `ChatEngine.respond(...)` on the application scope.
3. The engine builds `ChatRequestDto` (system prompt, context window, params, tools) and emits
   `RequestPrepared` with the exact JSON (surfaced by developer mode).
4. Endpoint protocol selects native Ollama chat, OpenAI Responses (including Codex),
   Anthropic Messages or Chat Completions for custom servers and Modal. Keep provider-native
   replay items transient. Run `NativeProvidersTest` on both targets with mocked responses.
   `OllamaClient.streamChat` streams normalized chunks; the engine re-emits content/thinking deltas.
5. If the model requests tools, the engine executes each via `ToolRegistry`, feeds results back
   as `role: "tool"` messages, and loops. When the round budget is spent it withholds the tools
   and asks once more, so the turn ends on an answer rather than an unanswered call.
6. The controller throttles DB writes during streaming and finalizes the message on `Finished`;
   the ViewModel overlays the live buffer onto the persisted row for whichever thread is on
   screen.

## Conventions

- **Wire DTOs** (`data/remote/dto`, `data/remote/github/dto`) are `@Serializable` and mirror the
  upstream API. `think` and `format` are `JsonElement` because Ollama accepts multiple shapes for
  each. GitHub DTOs are trimmed hard — a repository object has ~100 fields, most of them URLs.
- **Domain models** are plain data classes. `GenerationParams` fields are nullable on purpose:
  null means "don't send this option" so the server applies the model's own default.
- **`Json`** is configured with `ignoreUnknownKeys`, `explicitNulls = false`,
  `encodeDefaults = false` — default-valued fields are omitted from requests.
- **Markdown** is a hand-written CommonMark subset (`MarkdownParser`) tolerant of truncated
  input, because it re-parses on every streamed token. Inline spans are resolved at render time
  (`MarkdownInline`). Syntax highlighting is a hand-written lexer (`SyntaxHighlighter`), not
  regex passes, because regexes can't tell a `//` inside a string from a real comment.
- **Emphasis is two axes, not one.** `**strong**` is `ExtraBold` *and* tracks tighter; `*emphasis*`
  is a real italic (`FontSynthesis.All`) *and* tracks looser. Weight alone did not separate them
  from the paragraph at reading size, and neither separated them from *each other* — a heavy run and
  a slanted run are both merely "darker" in peripheral vision. `MarkdownInlineTest` asserts on the
  tracking, because that is the part a tidy-up would delete as noise.
- **Errors** map to typed exceptions (`OllamaException`, `GitHubException`, `McpException`) so
  the UI — or the model — can pick the right recovery.
- **Cancellation** is respected end-to-end: stopping a generation cancels the collector, which
  cancels the OkHttp call so the server stops too.
- **Maths** is typeset, not flattened: `$…$` becomes an `InlineTextContent` placeholder inside the
  paragraph and `$$…$$` its own `MdBlock.Math`. `renderMathToUnicode` still exists and is still the
  right answer for every context that needs *text* — the clipboard, the export, the alternate text
  behind a placeholder (which is what makes a selected paragraph copy as `x² + 1` rather than as a
  hole), and `speakMath` for read-aloud.
- **A reasoning trace is collapsed while it is written**, and that is a performance rule as much
  as an editorial one. It used to open itself during streaming; the trace is one `Text` that grows
  by a token every few dozen milliseconds, so every delta re-measured the whole of it — a thousand
  tokens of reasoning is a thousand layout passes over a paragraph a thousand tokens long, and it
  gets worse the longer the model thinks. Collapsed, `AnimatedVisibility` never composes it and a
  delta costs one recomposition of an unchanged header. Opened mid-stream it shows the *first*
  2,000 characters rather than all of it — the opening is where a model states the problem and picks
  an approach, which is the part worth reading and the part that explains the answer, where the
  latest tokens are the middle of a thought and out of context by construction. Keeping the head
  rather than the tail is also what makes it free: the head stops changing once the trace passes the
  cap, so there is nothing left to lay out, where a tail window would still re-measure two thousand
  characters dozens of times a second. The `remember` is keyed on the *capped* length for exactly
  that reason. `ChatScreen`'s `tailSignature`
  leaves the thinking length out for the same reason: with the section shut nothing changes height,
  and including it restarted the follow-the-tail effect once per token to scroll to where the list
  already was.
- **Help text** lives next to the control it explains, via `HelpBadge`/`HelpTooltip`. If you add
  a setting or a parameter, it needs help copy — that is the whole point of the pattern.

### The design system

The interface follows ollama.com: a monochrome page, hairline borders instead of shadows, a full
pill on anything pressable, and a rounded display face over the platform's own body face. Four
rules, and holding to them is what keeps the app looking like one thing.

- **Colour is monochrome by default.** `ui/theme/Color.kt` is one neutral ramp from `#FFFFFF` to
  `#000000`, and `primary` is near-black rather than a hue — which is what makes a filled button
  read as the reference design's black pill for free, since Material 3 buttons are already pills.
  There is **no dynamic colour**: Material You derives a scheme from the wallpaper, which is
  precisely destructive of a design that has committed to zero chroma. The setting was removed
  rather than defaulted off, because the state it enabled was one where a screenshot of Cirrus is
  unrecognisable as Cirrus.
- **Colour that survives carries meaning**, and lives in `TagColors`, not the scheme: capability
  tags on a model card (cyan/blue/indigo, the reference site's own assignments), hyperlinks, and
  the search highlight. The last two are load-bearing rather than decorative — a link in `primary`
  is now the same colour as the sentence around it, and a grey highlight on a grey ramp is
  invisible. Reach for `LocalTagColors` for those three things and nothing else.
- **Two radii, no ladder.** `Pill` for anything interactive, `ContainerShape` (12dp) or
  `LargeContainerShape` (16dp) for anything holding content. `CirrusShapes` maps the Material scale
  onto the same pair so untouched Material components land in the same language.
- **Depth is a border, never a shadow.** Use `OutlinedPanel` rather than a filled `Surface` with
  `shadowElevation`; use `Hairline` between rows and under the app bar. A filled panel is reserved
  for the two cases where a border cannot do the job: the user's own message bubble, and a code
  block (which takes both, because a near-black inset on a near-black page has no edge of its own).
- **Type** is `DisplayFamily` (Nunito, bundled as a single 277KB variable font) for headings and
  titles, and the platform sans for everything read at length — the reference site's split of
  SF Pro Rounded over `system-ui`. Every style states `letterSpacing = 0.sp`, because Material's
  default tracking on small labels is a surprising amount of why an interface reads as Android
  rather than as the thing being copied.

Shared parts live in `ui/components/Primitives.kt` (`OutlinedPanel`, `PillButton`, `Tag`,
`Hairline`). Assemble a screen from those rather than styling a `Surface` by hand.

### Agents keep their own threads

An agent run is an ordinary conversation — that is what makes every transcript feature work on it
for free — but `conversations.agentId` says which agent wrote it, and every drawer query filters on
`agentId IS NULL`. A daily agent used to contribute a thread a day to the same list as the
conversations someone actually had; after a fortnight the list was mostly machine. The runs are not
hidden, they live on the agent that wrote them.

Three consequences worth keeping straight:

- **Replying detaches.** `ChatViewModel.send` (and the banner's "Keep") clears `agentId`, because a
  thread you have joined in on is a conversation, not an artefact. Branching a run produces a normal
  thread for the same reason.
- **Retention only reclaims what is still a run.** `Agent.keepRuns` bounds how many threads an agent
  keeps; `AgentRepository.pruneRuns` deletes the oldest beyond it, on failures as well as successes,
  and never touches one that has been detached.
- **The nightly memory pass skips them.** `ConversationDao.updatedSince` excludes agent threads, or
  a scheduled prompt gets harvested as a durable fact about the user every single night.

### Skills

A skill is text, and text written by strangers, which is why the gates around it are worth stating.
`skillsEnabled` (default **on**) is not behind the conversation's tools switch, for the same reason
memory is not: the instructions came down when the skill was installed and reading one costs nothing
that leaves the device. Only *installing* touches the network, and that happens on a screen the user
is looking at, which is a different kind of decision from a tool call.

What a skill cannot do is make anything possible. Every gate in `ToolRegistry` still applies, so a
skill that tells the model to open a GitHub issue gets the same refusal any other route would. What
it can do is send the model somewhere pointless, which is what the caveat on `use_skill` is for.

Reference files are recorded and not downloaded. A package may ship a dozen of them; Cirrus can
neither execute nor fetch-on-demand any of it, so the *names* are stored and listed back when the
skill is loaded — a model whose instructions say "see references/testing.md" otherwise goes looking
for a file that does not exist here and spends a turn concluding something is broken.

### Memory, agents, the shell, and the tools switch

The conversation's tools switch governs **external** tools only — web search, GitHub, MCP. Memory,
notifications and the device tools (the shell, the clock, the calendar, `system_info`) are offered
either way, because that switch exists to control latency, cost and what leaves the device, and none
of those spends any of it. Gating memory behind it meant cross-session memory silently not working
in most conversations, which is indistinguishable from it being broken; gating the clock behind it
means a model answering "how long until Friday?" from the year it was trained in. `ToolRegistry.find`
re-checks every gate, so a model that names `web_search` with the switch off is told the tool is
unknown rather than quietly reaching the network.

Settings of their own sit beside it. `shellToolsEnabled` (default **on**) covers the device tools;
`appControlEnabled` (default **off**) covers `list_installed_apps`, `open_app`, `install_app` and
`media_control`, which act rather than answer; `locationEnabled` (default **off**, and needing
Android's permission on top) covers `get_location`; `spotifyEnabled` needs a client ID and a
sign-in behind it. `install_app` cannot install: it opens a store listing, and Android's own
installer asks.

### One write gate, for everything

`CirrusTool.writes` means: **the effect outlives the turn, happens outside Cirrus, and cannot be
reversed by calling the same tool again.** Each clause matters. Pausing music changes something and
is not a write — the next call unpauses it. Remembering a fact is not a write — it is Cirrus's own
store, and the memory screen restores anything. Opening a GitHub issue is, because nothing unopens
it and other people can already see it. Gating too eagerly is not free either: putting memory behind
this switch would make cross-session memory silently stop working.

`writeToolsAllowed` (default **off**) governs every one of them at once, and migrates from the old
GitHub-only `github_writes` key so anyone who had already allowed writes keeps them. A gate per
integration meant the third integration shipped without one — which is exactly what had happened to
MCP.

**MCP tools default to writing.** `McpTool.writes` is `descriptor.readOnly != true`, read from the
spec's optional `annotations` (`readOnlyHint`, `destructiveHint`, with destructive winning a
contradiction). Absent annotations — most servers, today — count as writing. Every other tool in
this app can be understood by reading it; an MCP tool is an arbitrary function on somebody else's
server described by a sentence that server wrote about itself, and "nobody said it was destructive"
is not evidence. The cost is real: an unannotated server offers nothing until writes are allowed.

`ToolRegistry.standingBrief()` is the other half of that, and it goes into the system message next
to the memory brief. A tool description is read when the model is deciding whether to call *that
tool*; "clean up before you finish" is about the end of a session, which is exactly the moment
nobody is reading a tool description. Two sentences, because this is paid for on every turn.

### How a tool learns which conversation it is in

`CirrusTool.execute` has a second overload taking a `TurnContext`, and `ChatEngine` calls that one.
Almost nothing needs it; the shell does, because scratch files are scoped to the thread that made
them. It is an *argument* rather than a field set before the call, and that is load-bearing:
`SendNotificationTool` does keep a volatile `conversationId`, and gets away with it only because one
agent runs at a time. Chats have no such property — `TurnController` runs a turn per conversation on
the application scope, several at once — so a shared "current conversation" would hand one thread's
files to another the moment two replies overlapped.

An overload with a default body, rather than a parameter on the existing method, because the context
matters to three tools out of three dozen. Override `execute(arguments, turn)` when the turn
matters; everything else overrides `execute(arguments)` and never sees it.

### Writing a tool

Implement `CirrusTool`, register it in `ToolRegistry` (via `GitHubToolSet` for GitHub ones), and:

- **Declare `writes`** if the effect outlives the turn, is outside Cirrus, and cannot be undone by
  calling the tool again. Reversible or local effects are not writes — see the gate above.
- **Never throw.** The model is mid-turn; an exception ends the turn with a stack trace instead of
  letting it recover. Wrap the body in the neighbouring set's helper — `GitHubTool`'s base class,
  `memoryTool { }`, `shellTool { }` — and return a JSON error object. Each of those rethrows
  `CancellationException`: swallowing it would turn "the user pressed stop" into a tool result.
- **Truncate aggressively.** The JSON you return is fed straight back as context. Return the
  smallest useful shape and tell the model how to ask for more (`start_line`, `limit`).
- **Anything that writes must be default-off** and must say so in its description, in capitals,
  because the model reads that description when deciding whether to call it.
- **Parse arguments leniently.** Models send numbers as strings. `intOrNull`/`booleanOrNull` in
  `GitHubToolSupport` already handle this.

## Testing

- Run `:app:testDebugUnitTest` and `:desktop:test`. Both include `shared/src/test/kotlin`.
  `NativeProvidersTest` and the stream boundary tests check all wire formats, interrupted
  calls, cancellation, catalogue changes and size limits. `WorkspaceTest` covers the preview.
- See [docs/screenshots](docs/screenshots/README.md) for the disposable Android emulator
  journeys, macOS DMG job and desktop Compose interaction tests. The macOS captures show
  the app surface without OS window borders. Validate the listing via `python3 scripts/check_metadata.py`.

Unit tests live in `app/src/test/java/...` mirroring the main package. Run with
`./gradlew :app:testDebugUnitTest`.

- **`ChatEngineTest`**, **`OllamaClientTest`**, **`GitHubClientTest`** and **`McpClientTest`** use
  OkHttp's **MockWebServer3** (OkHttp 5). Note the API differs from the old mockwebserver2:
  - `server.close()` (not `shutdown()`)
  - `request.url.encodedPath` (not `request.path`)
  - `request.body!!.utf8()` — body is a nullable `ByteString`, not a Buffer
- **Turbine 1.2.1** is used for flow assertions. The receiver method is `awaitItem()` /
  `awaitError()` / `awaitComplete()` — `expectItem()` no longer exists.
- `ChatEngineTest` builds a real `ToolRegistry` (with a DataStore-backed `SettingsRepository`)
  so the tool loop is exercised against the mock server end-to-end. It passes a `GitHubToolSet`
  with no token configured, so only the web tools are offered.
- `GitHubCredentials.apiBaseUrl` is a `var` so tests can point the client at a mock server. It is
  not an injected constructor parameter because Dagger would then need a binding for a bare
  `String`.
- Compose text APIs used in tests (`getLinkAnnotations`) are `@ExperimentalTextApi`; call them
  by their Java getter name and opt in at the class level.
- `SecretCipher` and Room DAOs need Android runtime APIs and are not covered by JVM tests.

## The desktop build

`:desktop` uses Compose Multiplatform. Shared Kotlin sources cover endpoint handling,
bookmarks UI and protocol translation. The two modules maintain separate chat engines and
tool registries. Keep their Focus checks aligned. Desktop app discovery uses Start Menu
shortcuts, macOS application bundles or freedesktop entries. Windows omits `run_command`.

**No Hilt, no Room, no DataStore, no Keystore.** `AppContainer` is the graph, wired by hand: it is
small and fixed, and an explicit list is easier to audit than an injected set when the question is
"which of these can do something?". `JsonStore` is persistence — one file per store, written
through a temp sibling so a crash mid-write never leaves half a file, with a `Mutex` because a turn
can finalise a message at the same moment the user renames the thread it belongs to. Secrets sit in
Cirrus's own data folder in the clear; there is no Keystore to wrap them in, and the onboarding
wizard says so rather than promising an envelope this build does not have.

**No ViewModels.** Android gives each conversation its own back-stack entry and therefore its own
ViewModel, which is what that class buys there: state that survives a screen going away. A window
has no back stack, so the equivalent lifetime is the composition, and each screen's state is a
plain class remembered in it (`ChatModel`, `ConversationsModel`, …) taking a scope. Turns still run
on the application scope via `TurnController` — nothing in the UI starts one. Routing is a list of
`Screen`s rather than a `NavHost`, since a window has no process death to survive and no deep links
to route.

**The window chrome belongs to the app.** macOS paints a title bar in its own grey, from its own
appearance, which on a near-black app reads as a Finder window glued to the top of a transcript.
`applyNativeChrome` (`ui/window/WindowChrome.kt`) stops it drawing rather than trying to restyle it:
`fullWindowContent` extends the content view up under the bar, `transparentTitleBar` stops it
painting, and `windowTitleVisible` removes the centred title. The traffic lights stay, because they
are the part users need and the part no app should reimplement. What that buys is a window whose
chrome is the same colour as its content in both themes; what it costs is two insets every screen
owes and `ScreenTopBar` exists to pay — `TitleBarHeight` across the whole window width, and
`TrafficLightWidth` in whichever pane is leftmost. Nothing interactive may sit in that top strip:
the bar is transparent but still present, and still takes the drag. Off macOS both constants are
zero and the layout is unchanged. `prepareNativeApplication` sets the Dock and menu-bar name before
AWT initialises, which is the only moment either is read — without it a development run announces
itself as "MainKt".

**The conversation list is a sidebar, not a drawer.** Resident beside the transcript above
`SidebarBreakpoint` (880pt) and a `ModalNavigationDrawer` below it, from one `ConversationDrawer`
with an `embedded` flag — a window can be dragged across that line at any moment, so both
containers have to exist rather than one being chosen at launch. Resident, it is also the pane
that holds the traffic lights, which is why the wordmark sits where it does.

**A menu bar, and it owns its shortcuts.** `AppActions` is handed *out* of `CirrusApp` because a
`MenuBar` may only be declared in the window's scope while the state it acts on lives in the app.
Cmd+N, Cmd+, and Cmd+\ are the menu's alone: a menu key equivalent is consumed before the keystroke
reaches the focused component, so a second root-level handler either never runs or, where it does,
toggles the sidebar twice. Screen-local bindings (Cmd+F, Escape) stay with the screen whose state
they touch.

**Panels, not bottom sheets.** `CirrusSheet` replaces `ModalBottomSheet` everywhere. A sheet rising
from the bottom edge answers a thumb on a tall phone; in an 1180x820 window it puts the model
picker at the far edge of the screen from the pointer and leaves most of the window dimmed and
idle. The signature matches the sheet it replaced so the call sites are one word different.
Scrolling is left to the content — several of these hold a `LazyColumn` with a cap of its own, and
nesting that inside a scroller in the same direction is a crash rather than a layout choice.

**Everything holds a measure.** `ReadingMeasure` (780pt) for settings and forms, `TranscriptMeasure`
(860pt) for the chat, `WizardMeasure` (620pt) for onboarding. A desktop window is always wider than
any line anybody wants to read, and a settings row stretched to 1180pt puts its switch a hand's
width from its label. Note the modifier order in `Modifier.readingMeasure`:
`fillMaxWidth().widthIn(max)` does nothing at all, because `fillMaxWidth` hands its child a fixed
width and `widthIn` may only raise a maximum to meet a minimum, never lower it below one.

**No WorkManager, and no `delay` against a duration.** `AgentScheduler` and `ConsolidationScheduler`
are coroutines that sleep until due, run, and book the next occurrence — the same shape as the one-shot-that-re-books-itself they
replace, and for the same reason: periodic work drifts against the wall clock and "07:30 on
weekdays" is the whole feature. The re-booking sits in a `finally` so one bad morning cannot
unschedule an agent. The wait itself is against the **wall clock**, sliced into minutes, and that is
not a detail: `delay` is measured on a monotonic clock that does not advance while a laptop is
suspended, so an agent booked at 23:00 for 07:30 still believed it had eight hours to go when the
lid opened — every desktop agent scheduled overnight, which is most of them, went off some time that
afternoon. A run whose moment passed while the machine slept is taken if it is under six hours late
and skipped if it is not (`isStillWorthRunning`, which is the one part of that path a test can
reach). **The behavioural difference that cannot be avoided: agents only run while
Cirrus is open.** WorkManager persists its queue, so a sleeping phone fires a missed 07:30 late; a
desktop app that was not running missed it, and the next occurrence is booked instead. Firing a
fortnight of stale briefings at launch would be worse than skipping them.

**Read-aloud summarises, on both builds.** `SpokenSummary` is shared code and behaves identically
here; the desktop only differs in how the audio comes out.

**Read-aloud is PCM, not MP3.** The JVM decodes no MP3 at all, so rather than ship a decoder the
ElevenLabs client asks for raw PCM and `javax.sound.sampled` plays it directly against a format that
is known and fixed. `SystemVoice` replaces `TextToSpeech` and drives whatever the desktop has —
`say`, `spd-say`, `espeak`, or SAPI through PowerShell. Text goes in on **stdin**, never on the
command line: an answer read aloud is arbitrary model output, and one containing a quote or a `$(`
would otherwise be assembled into a command.

**Spotify signs in over loopback.** A desktop app cannot claim the `cirrus://` scheme without
writing itself into the system's handler table, so the redirect is `http://127.0.0.1:8888/…`,
served by a JDK `HttpServer` up only for the length of one sign-in. The port is fixed because
Spotify matches the redirect character for character. The PKCE verifier is held in memory rather
than persisted — the listener that consumes it is in this same process.

**Skills live in a JSON file, and nothing about them is a secret.** `SkillRepository` is a
[JsonStore] like every other store here, and unlike the MCP servers it has no cipher — a skill is
public text from a public repository, so there is nothing in it to protect. The registry client
rides on `plainHttp`, a client that carries no credential at all: `download_file` fetches a URL the
*model* chose, and every other client in `AppContainer` attaches somebody's key in an interceptor,
so reusing one would hand that key to a host named in a chat message. It is not `mcpHttp` either,
which disables the call timeout for a long-lived SSE stream — a download that never finishes is a
hung tool call in the middle of a turn.

**What is deliberately absent.** Dictation (`SpeechRecognizer` has no counterpart worth shipping, and
a bundled model would dwarf the app), location, and `media_control`. All three are gone from the
settings catalogue as well as from the tool registry, because a switch the model can read about is a
capability it will offer — and a tool named in a fallback message that does not exist is exactly the
"this app cannot do that" versus "not until somebody flips a switch" confusion `explainRefusal` is
there to prevent. `GenerationService` is not ported either: nothing freezes a desktop process
mid-stream.

**Settings is one scrolling page**, not Android's list of sub-screens — a 1180pt window can show it,
and a phone's navigation pattern here would be a worse app. `SettingsSection` still exists and
`SettingsCatalogTest` still asserts that every `SettingSwitch.path` names a section that does. The
`ABOUT` section is the desktop's own: it names the data folder and offers to open it, because this
is the build with no Keystore and no database, so "on this computer only" is a claim the user should
be able to go and check — and it is also the answer to what backing Cirrus up means here, which on
Android is the system's problem and here is nobody's until somebody says which folder to copy.

Read current desktop test totals from the JUnit XML in `desktop/build/test-results/test`.

## Gotchas

- `encodeDefaults = false` means `stream = true` (a default) is omitted from serialized
  requests — don't assert on it in tests.
- The inline-emphasis matcher is simple: `**bold *italic***` (inner closing marker adjacent to
  the outer one) is not disambiguated; `**bold *italic* text**` works.
- `ApiCredentials.normalizeBaseUrl` strips a trailing `/api` so callers can append `/api/...`.
- Room is at **schema version 4**. `MIGRATION_3_4` adds `conversations.agentId`, `agents.keepRuns`
  and the `agent_runs` table, and back-fills `agentId` from each agent's `lastConversationId` so the
  backlog is re-homed too. `keepRuns` declares `@ColumnInfo(defaultValue = "10")` on the entity as
  well as in the ALTER: a default the database has and the entity does not is the kind of mismatch
  that only surfaces as a crash on somebody else's upgrade. `memories` and `agents` came from
  `MIGRATION_2_3`. Column types must match what Room generates exactly or the identity hash check
  fails at open, and every schema change needs a regenerated `app/schemas/*.json` — that file is
  written by a build, so run one after changing an entity.
- **Agents fire from an alarm, not from deferred work.** `AgentAlarms` sets an
  `AlarmManager` alarm at the due time; `AgentAlarmReceiver` enqueues `AgentWorker`; the worker runs
  the generation and books the next alarm. WorkManager was the clock and is a bad one — it defers
  under Doze, and a phone left alone overnight is in Doze at exactly 07:30, so the case the feature
  exists for was the one most likely to be held for hours. It stays the *runner*, for the retry
  chain and the Hilt factory. `setAndAllowWhileIdle` unless the platform already permits the exact
  variant, because `SCHEDULE_EXACT_ALARM` is a permission this app will not ask for. Alarms do not
  survive a reboot, where WorkManager's queue did, so `BootReceiver` puts them back through
  `ScheduleSyncWorker`. This also removed a second bug: `schedule` used to enqueue delayed work
  under the same unique name the worker was running as, with `REPLACE`, so the worker cancelled
  itself while re-booking.
- **Only one agent runs at a time**, and that is load-bearing rather than tidy: `SendNotificationTool`
  is a singleton carrying the conversation its notification should open, so two overlapping runs
  hand each other's threads to each other's notifications. Agents fire on the minute, and "08:00 on
  weekdays" is the likeliest time for anyone to have scheduled two.
- A stalled stream does not throw — it simply never delivers another byte — so `AgentRunner` bounds
  a run with `withTimeout`. Being killed by the work manager's own deadline instead would leave the
  run marked as running forever *and* skip the re-booking that schedules tomorrow's. Runs that were
  killed anyway (reboot, low memory) are closed out by `failInterruptedRuns` on the next start.
- `AgentWorker` re-books the next occurrence under the same unique work name the retry chain uses,
  so it must not do that while returning `Result.retry()` — it would cancel the retry it just asked
  for.
- WorkManager's own initialiser is **removed in the manifest**: workers are built by Hilt, and
  WorkManager initialising itself first means the first scheduled agent cannot be instantiated.
  `CirrusApp` implements `Configuration.Provider` and installs the Hilt factory instead.
- Room was at **schema version 2**. `conversations.autoTitledAt` was added by `MIGRATION_1_2`;
  null means the title belongs to the user and auto-titling must not touch it. A locally derived
  fallback title is stamped `Conversation.FALLBACK_TITLED_AT` (the epoch) so it reads as "titled,
  but long ago" and the next turn is free to replace it. Any further schema change needs a
  migration and a regenerated `app/schemas/*.json`.
- Ollama enables thinking by *default* on any model whose `/api/show` reports the capability, so
  omitting `think` does not mean "no thinking". It also rejects `think: true` outright on a model
  without the capability. Anything that needs a short answer has to send `think: false`
  explicitly — and budget for a model that ignores it.
- MCP servers get their own `OkHttpClient` (`@McpHttp`) that attaches **no** credential. The
  other clients set `Authorization` from a credential holder in an interceptor, and an
  interceptor's `header()` *replaces* whatever the request already had — pointing the MCP
  transports at `@GitHubHttp` (as they originally were) meant every attached server received the
  user's GitHub PAT instead of its own token. Anything per-request-credentialled belongs on a
  client with no auth interceptor.
- GitHub's `/issues` endpoint returns pull requests too. `ListIssuesTool` filters on
  `pull_request == null`; forgetting that double-counts every PR as an issue.
- Since API 29 Android **refuses to execute a binary an app downloaded** into its own data
  directory (W^X). There is therefore no way to install a command-line program *into* Cirrus, and
  `run_command` is limited to what the system's toybox already provides — which varies by vendor,
  hence the `shell.available`/`shell.missing` block in `system_info`. The honest answer for someone
  who wants a package manager is a terminal app with its own userland, which `install_app` can offer
  and nothing here can be.
- A blocking read on a pipe **cannot be ended from another thread** on Linux: not by interrupting
  it, not by `destroyForcibly` on the direct child, and not by closing the stream. Anything with a
  deadline over a subprocess has to stop *waiting* rather than try to stop the read — see
  `ShellRunner`, where the reader is a daemon thread and the timeout sits on `Thread.join`.
- A **refusal is not "Unknown tool"**. `ToolRegistry.explainRefusal` names the switch that is in the
  way and where it lives, because a model that cannot tell "this app cannot do that" from "not until
  somebody flips a switch" guesses the first one — and then tells the user their app lacks a feature
  it shipped with, with nothing in the conversation to correct it.
- **Spotify's playback API needs Premium** and answers 403 on free accounts with a message about
  nothing else. `SpotifyTool` catches it and points at `media_control`, which drives Android's own
  media keys, needs no account, and works with any player. A 404 on `me/player` means no active
  device, not a missing endpoint.
- The Spotify redirect is `cirrus://spotify/callback` and must match the registration **exactly**.
  `MainActivity` is `singleTop` so the return lands in `onNewIntent` rather than a second instance,
  and the PKCE verifier is persisted rather than held in memory — Android is free to kill Cirrus
  while somebody reads the consent screen.
- **Android blocks activity starts from the background**, so `open_app` and `install_app` check
  `IMPORTANCE_FOREGROUND` first and return an explanation rather than reporting success for a screen
  that never appeared. A scheduled agent calling either at 3am gets the refusal, which is correct.
- `Modifier.size(n.dp)` on an `IconButton` shrinks its **hit rectangle**, not just its bounds, so
  anything under 48dp quietly breaks the touch-target minimum. Use
  `Modifier.minimumInteractiveComponentSize()` and size the `Icon` inside it instead.
- `LiveRegionMode` has no "off". To stop TalkBack announcing a message, omit the `semantics` block
  rather than trying to set a mode — see the `.then(...)` in `AssistantMessage`.
- Material 3 tooltip types are `@ExperimentalMaterial3Api`. `HelpTooltip`/`HelpBadge` keep them
  out of their own signatures so call sites need no opt-in — don't leak `TooltipState` back out.
- Do not write raw control characters into Kotlin sources. A literal NUL in a char literal makes
  the file binary to `grep` and breaks the parser; use `it.code == 0` instead.
- **Never run a turn on `viewModelScope`.** Each conversation gets its own back-stack entry and
  therefore its own ViewModel, so that scope dies when you switch threads — and a backgrounded
  process is frozen by the OS within seconds, which stalls the socket read until the connection
  dies. Anything that has to survive the screen belongs on the application scope, with
  `GenerationService` up for as long as it runs.
- Anything that speaks, records or renders on a Canvas has a package-visibility catch: without a
  `<queries>` entry for `android.intent.action.TTS_SERVICE`, `TextToSpeech` silently binds to no
  engine on Android 11+, exactly as `SpeechRecognizer` does without its own.
- Compose's `PlaceholderVerticalAlign.AboveBaseline` puts the *bottom* of an inline placeholder on
  the text baseline, so anything with a descender hangs below the line. Inline maths is made
  symmetric about the maths axis and aligned with `TextCenter` instead.
- The two contours in `CirrusMark.kt` produce the app, launcher and notification marks.
  Run `docs/artwork/icons.cjs` to rebuild Android resources, ICNS, ICO, PNG and SVG assets.
  Follow [the gallery guide](docs/screenshots/README.md) to render the matching banners.
  In-app icons use a single tint except for the welcome badge.
- `flow.collectAsState(initial)` on a **`StateFlow`** selects the plain-`Flow` overload, which shows
  the supplied `initial` for the first composition and only catches up a frame later. On the desktop
  build that meant composition one saw a default `AppSettings` — and since the start destination is
  `remember`ed from exactly that frame, a user who had finished the wizard was posted back into it on
  every launch. Call `collectAsState()` with no argument on a `StateFlow`; the container has already
  loaded it before the first window exists.
- The macOS title bar made transparent by `applyNativeChrome` is **still there and still takes the
  drag**. Anything interactive placed in the top `TitleBarHeight` of the window will look clickable
  and not be. Screens inset past it rather than drawing into it.
- The skills registry has **no endpoint that lists everything**, and `/api/search` returns a 400 for
  a query under two characters. That is why the Explore page opens on curated topic chips rather
  than on an empty search box: each chip is an ordinary search through the same call, so there is no
  second data path and no hand-maintained list to go stale. `SkillsRegistryClient.search` returns an
  empty list rather than raising below the floor, because that is what the field looks like while
  somebody is still typing.
- A **literal byte-order mark in a Kotlin source is a lint error** (`ByteOrderMark`), for the same
  reason a raw NUL is: it makes the file binary to the tools that read it. `parseSkillDocument` has
  to strip one — Windows editors put it in front of a `SKILL.md`'s opening `---`, which would stop
  the frontmatter being recognised at all — so it is written `'\uFEFF'` via a named constant.
- A stream that ends without a chunk carrying `done` is **truncated, not finished**
  (`OllamaException.Truncated`). Treating it as a normal completion is what makes half an answer
  look like the model's final word. `ChatEngine` re-issues such a round only while it has emitted
  nothing; after the first delta, restarting would duplicate text on screen.
