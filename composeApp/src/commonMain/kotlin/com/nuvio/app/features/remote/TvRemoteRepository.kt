package com.nuvio.app.features.remote

import co.touchlab.kermit.Logger
import com.nuvio.app.core.auth.DeviceClientMetadata
import com.nuvio.app.core.auth.currentDeviceClientMetadata
import com.nuvio.app.core.sync.SyncClientIdentity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.random.Random
import kotlin.time.TimeSource
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

internal interface TvRemoteClientIdentityProvider {
    fun currentClientId(): String
    fun currentClientMetadata(): DeviceClientMetadata
}

internal object DefaultTvRemoteClientIdentityProvider : TvRemoteClientIdentityProvider {
    override fun currentClientId(): String = SyncClientIdentity.currentClientId()
    override fun currentClientMetadata(): DeviceClientMetadata = currentDeviceClientMetadata()
}

interface TvRemoteSessionController {
    val state: StateFlow<TvRemoteConnectionState>

    fun start(userId: String? = null, profileId: Int? = null)
    fun stop()
    fun setRoutePlaybackToTv(enabled: Boolean)
    fun openSheet()
    fun closeSheet()
    fun disconnect()
    fun reconnectNow()
    fun connectToDevice(device: DiscoveredTvDevice)

    suspend fun sendPing(): Result<TvRemoteCommandResponse>
    suspend fun sendTestToast(message: String): Result<TvRemoteCommandResponse>
    suspend fun togglePlayPause(paused: Boolean? = null): Result<TvRemoteCommandResponse>
    suspend fun seekTo(positionMs: Long): Result<TvRemoteCommandResponse>
    suspend fun seekBy(deltaMs: Long): Result<TvRemoteCommandResponse>
    suspend fun disableSubtitles(): Result<TvRemoteCommandResponse>
    suspend fun selectSubtitle(option: TvRemoteSubtitleOption): Result<TvRemoteCommandResponse>
    suspend fun adjustSubtitleOffset(deltaMs: Int): Result<TvRemoteCommandResponse>
    suspend fun setSubtitleOffset(offsetMs: Int): Result<TvRemoteCommandResponse>
    suspend fun resetSubtitleOffset(): Result<TvRemoteCommandResponse>
    suspend fun castMedia(request: TvRemoteCastRequest): Result<TvRemoteCommandResponse>
    suspend fun activateProfile(profileId: Int? = null): Result<TvRemoteCommandResponse>
    suspend fun selectAudioTrack(trackIndex: Int): Result<TvRemoteCommandResponse>
    suspend fun adjustAudioDelay(deltaMs: Int): Result<TvRemoteCommandResponse>
    suspend fun resetAudioDelay(): Result<TvRemoteCommandResponse>
    suspend fun setAudioAmplification(db: Int): Result<TvRemoteCommandResponse>
    suspend fun setNightMode(mode: TvRemoteNightMode): Result<TvRemoteCommandResponse>
    suspend fun setPlaybackSpeed(speed: Float): Result<TvRemoteCommandResponse>
    suspend fun selectChapter(index: Int): Result<TvRemoteCommandResponse>
    suspend fun skipChapter(forward: Boolean): Result<TvRemoteCommandResponse>
    suspend fun toggleAspectRatio(): Result<TvRemoteCommandResponse>
    suspend fun switchEngine(): Result<TvRemoteCommandResponse>
    suspend fun toggleStreamInfo(): Result<TvRemoteCommandResponse>
    suspend fun toggleStatsHud(): Result<TvRemoteCommandResponse>
    suspend fun skipIntro(): Result<TvRemoteCommandResponse>
    suspend fun playNextEpisode(): Result<TvRemoteCommandResponse>
    suspend fun selectEpisode(videoId: String, season: Int, episode: Int): Result<TvRemoteCommandResponse>
    suspend fun openTvPanel(panel: TvRemotePanel): Result<TvRemoteCommandResponse>
    suspend fun refreshState(): Result<TvRemoteStateResponse>
    suspend fun sendCommand(command: TvRemoteCommand): Result<TvRemoteCommandResponse>
}

internal data class RemoteSessionIdentity(
    val userId: String?,
    val profileId: Int?,
) {
    val isSignedIn: Boolean get() = !userId.isNullOrBlank()
    val accountHash: String = userId?.takeIf { it.isNotBlank() }?.let(TvRemoteProtocol::accountHash).orEmpty()
}

