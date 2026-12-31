package dev.klaiber.cirrus.di

import dev.klaiber.cirrus.cirrusVersion
import dev.klaiber.cirrus.data.remote.ApiCredentials
import dev.klaiber.cirrus.data.remote.ModelCapabilityDetector
import dev.klaiber.cirrus.data.remote.OllamaClient
import dev.klaiber.cirrus.data.mcp.McpClient
import dev.klaiber.cirrus.data.mcp.SseMcpTransport
import dev.klaiber.cirrus.data.mcp.StreamableHttpMcpTransport
import dev.klaiber.cirrus.data.remote.elevenlabs.ElevenLabsClient
import dev.klaiber.cirrus.data.remote.elevenlabs.ElevenLabsCredentials
import dev.klaiber.cirrus.data.remote.github.GitHubClient
import dev.klaiber.cirrus.data.remote.github.GitHubCredentials
import dev.klaiber.cirrus.data.remote.skills.SkillsRegistryClient
import dev.klaiber.cirrus.data.remote.spotify.SpotifyAuth
import dev.klaiber.cirrus.data.remote.spotify.SpotifyClient
import dev.klaiber.cirrus.data.remote.spotify.SpotifyCredentials
import dev.klaiber.cirrus.data.AttachmentImporter
import dev.klaiber.cirrus.data.repository.AgentRepository
import dev.klaiber.cirrus.data.repository.ConversationRepository
import dev.klaiber.cirrus.data.repository.JsonStore
import dev.klaiber.cirrus.data.repository.McpServerRepository
import dev.klaiber.cirrus.data.repository.MemoryRepository
import dev.klaiber.cirrus.data.repository.ModelRepository
import dev.klaiber.cirrus.data.repository.SettingsRepository
import dev.klaiber.cirrus.data.repository.SkillRepository
import dev.klaiber.cirrus.domain.ChatEngine
import dev.klaiber.cirrus.domain.ConversationTitler
import dev.klaiber.cirrus.domain.SpeechController
import dev.klaiber.cirrus.domain.SpokenSummary
import dev.klaiber.cirrus.domain.SuggestionGenerator
import dev.klaiber.cirrus.domain.agents.AgentRunner
import dev.klaiber.cirrus.domain.agents.AgentScheduler
import dev.klaiber.cirrus.domain.memory.ConsolidationScheduler
import dev.klaiber.cirrus.domain.memory.MemoryConsolidator
import dev.klaiber.cirrus.domain.SystemVoice
import dev.klaiber.cirrus.domain.TurnController
import dev.klaiber.cirrus.domain.notify.DesktopNotifier
import dev.klaiber.cirrus.domain.spotify.SpotifyRedirectListener
import dev.klaiber.cirrus.domain.spotify.SpotifySession
import dev.klaiber.cirrus.domain.tools.CirrusTool
import dev.klaiber.cirrus.domain.files.DesktopDownloadSink
import dev.klaiber.cirrus.domain.files.ScratchpadBrowser
import dev.klaiber.cirrus.domain.tools.DescribeSettingsTool
import dev.klaiber.cirrus.domain.tools.DownloadFileTool
import dev.klaiber.cirrus.domain.tools.DeviceToolSet
import dev.klaiber.cirrus.domain.tools.ForgetTool
import dev.klaiber.cirrus.domain.tools.GitHubToolSet
import dev.klaiber.cirrus.domain.tools.ListSkillsTool
import dev.klaiber.cirrus.domain.tools.SkillToolSet
import dev.klaiber.cirrus.domain.tools.UseSkillTool
import dev.klaiber.cirrus.domain.tools.McpToolSet
import dev.klaiber.cirrus.domain.tools.MemoryToolSet
import dev.klaiber.cirrus.domain.tools.RecallTool
import dev.klaiber.cirrus.domain.tools.RememberTool
import dev.klaiber.cirrus.domain.tools.SendNotificationTool
import dev.klaiber.cirrus.domain.tools.SpotifyToolSet
import dev.klaiber.cirrus.domain.tools.ToolRegistry
import dev.klaiber.cirrus.domain.tools.WebFetchTool
import dev.klaiber.cirrus.domain.tools.WebSearchTool
import dev.klaiber.cirrus.domain.tools.github.CommentTool
import dev.klaiber.cirrus.domain.tools.github.CreateIssueTool
import dev.klaiber.cirrus.domain.tools.github.GetIssueTool
import dev.klaiber.cirrus.domain.tools.github.GetPullRequestTool
import dev.klaiber.cirrus.domain.tools.github.ListDirectoryTool
import dev.klaiber.cirrus.domain.tools.github.ListIssuesTool
import dev.klaiber.cirrus.domain.tools.github.ListPullRequestsTool
import dev.klaiber.cirrus.domain.tools.github.ListReposTool
import dev.klaiber.cirrus.domain.tools.github.ReadFileTool
import dev.klaiber.cirrus.domain.tools.github.ReviewPullRequestTool
import dev.klaiber.cirrus.domain.tools.github.SearchCodeTool
import dev.klaiber.cirrus.domain.tools.github.WriteFileTool
import dev.klaiber.cirrus.domain.tools.shell.CalendarTool
import dev.klaiber.cirrus.domain.tools.shell.CleanWorkspaceTool
import dev.klaiber.cirrus.domain.tools.shell.DateTimeTool
import dev.klaiber.cirrus.domain.tools.shell.ListAppsTool
import dev.klaiber.cirrus.domain.tools.shell.OpenAppTool
import dev.klaiber.cirrus.domain.tools.shell.RunCommandTool
import dev.klaiber.cirrus.domain.tools.shell.SaveFileTool
import dev.klaiber.cirrus.domain.tools.shell.ShellRunner
import dev.klaiber.cirrus.domain.tools.shell.ShellWorkspace
import dev.klaiber.cirrus.domain.tools.shell.SystemInfoTool
import dev.klaiber.cirrus.domain.tools.spotify.SpotifyLibraryTool
import dev.klaiber.cirrus.domain.tools.spotify.SpotifyNowPlayingTool
import dev.klaiber.cirrus.domain.tools.spotify.SpotifyPlaybackTool
import dev.klaiber.cirrus.domain.tools.spotify.SpotifyPlaylistEditTool
import dev.klaiber.cirrus.domain.tools.spotify.SpotifySearchTool
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * The desktop build's dependency graph, wired by hand.
 *
 * There is no Hilt on the JVM, and there does not need to be: the graph is small and fixed, and
 * an explicit list is easier to audit than an injected set when the question is "which of these
 * can do something?". Everything is a `val` so the wiring order is the only thing that matters.
 */
