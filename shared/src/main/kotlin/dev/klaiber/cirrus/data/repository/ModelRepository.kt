package dev.klaiber.cirrus.data.repository

import dev.klaiber.cirrus.data.remote.ModelCapabilityDetector
import dev.klaiber.cirrus.data.remote.Endpoint
import dev.klaiber.cirrus.data.remote.OllamaClient
import dev.klaiber.cirrus.data.remote.dto.ShowResponseDto
import dev.klaiber.cirrus.data.remote.dto.TagModelDto
import dev.klaiber.cirrus.domain.model.ModelInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * In-memory cache of the host's model catalogue.
 *
 * The list is small and changes rarely, so it is refreshed on demand rather than persisted;
 * a cold start with no network simply shows the last-known list as empty and surfaces the error.
 *
 * `/api/tags` carries no capability information, so each entry is enriched in the background
 * from `/api/show`. That pass is best-effort: the picker renders immediately from name-derived
 * guesses and upgrades in place as answers land.
 */
class ModelRepository(
    private val client: OllamaClient,
    private val detector: ModelCapabilityDetector,
    private val scope: CoroutineScope,
) {
    private val refreshMutex = Mutex()

    private val _models = MutableStateFlow<List<ModelInfo>>(emptyList())
    val models: StateFlow<List<ModelInfo>> = _models.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    /** True while capability details are still arriving, after the list itself is on screen. */
    private val _isLoadingDetails = MutableStateFlow(false)
    val isLoadingDetails: StateFlow<Boolean> = _isLoadingDetails.asStateFlow()

    private var detailJob: Job? = null

    @Volatile private var catalogueEndpoint: Endpoint? = null

    internal fun currentModels(): List<ModelInfo> =
        if (catalogueEndpoint === client.endpoint) _models.value else emptyList()

    suspend fun refresh(): Result<List<ModelInfo>> = refresh(client.endpoint)

    internal suspend fun refresh(target: Endpoint): Result<List<ModelInfo>> = refreshMutex.withLock {
        if (target !== client.endpoint) {
            return@withLock Result.failure(IllegalStateException("Endpoint changed. Refresh models."))
        }
        if (catalogueEndpoint !== target) {
            detailJob?.cancel()
            _models.value = emptyList()
            catalogueEndpoint = target
        }
        _isRefreshing.value = true
        try {
            runCatching { client.listModels(target).map { toModelInfo(it, target) }.let { list ->
                if (target.plan) list else list.sortedBy { it.name }
            }.also {
                check(target === client.endpoint) { "Endpoint changed. Refresh models." }
            } }
                .onSuccess { models ->
                    _models.value = models
                    if (!target.compatible) loadCapabilities(models, target)
                }
        } finally {
            _isRefreshing.value = false
        }
    }

    /** Refreshes only when nothing is cached yet, for screen entry. */
    suspend fun refreshIfEmpty(): Result<List<ModelInfo>> =
        if (_models.value.isEmpty() || catalogueEndpoint !== client.endpoint) refresh() else Result.success(_models.value)

    /** A settings test must never reuse another host's catalogue or probe its model there. */
    internal suspend fun testConnection(
        target: Endpoint,
        configured: String,
    ): Result<String> = runCatching {
        check(target === client.endpoint) { "Endpoint changed. Test again." }
        val model = configured.ifBlank {
            val available = currentModels().ifEmpty { refresh(target).getOrThrow() }
            available.firstOrNull()?.name ?: error("No models listed. Enter a model ID first.")
        }
        client.validateCredentials(model, target).getOrThrow()
        check(target === client.endpoint) { "Endpoint changed. Test again." }
        model
    }

    fun find(name: String): ModelInfo? = if (catalogueEndpoint === client.endpoint) {
        _models.value.firstOrNull { it.name == name }
    } else null

    /**
     * Fills in capabilities from `/api/show`, a few models at a time.
     *
     * Runs on the application scope rather than the caller's: a screen being closed mid-pass
     * should not abandon a catalogue that every other screen shares. A host without the route
     * fails identically for every model, so the pass gives up once the first handful all fail.
     */
    private fun loadCapabilities(models: List<ModelInfo>, target: Endpoint) {
        detailJob?.cancel()
        detailJob = scope.launch {
            _isLoadingDetails.value = true
            try {
                var succeeded = 0
                var failed = 0
                for (batch in models.chunked(DETAIL_BATCH_SIZE)) {
                    if (target !== client.endpoint) break
                    val outcomes = coroutineScope {
                        batch.map { model -> async { fetchCapabilities(model.name, target) } }.awaitAll()
                    }
                    succeeded += outcomes.count { it }
                    failed += outcomes.count { !it }
                    if (succeeded == 0 && failed >= GIVE_UP_AFTER_FAILURES) break
                }
            } finally {
                _isLoadingDetails.value = false
            }
        }
    }

    /** Returns true when the host answered, so the caller can tell "no route" from "one bad model". */
    private suspend fun fetchCapabilities(name: String, target: Endpoint): Boolean {
        val detail = runCatching { client.showModel(name, target) }.getOrNull() ?: return false
        if (target !== client.endpoint) return false
        _models.update { current ->
            if (catalogueEndpoint !== target) current
            else current.map { model -> if (model.name == name) model.merge(detail) else model }
        }
        return true
    }

    /** Detail already known from `/api/tags` is kept when `/api/show` is silent about it. */
    private fun ModelInfo.merge(detail: ShowResponseDto): ModelInfo =
        detector.detect(detail).let { detected ->
            copy(
                parameterSize = detected.parameterSize ?: parameterSize,
                quantization = detected.quantization ?: quantization,
                family = detected.family ?: family,
                reportedCapabilities = detected.capabilities,
                contextLength = detected.contextLength ?: contextLength,
                remoteHost = detected.remoteHost ?: remoteHost,
            )
        }

    private fun toModelInfo(dto: TagModelDto, target: Endpoint): ModelInfo = ModelInfo(
        name = dto.name,
        displayLabel = dto.displayLabel,
        remoteHost = target.baseUrl.takeIf { target.compatible && it.startsWith("https://") },
        sizeBytes = dto.size,
        parameterSize = dto.details?.parameterSize?.takeIf { it.isNotBlank() },
        quantization = dto.details?.quantizationLevel?.takeIf { it.isNotBlank() },
        family = dto.details?.family?.takeIf { it.isNotBlank() },
        modifiedAt = dto.modifiedAt,
    )

    private companion object {
        const val DETAIL_BATCH_SIZE = 4
        const val GIVE_UP_AFTER_FAILURES = 4
    }
}