internal class TvRemoteController(
    private val discoverySource: TvRemoteDiscoverySource,
    private val transport: TvRemoteTransport,
    private val identityProvider: TvRemoteClientIdentityProvider,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val keepaliveIntervalMs: Long = KEEPALIVE_INTERVAL_MS,
    private val activePollingIntervalMs: Long = ACTIVE_POLLING_INTERVAL_MS,
    private val nonceGenerator: () -> String = ::defaultNonceHex,
) : TvRemoteSessionController {

    constructor(
        discoveryFlowProvider: () -> Flow<List<DiscoveredTvDevice>>,
        transport: TvRemoteTransport,
        clientIdProvider: () -> String,
        clientMetadataProvider: () -> DeviceClientMetadata,
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        keepaliveIntervalMs: Long = KEEPALIVE_INTERVAL_MS,
        activePollingIntervalMs: Long = ACTIVE_POLLING_INTERVAL_MS,
        nonceGenerator: () -> String = ::defaultNonceHex,
    ) : this(
        discoverySource = object : TvRemoteDiscoverySource {
            override fun discoverServices(): Flow<List<DiscoveredTvDevice>> = discoveryFlowProvider()
        },
        transport = transport,
        identityProvider = object : TvRemoteClientIdentityProvider {
            override fun currentClientId(): String = clientIdProvider()
            override fun currentClientMetadata(): DeviceClientMetadata = clientMetadataProvider()
        },
        scope = scope,
        keepaliveIntervalMs = keepaliveIntervalMs,
        activePollingIntervalMs = activePollingIntervalMs,
        nonceGenerator = nonceGenerator,
    )

    private val log = Logger.withTag("TvRemoteController")
    private val pairMutex = Mutex()

    private val _state = MutableStateFlow(TvRemoteConnectionState())
    override val state: StateFlow<TvRemoteConnectionState> = _state.asStateFlow()

    private var activeIdentity: RemoteSessionIdentity? = null
    private var discoveryJob: Job? = null
    private var keepaliveJob: Job? = null
    private var pairingAttemptJob: Job? = null
    private var suppressedDeviceId: String? = null

    override fun start(userId: String?, profileId: Int?) {
        val normalizedUserId = userId?.trim()?.takeIf { it.isNotEmpty() }
        val normalizedProfileId = if (normalizedUserId != null) (profileId ?: 1) else null
        val nextIdentity = RemoteSessionIdentity(
            userId = normalizedUserId,
            profileId = normalizedProfileId,
        )
        if (activeIdentity == nextIdentity && discoveryJob?.isActive == true) {
            return
        }

        val preserveRoutePref = _state.value.routePlaybackToTv
        stopInternal(unpairCurrent = true, preserveRoutePref = preserveRoutePref)
        activeIdentity = nextIdentity
        suppressedDeviceId = null
        _state.value = TvRemoteConnectionState(
            isScanning = true,
            activeProfileId = normalizedProfileId,
            isMobileSignedIn = nextIdentity.isSignedIn,
            mobileAccountHash = nextIdentity.accountHash,
            routePlaybackToTv = preserveRoutePref,
        )

        discoveryJob = scope.launch {
            try {
                discoverySource.discoverServices().collect { devices ->
                    onDiscoveredDevicesChanged(nextIdentity, devices)
                }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                log.w(error) { "TV discovery stream failed" }
                _state.update { it.copy(isScanning = false, lastError = error.message) }
            }
        }
    }

    override fun stop() {
        stopInternal(unpairCurrent = true, preserveRoutePref = _state.value.routePlaybackToTv)
    }

    override fun setRoutePlaybackToTv(enabled: Boolean) {
        _state.update { it.copy(routePlaybackToTv = enabled) }
    }

    override fun openSheet() {
        if (_state.value.pairedDevice == null && _state.value.discoveredDevices.isEmpty()) return
        _state.update { it.copy(isSheetOpen = true) }
        if (_state.value.pairedDevice != null) {
            restartKeepaliveIfPaired()
            scope.launch { refreshState() }
        }
    }

    override fun closeSheet() {
        if (!_state.value.isSheetOpen) return
        _state.update { it.copy(isSheetOpen = false) }
        restartKeepaliveIfPaired()
    }

    override fun disconnect() {
        val current = _state.value.pairedDevice
        if (current != null) {
            suppressedDeviceId = current.deviceId
            keepaliveJob?.cancel()
            keepaliveJob = null
            _state.update {
                it.copy(
                    pairedDevice = null,
                    lastCommandSummary = "Unlinked from ${current.deviceName}",
                    lastError = null,
                )
            }
            scope.launch {
                transport.unpair(current.host, current.port, current.sessionToken)
            }
        }
    }

    override fun reconnectNow() {
        suppressedDeviceId = null
        val identity = activeIdentity ?: return
        val devices = _state.value.discoveredDevices
        scheduleAutoPair(identity, devices, allowCrossProfile = true, manualRequest = true)
    }

    override fun connectToDevice(device: DiscoveredTvDevice) {
        suppressedDeviceId = null
        val identity = activeIdentity ?: return
        val prioritized = listOf(device) + _state.value.discoveredDevices.filterNot {
            it.serviceName == device.serviceName && it.host == device.host && it.port == device.port
        }
        scheduleAutoPair(identity, prioritized, allowCrossProfile = true, manualRequest = true)
    }

    override suspend fun sendPing(): Result<TvRemoteCommandResponse> =
        sendCommand(TvRemoteCommand.Ping)

    override suspend fun sendTestToast(message: String): Result<TvRemoteCommandResponse> =
        sendCommand(
            TvRemoteCommand.Toast(message = message.trim().take(TvRemoteProtocol.TOAST_MESSAGE_MAX_LENGTH)),
        )

    override suspend fun togglePlayPause(paused: Boolean?): Result<TvRemoteCommandResponse> =
        sendCommand(TvRemoteCommand.PlayPause(paused = paused))

    override suspend fun seekTo(positionMs: Long): Result<TvRemoteCommandResponse> =
        sendCommand(TvRemoteCommand.Seek(positionMs = positionMs.coerceAtLeast(0L)))

    override suspend fun seekBy(deltaMs: Long): Result<TvRemoteCommandResponse> =
        sendCommand(TvRemoteCommand.Seek(deltaMs = deltaMs))

    override suspend fun disableSubtitles(): Result<TvRemoteCommandResponse> =
        sendCommand(TvRemoteCommand.SelectSubtitle(source = TvRemoteSubtitleSource.OFF))

    override suspend fun selectSubtitle(option: TvRemoteSubtitleOption): Result<TvRemoteCommandResponse> =
        when (option.source) {
            TvRemoteSubtitleSource.INTERNAL -> sendCommand(
                TvRemoteCommand.SelectSubtitle(
                    source = TvRemoteSubtitleSource.INTERNAL,
                    trackIndex = option.trackIndex,
                ),
            )

            TvRemoteSubtitleSource.ADDON -> sendCommand(
                TvRemoteCommand.SelectSubtitle(
                    source = TvRemoteSubtitleSource.ADDON,
                    id = option.id,
                    url = option.url,
                ),
            )

            TvRemoteSubtitleSource.OFF,
            TvRemoteSubtitleSource.UNKNOWN,
            -> disableSubtitles()
        }

    override suspend fun adjustSubtitleOffset(deltaMs: Int): Result<TvRemoteCommandResponse> =
        sendCommand(TvRemoteCommand.SetSubtitleOffset(deltaMs = deltaMs))

    override suspend fun setSubtitleOffset(offsetMs: Int): Result<TvRemoteCommandResponse> =
        sendCommand(
            TvRemoteCommand.SetSubtitleOffset(
                offsetMs = offsetMs.coerceIn(
                    TvRemoteProtocol.SUBTITLE_OFFSET_MIN_MS,
                    TvRemoteProtocol.SUBTITLE_OFFSET_MAX_MS,
                ),
            ),
        )

    override suspend fun resetSubtitleOffset(): Result<TvRemoteCommandResponse> =
        sendCommand(TvRemoteCommand.SetSubtitleOffset(reset = true))

    override suspend fun castMedia(request: TvRemoteCastRequest): Result<TvRemoteCommandResponse> {
        val enrichedRequest = if (request.profileId == null) {
            request.copy(profileId = activeIdentity?.profileId)
        } else {
            request
        }
        return sendCommand(TvRemoteCommand.CastMedia(media = enrichedRequest))
    }

    override suspend fun activateProfile(profileId: Int?): Result<TvRemoteCommandResponse> {
        val targetId = profileId ?: activeIdentity?.profileId
        return sendCommand(TvRemoteCommand.ActivateProfile(profileId = targetId))
    }

    override suspend fun selectAudioTrack(trackIndex: Int): Result<TvRemoteCommandResponse> =
        sendCommand(TvRemoteCommand.SelectAudio(trackIndex = trackIndex))

    override suspend fun adjustAudioDelay(deltaMs: Int): Result<TvRemoteCommandResponse> =
        sendCommand(TvRemoteCommand.SetAudioDelay(deltaMs = deltaMs))

    override suspend fun resetAudioDelay(): Result<TvRemoteCommandResponse> =
        sendCommand(TvRemoteCommand.SetAudioDelay(reset = true))

    override suspend fun setAudioAmplification(db: Int): Result<TvRemoteCommandResponse> =
        sendCommand(
            TvRemoteCommand.SetAudioAmp(
                db = db.coerceIn(TvRemoteProtocol.AUDIO_AMP_MIN_DB, TvRemoteProtocol.AUDIO_AMP_MAX_DB),
            ),
        )

    override suspend fun setNightMode(mode: TvRemoteNightMode): Result<TvRemoteCommandResponse> =
        sendCommand(TvRemoteCommand.SetNightMode(mode = mode))

    override suspend fun setPlaybackSpeed(speed: Float): Result<TvRemoteCommandResponse> =
        sendCommand(
            TvRemoteCommand.SetPlaybackSpeed(
                speed = speed.coerceIn(TvRemoteProtocol.PLAYBACK_SPEED_MIN, TvRemoteProtocol.PLAYBACK_SPEED_MAX),
            ),
        )

    override suspend fun selectChapter(index: Int): Result<TvRemoteCommandResponse> =
        sendCommand(TvRemoteCommand.SelectChapter(index = index))

    override suspend fun skipChapter(forward: Boolean): Result<TvRemoteCommandResponse> =
        sendCommand(
            TvRemoteCommand.SelectChapter(
                skip = if (forward) {
                    TvRemoteChapterSkipDirection.NEXT
                } else {
                    TvRemoteChapterSkipDirection.PREVIOUS
                },
            ),
        )

    override suspend fun toggleAspectRatio(): Result<TvRemoteCommandResponse> =
        sendCommand(TvRemoteCommand.ToggleAspectRatio)

    override suspend fun switchEngine(): Result<TvRemoteCommandResponse> =
        sendCommand(TvRemoteCommand.SwitchEngine)

    override suspend fun toggleStreamInfo(): Result<TvRemoteCommandResponse> =
        sendCommand(TvRemoteCommand.ToggleStreamInfo)

    override suspend fun toggleStatsHud(): Result<TvRemoteCommandResponse> =
        sendCommand(TvRemoteCommand.ToggleStatsHud)

    override suspend fun skipIntro(): Result<TvRemoteCommandResponse> =
        sendCommand(TvRemoteCommand.SkipIntro)

    override suspend fun playNextEpisode(): Result<TvRemoteCommandResponse> =
        sendCommand(TvRemoteCommand.PlayNextEpisode)

    override suspend fun selectEpisode(videoId: String, season: Int, episode: Int): Result<TvRemoteCommandResponse> =
        sendCommand(
            TvRemoteCommand.SelectEpisode(
                videoId = videoId,
                season = season,
                episode = episode,
            ),
        )

    override suspend fun openTvPanel(panel: TvRemotePanel): Result<TvRemoteCommandResponse> =
        sendCommand(TvRemoteCommand.OpenTvPanel(panel = panel))

    override suspend fun refreshState(): Result<TvRemoteStateResponse> {
        val paired = _state.value.pairedDevice
            ?: return Result.failure(IllegalStateException("No paired TV connected"))
        val started = TimeSource.Monotonic.markNow()
        val result = transport.fetchState(paired.host, paired.port, paired.sessionToken)
        val rttMs = started.elapsedNow().inWholeMilliseconds
        return result.onSuccess { response ->
            val updatedState = response.state ?: paired.state
            val updatedDevice = response.tv
            _state.update { current ->
                val active = current.pairedDevice?.takeIf { it.sessionToken == paired.sessionToken }
                    ?: return@update current
                val nextName = updatedDevice?.deviceName?.ifBlank { active.deviceName } ?: active.deviceName
                val nextProfileId = updatedDevice?.profileId ?: active.profileId
                val nextProfileName = updatedDevice?.profileName?.ifBlank { active.profileName } ?: active.profileName
                val stateChanged = updatedState.copy(updatedAtMs = 0L) != active.state.copy(updatedAtMs = 0L)
                val metaChanged = nextName != active.deviceName ||
                    nextProfileId != active.profileId ||
                    nextProfileName != active.profileName
                if (!stateChanged && !metaChanged && !current.isConnectionStale && current.lastError == null) {
                    current
                } else {
                    current.copy(
                        pairedDevice = active.copy(
                            deviceName = nextName,
                            profileId = nextProfileId,
                            profileName = nextProfileName,
                            state = if (stateChanged) updatedState else active.state,
                            lastRttMs = rttMs,
                        ),
                        isConnectionStale = false,
                        lastError = null,
                    )
                }
            }
        }.onFailure { error ->
            _state.update { it.copy(isConnectionStale = true) }
            handleSessionFailure(paired.sessionToken, error)
        }
    }

    @OptIn(ExperimentalUuidApi::class)
    override suspend fun sendCommand(
        command: TvRemoteCommand,
    ): Result<TvRemoteCommandResponse> {
        val paired = _state.value.pairedDevice
            ?: return Result.failure(IllegalStateException("No paired TV connected"))
        val commandId = Uuid.random().toString()
        val started = TimeSource.Monotonic.markNow()
        val result = transport.sendCommand(
            host = paired.host,
            port = paired.port,
            sessionToken = paired.sessionToken,
            request = TvRemoteCommandRequest(
                commandId = commandId,
                command = command,
            ),
        )
        val rttMs = started.elapsedNow().inWholeMilliseconds

        return result.onSuccess { response ->
            val nextError = if (response.ok) null else (response.error ?: "Command rejected")
            val nextTvState = response.state
            _state.update { current ->
                val active = current.pairedDevice?.takeIf { it.sessionToken == paired.sessionToken }
                val stateChanged = active != null && nextTvState != null &&
                    nextTvState.copy(updatedAtMs = 0L) != active.state.copy(updatedAtMs = 0L)
                val updatedPaired = if (active != null && stateChanged && nextTvState != null) {
                    active.copy(state = nextTvState, lastRttMs = rttMs)
                } else {
                    current.pairedDevice
                }
                if (!stateChanged && !current.isConnectionStale && current.lastError == nextError) {
                    current
                } else {
                    current.copy(
                        pairedDevice = updatedPaired,
                        isConnectionStale = false,
                        lastError = nextError,
                    )
                }
            }
        }.onFailure { error ->
            _state.update { it.copy(isConnectionStale = true, lastError = error.message) }
            handleSessionFailure(paired.sessionToken, error)
        }
    }

    private fun onDiscoveredDevicesChanged(
        identity: RemoteSessionIdentity,
        devices: List<DiscoveredTvDevice>,
    ) {
        if (activeIdentity != identity) return

        val currentPaired = _state.value.pairedDevice
        val matchedCandidate = currentPaired?.let { paired ->
            devices.firstOrNull { candidate -> matchesPairedCandidate(paired, candidate) }
        }
        val pairedStillCompatible = when {
            currentPaired == null -> true
            matchedCandidate == null -> false
            currentPaired.authMode == TvRemoteAuthMode.LAN -> {
                val lanAllowed = matchedCandidate.lanPairingAllowed ||
                    (matchedCandidate.accountHash.isBlank() && matchedCandidate.deviceId.isBlank())
                val sameTvAccount = matchedCandidate.accountHash.equals(currentPaired.tvAccountHash, ignoreCase = true)
                val sameTvProfile = matchedCandidate.profileId == null ||
                    matchedCandidate.profileId == currentPaired.profileId
                lanAllowed && sameTvAccount && sameTvProfile
            }
            else -> {
                val accountMatches = identity.isSignedIn &&
                    (matchedCandidate.accountHash.isBlank() ||
                        matchedCandidate.accountHash.equals(identity.accountHash, ignoreCase = true))
                accountMatches &&
                    (
                        matchedCandidate.profileId == null ||
                            matchedCandidate.profileId == currentPaired.profileId ||
                            matchedCandidate.profileId == identity.profileId
                        )
            }
        }

        if (currentPaired != null && !pairedStillCompatible) {
            log.i { "Paired TV lost or switched user/profile: ${currentPaired.deviceName}" }
            clearPairedSessionLockedState(currentPaired.sessionToken)
        } else if (
            currentPaired != null &&
            matchedCandidate != null &&
            matchedCandidate.profileId != null &&
            matchedCandidate.profileId != currentPaired.profileId
        ) {
            _state.update { current ->
                val active = current.pairedDevice?.takeIf { it.sessionToken == currentPaired.sessionToken }
                    ?: return@update current
                current.copy(
                    pairedDevice = active.copy(
                        profileId = matchedCandidate.profileId,
                        profileName = matchedCandidate.profileName.ifBlank { active.profileName },
                    ),
                )
            }
        }

        _state.update { it.copy(discoveredDevices = devices) }

        if (_state.value.pairedDevice == null && devices.isNotEmpty() && identity.isSignedIn) {
            scheduleAutoPair(identity, devices)
        }
    }

    private fun scheduleAutoPair(
        identity: RemoteSessionIdentity,
        devices: List<DiscoveredTvDevice>,
        allowCrossProfile: Boolean = false,
        manualRequest: Boolean = false,
    ) {
        pairingAttemptJob?.cancel()
        pairingAttemptJob = scope.launch {
            pairMutex.withLock {
                if (activeIdentity != identity || _state.value.pairedDevice != null) return@withLock
                if (manualRequest) {
                    _state.update { it.copy(isSendingCommand = true, lastError = null) }
                }

                var failureMessage: String? = null
                for (candidate in devices) {
                    if (activeIdentity != identity) return@withLock
                    val resolved = enrichCandidateIfNeeded(candidate)
                    if (resolved == null) {
                        if (manualRequest && failureMessage == null) {
                            failureMessage = "Couldn't reach ${candidate.deviceName.ifBlank { candidate.host }}"
                        }
                        continue
                    }
                    if (!manualRequest && suppressedDeviceId != null && resolved.deviceId == suppressedDeviceId) continue
                    if (resolved.protocolVersion != TvRemoteProtocol.PROTOCOL_VERSION) {
                        if (manualRequest && failureMessage == null) {
                            failureMessage = "${resolved.deviceName.ifBlank { "TV" }} uses an incompatible remote protocol (v${resolved.protocolVersion}); update Nuvio on both devices"
                        }
                        continue
                    }
                    if (resolved.deviceId.isBlank()) continue

                    val sameAccount = identity.isSignedIn &&
                        resolved.accountHash.isNotBlank() &&
                        resolved.accountHash.equals(identity.accountHash, ignoreCase = true)

                    val authMode: TvRemoteAuthMode
                    val targetProfileId: Int
                    if (sameAccount) {
                        targetProfileId = resolved.profileId ?: identity.profileId ?: 1
                        if (!allowCrossProfile && targetProfileId != identity.profileId) continue
                        authMode = TvRemoteAuthMode.ACCOUNT
                    } else if (manualRequest && resolved.lanPairingAllowed) {
                        targetProfileId = resolved.profileId ?: 1
                        authMode = TvRemoteAuthMode.LAN
                    } else {
                        if (manualRequest && failureMessage == null) {
                            failureMessage = if (!resolved.isSignedIn) {
                                "${resolved.deviceName.ifBlank { "TV" }} is not signed in and does not allow guest LAN casting"
                            } else {
                                "${resolved.deviceName.ifBlank { "TV" }} is signed into a different Nuvio account"
                            }
                        }
                        continue
                    }

                    val pairResult = attemptPair(identity, resolved, targetProfileId, authMode)
                    val paired = pairResult.getOrNull()
                    if (paired != null) {
                        if (manualRequest) {
                            _state.update { it.copy(isSendingCommand = false) }
                        }
                        onPaired(identity, paired)
                        return@withLock
                    } else if (manualRequest && failureMessage == null) {
                        val errCode = (pairResult.exceptionOrNull() as? TvRemoteHttpException)?.errorCode
                        failureMessage = when (errCode) {
                            TvRemoteProtocol.ERROR_UNSUPPORTED_PROTOCOL ->
                                "Update Nuvio Mobile and ${resolved.deviceName.ifBlank { "TV" }} to compatible versions"
                            TvRemoteProtocol.ERROR_LAN_PAIRING_DISABLED ->
                                "${resolved.deviceName.ifBlank { "TV" }} has guest LAN casting disabled"
                            else -> "Failed to link with ${resolved.deviceName.ifBlank { "TV" }}"
                        }
                    }
                }

                if (manualRequest) {
                    _state.update {
                        it.copy(
                            isSendingCommand = false,
                            lastError = failureMessage ?: "Couldn't link to TV",
                        )
                    }
                }
            }
        }
    }

    private suspend fun enrichCandidateIfNeeded(candidate: DiscoveredTvDevice): DiscoveredTvDevice? {
        if (candidate.deviceId.isNotBlank() &&
            (candidate.accountHash.isNotBlank() || candidate.lanPairingAllowed) &&
            candidate.profileId != null
        ) {
            return candidate
        }
        val info = transport.fetchInfo(candidate.host, candidate.port).getOrNull() ?: return null
        return candidate.copy(
            protocolVersion = info.protocolVersion,
            deviceId = info.deviceId,
            deviceName = info.deviceName.ifBlank { candidate.deviceName },
            accountHash = info.accountHash,
            profileId = info.profileId,
            profileName = info.profileName,
            appVersion = info.appVersion,
            isSignedIn = info.isSignedIn,
            lanPairingAllowed = info.lanPairingAllowed,
        )
    }

    private suspend fun attemptPair(
        identity: RemoteSessionIdentity,
        candidate: DiscoveredTvDevice,
        targetProfileId: Int = identity.profileId ?: 1,
        authMode: TvRemoteAuthMode = TvRemoteAuthMode.ACCOUNT,
    ): Result<PairedTvDevice> {
        val clientId = identityProvider.currentClientId()
        val metadata = identityProvider.currentClientMetadata()
        val nonce = if (authMode == TvRemoteAuthMode.ACCOUNT) nonceGenerator() else ""
        val proof = if (authMode == TvRemoteAuthMode.ACCOUNT) {
            val signedInUserId = identity.userId
                ?: return Result.failure(IllegalStateException("account_required"))
            TvRemoteProtocol.pairingProof(
                userId = signedInUserId,
                profileId = targetProfileId,
                tvDeviceId = candidate.deviceId,
                clientId = clientId,
                nonce = nonce,
            )
        } else {
            ""
        }

        val started = TimeSource.Monotonic.markNow()
        val responseResult = transport.pair(
            host = candidate.host,
            port = candidate.port,
            request = TvRemotePairRequest(
                protocolVersion = TvRemoteProtocol.PROTOCOL_VERSION,
                clientId = clientId,
                clientName = metadata.deviceName,
                platform = metadata.platform,
                profileId = targetProfileId,
                nonce = nonce,
                proof = proof,
                authMode = authMode,
            ),
        )
        val response = responseResult.getOrElse { error ->
            log.d { "Pair skipped/failed for ${candidate.deviceName}: ${error.message}" }
            return Result.failure(error)
        }
        val rttMs = started.elapsedNow().inWholeMilliseconds

        val token = response.sessionToken?.takeIf { response.ok && it.isNotBlank() }
            ?: return Result.failure(IllegalStateException(response.error ?: "invalid_pair_response"))
        val tv = response.tv
        val resolvedMode = if (response.authMode == TvRemoteAuthMode.UNKNOWN) authMode else response.authMode
        val resolvedAccountHash = tv?.accountHash ?: candidate.accountHash
        val resolvedSignedIn = tv?.isSignedIn ?: (candidate.isSignedIn || resolvedAccountHash.isNotBlank())
        return Result.success(
            PairedTvDevice(
                serviceName = candidate.serviceName,
                deviceId = tv?.deviceId?.ifBlank { candidate.deviceId } ?: candidate.deviceId,
                deviceName = tv?.deviceName?.ifBlank { candidate.deviceName } ?: candidate.deviceName,
                host = candidate.host,
                port = candidate.port,
                profileId = tv?.profileId ?: targetProfileId,
                profileName = tv?.profileName ?: candidate.profileName,
                appVersion = tv?.appVersion ?: candidate.appVersion,
                sessionToken = token,
                state = response.state ?: TvRemotePlaybackState(),
                lastRttMs = rttMs,
                authMode = resolvedMode,
                tvIsSignedIn = resolvedSignedIn,
                tvAccountHash = resolvedAccountHash,
            ),
        )
    }

    private fun onPaired(identity: RemoteSessionIdentity, paired: PairedTvDevice) {
        if (activeIdentity != identity) return
        log.i { "Auto-paired with NuvioTV name=${paired.deviceName} host=${paired.host}:${paired.port} profile=${paired.profileId}" }
        _state.update {
            it.copy(
                pairedDevice = paired,
                isConnectionStale = false,
                lastCommandSummary = "Connected to ${paired.deviceName} (${paired.lastRttMs ?: 0}ms)",
                lastError = null,
            )
        }
        startKeepalive(identity, paired)
    }

    private fun restartKeepaliveIfPaired() {
        val identity = activeIdentity ?: return
        val paired = _state.value.pairedDevice ?: return
        startKeepalive(identity, paired)
    }

    private fun startKeepalive(identity: RemoteSessionIdentity, paired: PairedTvDevice) {
        keepaliveJob?.cancel()
        keepaliveJob = scope.launch {
            var consecutiveFailures = 0
            while (currentCoroutineContext().isActive && activeIdentity == identity) {
                val intervalMs = if (_state.value.isSheetOpen) activePollingIntervalMs else keepaliveIntervalMs
                delay(intervalMs)
                val current = _state.value.pairedDevice ?: break
                if (current.sessionToken != paired.sessionToken) break

                val started = TimeSource.Monotonic.markNow()
                val result = transport.fetchState(current.host, current.port, current.sessionToken)
                val rttMs = started.elapsedNow().inWholeMilliseconds
                result.onSuccess { response ->
                    consecutiveFailures = 0
                    val nextState = response.state ?: current.state
                    val updatedDevice = response.tv
                    _state.update { state ->
                        val active = state.pairedDevice?.takeIf { it.sessionToken == current.sessionToken }
                            ?: return@update state
                        val nextProfileId = updatedDevice?.profileId ?: active.profileId
                        val nextProfileName = updatedDevice?.profileName?.ifBlank { active.profileName } ?: active.profileName
                        val metaChanged = nextProfileId != active.profileId || nextProfileName != active.profileName
                        val stateChanged = nextState.copy(updatedAtMs = 0L) != active.state.copy(updatedAtMs = 0L)
                        if (!stateChanged && !metaChanged && !state.isConnectionStale) {
                            state
                        } else {
                            state.copy(
                                pairedDevice = if (stateChanged || metaChanged) {
                                    active.copy(
                                        profileId = nextProfileId,
                                        profileName = nextProfileName,
                                        state = if (stateChanged) nextState else active.state,
                                        lastRttMs = rttMs,
                                    )
                                } else {
                                    active
                                },
                                isConnectionStale = false,
                            )
                        }
                    }
                }.onFailure { error ->
                    val status = (error as? TvRemoteHttpException)?.statusCode
                    if (status == 401 || status == 403) {
                        log.i { "TV remote session invalidated by TV (HTTP $status)" }
                        clearPairedSessionLockedState(current.sessionToken)
                        return@launch
                    }
                    consecutiveFailures += 1
                    _state.update { it.copy(isConnectionStale = true) }
                    if (consecutiveFailures >= MAX_KEEPALIVE_FAILURES) {
                        log.i { "TV remote keepalive lost after $consecutiveFailures failures" }
                        clearPairedSessionLockedState(current.sessionToken)
                        return@launch
                    }
                }
            }
        }
    }

    private fun handleSessionFailure(sessionToken: String, error: Throwable) {
        val status = (error as? TvRemoteHttpException)?.statusCode
        if (status == 401 || status == 403) {
            clearPairedSessionLockedState(sessionToken)
            val identity = activeIdentity
            if (identity != null && identity.isSignedIn) {
                scheduleAutoPair(identity, _state.value.discoveredDevices)
            }
        }
    }

    private fun clearPairedSessionLockedState(expectedToken: String) {
        keepaliveJob?.cancel()
        keepaliveJob = null
        _state.update { current ->
            if (current.pairedDevice?.sessionToken == expectedToken) {
                current.copy(pairedDevice = null, isSheetOpen = false)
            } else {
                current
            }
        }
    }

    private fun stopInternal(unpairCurrent: Boolean, preserveRoutePref: Boolean) {
        val previousPaired = _state.value.pairedDevice
        activeIdentity = null
        suppressedDeviceId = null
        discoveryJob?.cancel()
        discoveryJob = null
        keepaliveJob?.cancel()
        keepaliveJob = null
        pairingAttemptJob?.cancel()
        pairingAttemptJob = null
        _state.value = TvRemoteConnectionState(routePlaybackToTv = preserveRoutePref)

        if (unpairCurrent && previousPaired != null) {
            scope.launch {
                transport.unpair(previousPaired.host, previousPaired.port, previousPaired.sessionToken)
            }
        }
    }

    private fun matchesPairedCandidate(paired: PairedTvDevice, candidate: DiscoveredTvDevice): Boolean {
        if (candidate.deviceId.isNotBlank() && paired.deviceId.isNotBlank()) {
            return candidate.deviceId == paired.deviceId
        }
        return candidate.serviceName == paired.serviceName
    }

    companion object {
        private const val KEEPALIVE_INTERVAL_MS = 2_500L
        private const val ACTIVE_POLLING_INTERVAL_MS = 1_000L
        private const val MAX_KEEPALIVE_FAILURES = 2
        private const val HEX_CHARS = "0123456789abcdef"

        private fun defaultNonceHex(): String = buildString(16) {
            repeat(16) {
                append(HEX_CHARS[Random.nextInt(HEX_CHARS.length)])
            }
        }
    }
}