class AppContainer(
    /**
     * Where every store lives. Public because the About section names it and offers to open it:
     * this is the build with no Keystore and no database, so "on this computer only" is a claim
     * the user is entitled to go and verify.
     */
    val dataDir: File,
    private val scope: CoroutineScope,
) {

    // ---- JSON --------------------------------------------------------------------------------

    /** The wire protocol: unknown keys ignored, defaults omitted, nulls dropped. */
    val wireJson: Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = false
    }

    /** Persistence: defaults written so a fresh file is complete, and pretty-printed to read. */
    private val persistenceJson: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    // ---- Credentials -------------------------------------------------------------------------

    val apiCredentials = ApiCredentials(
        dev.klaiber.cirrus.data.remote.ChatGptAccount(File(dataDir, "chatgpt.session")),
    )
    val gitHubCredentials = GitHubCredentials()
    val spotifyCredentials = SpotifyCredentials()
    val elevenLabsCredentials = ElevenLabsCredentials()

    // ---- HTTP --------------------------------------------------------------------------------

    private val ollamaHttp: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            val builder = chain.request().newBuilder()
                .header("User-Agent", "Cirrus/$cirrusVersion (Desktop)")
            chain.proceed(builder.build())
        }
        .connectTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        // A long generation legitimately holds the socket open with sparse writes, so the read
        // and overall call timeouts are disabled and cancellation is driven by the UI.
        .readTimeout(0, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /**
     * The MCP client carries **no** credential of its own.
     *
     * An interceptor's `header()` replaces whatever the request already had, so pointing the MCP
     * transports at either client above would send every attached server the user's Ollama or
     * GitHub token instead of its own. Anything per-request-credentialled belongs on a client with
     * no auth interceptor.
     */
    private val mcpHttp: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", "Cirrus/$cirrusVersion (Desktop)")
                    .build(),
            )
        }
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        // No call timeout: an SSE transport holds the response open by design.
        .callTimeout(0, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /**
     * Spotify's own client, for the reason GitHub has one: the Ollama client attaches the Ollama
     * key to every request, and that key must never reach a third party. Its own interceptor is
     * absent because [SpotifyClient] sets the bearer per call from the session's live token.
     */
    private val spotifyHttp: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", "Cirrus/$cirrusVersion (Desktop)")
                    .build(),
            )
        }
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /**
     * The client for hosts Cirrus has no account with: the skills registry, and downloaded files.
     *
     * Carries no credential, which is the whole reason it is not one of the others. `download_file`
     * fetches a URL the *model* chose, and every client above attaches somebody's key in an
     * interceptor — so reusing one would hand that key to a host named in a chat message. Bounded
     * on every axis, unlike [mcpHttp]: a download has no long-lived stream to wait on, and one that
     * never finishes is a hung tool call in the middle of a turn.
     */
    private val plainHttp: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", "Cirrus/$cirrusVersion (Desktop)")
                    .build(),
            )
        }
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .callTimeout(120, TimeUnit.SECONDS)
        // Redirects are the norm for a file URL — a CDN, a shortener, an http→https bounce — and
        // the final URL is reported back so the model knows where the bytes came from.
        .followRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    private val gitHubHttp: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            val builder = chain.request().newBuilder()
                .header("User-Agent", "Cirrus/$cirrusVersion (Desktop)")
            gitHubCredentials.token?.let { token -> builder.header("Authorization", "Bearer $token") }
            chain.proceed(builder.build())
        }
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    // ---- Data layer --------------------------------------------------------------------------

    val ollamaClient = OllamaClient(ollamaHttp, wireJson, apiCredentials)
    val gitHubClient = GitHubClient(gitHubHttp, wireJson, gitHubCredentials)
    private val capabilityDetector = ModelCapabilityDetector(wireJson)

    val mcpClient = McpClient(
        streamableHttp = StreamableHttpMcpTransport(mcpHttp),
        sse = SseMcpTransport(mcpHttp, wireJson),
        json = wireJson,
    )

    // ---- Repositories ------------------------------------------------------------------------

    // ElevenLabs rides on the Spotify client: neither attaches a credential in an interceptor,
    // both set their own header per call, and a second identical builder would only be a second
    // place to get the timeouts wrong.
    val elevenLabsClient = ElevenLabsClient(spotifyHttp, elevenLabsCredentials, wireJson)

    val spotifyClient = SpotifyClient(spotifyHttp, wireJson, spotifyCredentials)
    private val spotifyAuth = SpotifyAuth(spotifyHttp, spotifyCredentials, wireJson)

    val settingsRepository = SettingsRepository(
        store = JsonStore(File(dataDir, "settings.json"), persistenceJson),
        credentials = apiCredentials,
        gitHubCredentials = gitHubCredentials,
        spotifyCredentials = spotifyCredentials,
        elevenLabsCredentials = elevenLabsCredentials,
    )

    val spotifySession = SpotifySession(
        auth = spotifyAuth,
        client = spotifyClient,
        credentials = spotifyCredentials,
        settings = settingsRepository,
        redirects = SpotifyRedirectListener(),
    )

    val conversationRepository = ConversationRepository(
        store = JsonStore(File(dataDir, "conversations.json"), persistenceJson),
    )

    val memoryRepository = MemoryRepository(
        store = JsonStore(File(dataDir, "memories.json"), persistenceJson),
    )

    val mcpServerRepository = McpServerRepository(
        store = JsonStore(File(dataDir, "mcp-servers.json"), persistenceJson),
        client = mcpClient,
        json = wireJson,
        scope = scope,
    )

    val skillsRegistryClient = SkillsRegistryClient(plainHttp, wireJson)

    val skillRepository = SkillRepository(
        store = JsonStore(File(dataDir, "skills.json"), persistenceJson),
        registry = skillsRegistryClient,
    )

    val agentRepository = AgentRepository(
        store = JsonStore(File(dataDir, "agents.json"), persistenceJson),
        conversations = conversationRepository,
    )

    val modelRepository = ModelRepository(ollamaClient, capabilityDetector, scope)

    // ---- Tools -------------------------------------------------------------------------------

    val attachmentImporter = AttachmentImporter(dataDir)

    val notifier = DesktopNotifier()

    val projects = dev.klaiber.cirrus.domain.workspace.ProjectWorkspace(File(dataDir, "projects"))
    val shellWorkspace = ShellWorkspace(File(dataDir, "workspace"))
    private val shellRunner = ShellRunner(shellWorkspace)

    private val webSearchTool = WebSearchTool(ollamaClient, settingsRepository)
    private val webFetchTool = WebFetchTool(ollamaClient)
    /** Where a downloaded file goes so the user can open it: their own ~/Downloads. */
    val downloadSink = DesktopDownloadSink()

    /** The scratchpad from the user's side, for the files screen. */
    val scratchpadBrowser = ScratchpadBrowser(shellWorkspace)

    private val downloadFileTool = DownloadFileTool(plainHttp, shellWorkspace, downloadSink)

    private val gitHubToolSet = GitHubToolSet(
        listRepos = ListReposTool(gitHubClient),
        searchCode = SearchCodeTool(gitHubClient),
        readFile = ReadFileTool(gitHubClient),
        listDirectory = ListDirectoryTool(gitHubClient),
        listIssues = ListIssuesTool(gitHubClient),
        getIssue = GetIssueTool(gitHubClient),
        listPulls = ListPullRequestsTool(gitHubClient),
        getPull = GetPullRequestTool(gitHubClient),
        createIssue = CreateIssueTool(gitHubClient),
        comment = CommentTool(gitHubClient),
        reviewPull = ReviewPullRequestTool(gitHubClient),
        writeFile = WriteFileTool(gitHubClient),
    )

    private val memoryToolSet = MemoryToolSet(
        remember = RememberTool(memoryRepository),
        recall = RecallTool(memoryRepository),
        forget = ForgetTool(memoryRepository),
    )

    private val notificationTool = SendNotificationTool(notifier)

    private val deviceToolSet = DeviceToolSet(
        workspace = projects.tools(scratchpadBrowser),
        shell = listOfNotNull(
            if (dev.klaiber.cirrus.domain.DesktopPlatform.name == "Windows") null
            else RunCommandTool(shellRunner, shellWorkspace, settingsRepository),
            CleanWorkspaceTool(shellWorkspace),
            SaveFileTool(scratchpadBrowser, downloadSink),
            DateTimeTool(),
            CalendarTool(),
            SystemInfoTool(shellWorkspace),
        ),
        apps = listOf(
            ListAppsTool(),
            OpenAppTool(),
        ),
    )

    private val spotifyToolSet = SpotifyToolSet(
        all = listOf(
            SpotifySearchTool(spotifySession, spotifyClient),
            SpotifyNowPlayingTool(spotifySession, spotifyClient),
            SpotifyLibraryTool(spotifySession, spotifyClient),
            SpotifyPlaybackTool(spotifySession, spotifyClient, settingsRepository),
            SpotifyPlaylistEditTool(spotifySession, spotifyClient),
        ),
    )

    private val skillToolSet = SkillToolSet(
        repository = skillRepository,
        list = ListSkillsTool(skillRepository),
        use = UseSkillTool(skillRepository),
    )

    private val settingsTool = DescribeSettingsTool(settingsRepository)

    private val mcpToolSet = McpToolSet(repository = mcpServerRepository, client = mcpClient)

    val toolRegistry = ToolRegistry(
        webSearchTool = webSearchTool,
        webFetchTool = webFetchTool,
        downloadFileTool = downloadFileTool,
        gitHubTools = gitHubToolSet,
        memoryTools = memoryToolSet,
        notificationTool = notificationTool,
        skillTools = skillToolSet,
        deviceTools = deviceToolSet,
        spotifyTools = spotifyToolSet,
        settingsTool = settingsTool,
        mcpTools = mcpToolSet,
        settingsRepository = settingsRepository,
        gitHubCredentials = gitHubCredentials,
        spotifyCredentials = spotifyCredentials,
    )

    // ---- Domain ------------------------------------------------------------------------------

    val chatEngine = ChatEngine(ollamaClient, toolRegistry, wireJson)

    val conversationTitler = ConversationTitler(
        conversations = conversationRepository,
        settings = settingsRepository,
        models = modelRepository,
        engine = chatEngine,
        scope = scope,
    )

    /**
     * Read-aloud, on the application scope for the reason turns are: audio outlives the screen
     * that started it.
     */
    /**
     * What gets spoken, as opposed to what was written. Built here rather than inside the
     * controller because it needs the engine and the model catalogue, and the controller's job is
     * only to make sound come out.
     */
    private val spokenSummary = SpokenSummary(
        engine = chatEngine,
        settings = settingsRepository,
        models = modelRepository,
    )

    val speechController = SpeechController(
        cacheDir = File(dataDir, "cache"),
        elevenLabs = elevenLabsClient,
        systemVoice = SystemVoice(),
        settingsRepository = settingsRepository,
        spokenSummary = spokenSummary,
        scope = scope,
    )

    private val agentRunner = AgentRunner(
        agents = agentRepository,
        conversations = conversationRepository,
        models = modelRepository,
        settings = settingsRepository,
        memories = memoryRepository,
        engine = chatEngine,
        notifier = notifier,
        notificationTool = notificationTool,
    )

    val agentScheduler = AgentScheduler(
        agents = agentRepository,
        runner = agentRunner,
        scope = scope,
    )

    private val memoryConsolidator = MemoryConsolidator(
        client = ollamaClient,
        memories = memoryRepository,
        conversations = conversationRepository,
        models = modelRepository,
        settings = settingsRepository,
        json = wireJson,
    )

    val consolidationScheduler = ConsolidationScheduler(
        settings = settingsRepository,
        consolidator = memoryConsolidator,
        scope = scope,
    )

    val suggestionGenerator = SuggestionGenerator(
        engine = chatEngine,
        settings = settingsRepository,
        models = modelRepository,
        json = wireJson,
        scope = scope,
    )

    val turnController = TurnController(
        conversations = conversationRepository,
        settings = settingsRepository,
        engine = chatEngine,
        titler = conversationTitler,
        memories = memoryRepository,
        scope = scope,
    )

    /** Loads the persisted stores and clears the scratch workspace from the last session. */
    suspend fun start() {
        settingsRepository.load()
        conversationRepository.load()
        memoryRepository.load()
        mcpServerRepository.load()
        skillRepository.load()
        agentRepository.load()
        agentScheduler.syncAll()
        consolidationScheduler.sync()
        // Housekeeping, not a wipe: only scratchpads whose conversation has been deleted, and
        // any nobody has touched in a week. Clearing everything on start meant a conversation
        // continued the next morning had lost the file it was working on.
        shellWorkspace.prune(
            liveConversationIds = conversationRepository.allConversationIds(),
            // Null under the default, which keeps everything: only scratchpads whose conversation
            // is gone are dropped then.
            staleMs = settingsRepository.current.value.scratchpadRetention.idleMs,
        )
    }
}