object TvRemoteRepository : TvRemoteSessionController {
    private val defaultController: TvRemoteSessionController = TvRemoteController(
        discoverySource = TvRemoteDiscovery,
        transport = HttpTvRemoteTransport,
        identityProvider = DefaultTvRemoteClientIdentityProvider,
    )

    private var activeController: TvRemoteSessionController = defaultController

    fun overrideController(controller: TvRemoteSessionController) {
        activeController = controller
    }

    fun resetController() {
        activeController = defaultController
    }

    override val state: StateFlow<TvRemoteConnectionState>
        get() = activeController.state

    override fun start(userId: String?, profileId: Int?) = activeController.start(userId, profileId)

    override fun stop() = activeController.stop()

    override fun setRoutePlaybackToTv(enabled: Boolean) = activeController.setRoutePlaybackToTv(enabled)

    override fun openSheet() = activeController.openSheet()

    override fun closeSheet() = activeController.closeSheet()

    override fun disconnect() = activeController.disconnect()

    override fun reconnectNow() = activeController.reconnectNow()

    override fun connectToDevice(device: DiscoveredTvDevice) = activeController.connectToDevice(device)

    override suspend fun sendPing(): Result<TvRemoteCommandResponse> = activeController.sendPing()

    override suspend fun sendTestToast(message: String): Result<TvRemoteCommandResponse> =
        activeController.sendTestToast(message)

    override suspend fun togglePlayPause(paused: Boolean?): Result<TvRemoteCommandResponse> =
        activeController.togglePlayPause(paused)

    override suspend fun seekTo(positionMs: Long): Result<TvRemoteCommandResponse> =
        activeController.seekTo(positionMs)

    override suspend fun seekBy(deltaMs: Long): Result<TvRemoteCommandResponse> =
        activeController.seekBy(deltaMs)

    override suspend fun disableSubtitles(): Result<TvRemoteCommandResponse> =
        activeController.disableSubtitles()

    override suspend fun selectSubtitle(option: TvRemoteSubtitleOption): Result<TvRemoteCommandResponse> =
        activeController.selectSubtitle(option)

    override suspend fun adjustSubtitleOffset(deltaMs: Int): Result<TvRemoteCommandResponse> =
        activeController.adjustSubtitleOffset(deltaMs)

    override suspend fun setSubtitleOffset(offsetMs: Int): Result<TvRemoteCommandResponse> =
        activeController.setSubtitleOffset(offsetMs)

    override suspend fun resetSubtitleOffset(): Result<TvRemoteCommandResponse> =
        activeController.resetSubtitleOffset()

    override suspend fun castMedia(request: TvRemoteCastRequest): Result<TvRemoteCommandResponse> =
        activeController.castMedia(request)

    override suspend fun activateProfile(profileId: Int?): Result<TvRemoteCommandResponse> =
        activeController.activateProfile(profileId)

    override suspend fun selectAudioTrack(trackIndex: Int): Result<TvRemoteCommandResponse> =
        activeController.selectAudioTrack(trackIndex)

    override suspend fun adjustAudioDelay(deltaMs: Int): Result<TvRemoteCommandResponse> =
        activeController.adjustAudioDelay(deltaMs)

    override suspend fun resetAudioDelay(): Result<TvRemoteCommandResponse> =
        activeController.resetAudioDelay()

    override suspend fun setAudioAmplification(db: Int): Result<TvRemoteCommandResponse> =
        activeController.setAudioAmplification(db)

    override suspend fun setNightMode(mode: TvRemoteNightMode): Result<TvRemoteCommandResponse> =
        activeController.setNightMode(mode)

    override suspend fun setPlaybackSpeed(speed: Float): Result<TvRemoteCommandResponse> =
        activeController.setPlaybackSpeed(speed)

    override suspend fun selectChapter(index: Int): Result<TvRemoteCommandResponse> =
        activeController.selectChapter(index)

    override suspend fun skipChapter(forward: Boolean): Result<TvRemoteCommandResponse> =
        activeController.skipChapter(forward)

    override suspend fun toggleAspectRatio(): Result<TvRemoteCommandResponse> =
        activeController.toggleAspectRatio()

    override suspend fun switchEngine(): Result<TvRemoteCommandResponse> =
        activeController.switchEngine()

    override suspend fun toggleStreamInfo(): Result<TvRemoteCommandResponse> =
        activeController.toggleStreamInfo()

    override suspend fun toggleStatsHud(): Result<TvRemoteCommandResponse> =
        activeController.toggleStatsHud()

    override suspend fun skipIntro(): Result<TvRemoteCommandResponse> =
        activeController.skipIntro()

    override suspend fun playNextEpisode(): Result<TvRemoteCommandResponse> =
        activeController.playNextEpisode()

    override suspend fun selectEpisode(videoId: String, season: Int, episode: Int): Result<TvRemoteCommandResponse> =
        activeController.selectEpisode(videoId, season, episode)

    override suspend fun openTvPanel(panel: TvRemotePanel): Result<TvRemoteCommandResponse> =
        activeController.openTvPanel(panel)

    override suspend fun refreshState(): Result<TvRemoteStateResponse> = activeController.refreshState()

    override suspend fun sendCommand(command: TvRemoteCommand): Result<TvRemoteCommandResponse> =
        activeController.sendCommand(command)
}
