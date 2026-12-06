package com.nuvio.app.features.remote

import com.nuvio.app.core.auth.DeviceClientMetadata
import com.nuvio.app.features.player.PlayerLaunch
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TvRemoteRepositoryTest {

    @Test
    fun protocolHashesMatchNuvioTvGoldenVectors() {
        val userId = "user-1234-abcd"
        val profileId = 2
        val tvId = "nuvio-tv-abcdef123456"
        val clientId = "nuvio-mobile-9876543210fedcba"
        val nonce = "0011223344556677"

        assertEquals("0bba3ffff514b0dd", TvRemoteProtocol.accountHash(userId))
        assertEquals(
            "59d8cc7e8b1dae5c70acfdfa1c94c5cd2609cf9ad3d324b444583f220c4951cf",
            TvRemoteProtocol.pairingProof(
                userId = userId,
                profileId = profileId,
                tvDeviceId = tvId,
                clientId = clientId,
                nonce = nonce,
            ),
        )
        assertEquals("http://192.168.1.42:41820", TvRemoteProtocol.baseUrl("192.168.1.42", 41820))
        assertEquals("http://[fe80::1]:41820", TvRemoteProtocol.baseUrl("fe80::1", 41820))
    }

    @Test
    fun contractEveryCommandVariantFallbackEnumAndUnknownDiscriminatorRoundTrips() {
        val allVariants: List<Pair<String, TvRemoteCommand>> = listOf(
            "ping" to TvRemoteCommand.Ping,
            "toast" to TvRemoteCommand.Toast(message = "Hello TV"),
            "play_pause" to TvRemoteCommand.PlayPause(paused = false),
            "seek" to TvRemoteCommand.Seek(positionMs = 45_000L),
            "select_subtitle" to TvRemoteCommand.SelectSubtitle(
                source = TvRemoteSubtitleSource.INTERNAL,
                trackIndex = 2,
            ),
            "set_subtitle_offset" to TvRemoteCommand.SetSubtitleOffset(deltaMs = -250),
            "cast_media" to TvRemoteCommand.CastMedia(
                media = TvRemoteCastRequest(
                    contentId = "tt0903747",
                    contentType = "series",
                    videoId = "tt0903747:1:1",
                    title = "Breaking Bad",
                    season = 1,
                    episode = 1,
                    streamUrl = "https://cdn.test/bb.mkv",
                    profileId = 2,
                ),
            ),
            "select_audio" to TvRemoteCommand.SelectAudio(trackIndex = 1),
            "set_audio_delay" to TvRemoteCommand.SetAudioDelay(delayMs = -100),
            "set_audio_amp" to TvRemoteCommand.SetAudioAmp(db = 6),
            "set_night_mode" to TvRemoteCommand.SetNightMode(mode = TvRemoteNightMode.STRONG),
            "set_playback_speed" to TvRemoteCommand.SetPlaybackSpeed(speed = 1.5f),
            "select_chapter" to TvRemoteCommand.SelectChapter(skip = TvRemoteChapterSkipDirection.PREVIOUS),
            "toggle_aspect_ratio" to TvRemoteCommand.ToggleAspectRatio,
            "switch_engine" to TvRemoteCommand.SwitchEngine,
            "toggle_stream_info" to TvRemoteCommand.ToggleStreamInfo,
            "toggle_stats_hud" to TvRemoteCommand.ToggleStatsHud,
            "skip_intro" to TvRemoteCommand.SkipIntro,
            "play_next_episode" to TvRemoteCommand.PlayNextEpisode,
            "select_episode" to TvRemoteCommand.SelectEpisode(videoId = "tt0903747:1:2", season = 1, episode = 2),
            "open_tv_panel" to TvRemoteCommand.OpenTvPanel(panel = TvRemotePanel.PARTY),
            "activate_profile" to TvRemoteCommand.ActivateProfile(profileId = 2),
        )

        for ((expectedType, command) in allVariants) {
            assertEquals(expectedType, command.wireType)
            val req = TvRemoteCommandRequest(commandId = "id-$expectedType", command = command)
            val encoded = TvRemoteProtocol.json.encodeToString(TvRemoteCommandRequest.serializer(), req)
            val tree = TvRemoteProtocol.json.parseToJsonElement(encoded).jsonObject
            assertEquals(expectedType, tree["command"]?.jsonObject?.get("type")?.jsonPrimitive?.content)
            val decoded = TvRemoteProtocol.json.decodeFromString(TvRemoteCommandRequest.serializer(), encoded)
            assertEquals(req, decoded)
        }

        // Unknown command discriminator decodes to TvRemoteCommand.Unknown without throwing
        val decodedUnknown = TvRemoteProtocol.json.decodeFromString(
            TvRemoteCommandRequest.serializer(),
            """{"commandId":"u1","command":{"type":"set_spatial_audio","level":9}}""",
        )
        assertEquals(TvRemoteCommand.Unknown("set_spatial_audio"), decodedUnknown.command)

        // Unknown enum values decode safely to UNKNOWN across all fallback-safe enums
        val decodedState = TvRemoteProtocol.json.decodeFromString(
            TvRemotePlaybackState.serializer(),
            """{"screen":"vr_mode","nightMode":"cinema_max","subtitles":[{"id":"1","source":"live_asr","label":"ASR"}]}""",
        )
        assertEquals(TvRemoteScreen.UNKNOWN, decodedState.screen)
        assertEquals(TvRemoteNightMode.UNKNOWN, decodedState.nightMode)
        assertEquals(TvRemoteSubtitleSource.UNKNOWN, decodedState.subtitles.single().source)

        val decodedPanel = TvRemoteProtocol.json.decodeFromString(
            TvRemoteCommandRequest.serializer(),
            """{"commandId":"p1","command":{"type":"open_tv_panel","panel":"eq_v2"}}""",
        )
        assertEquals(TvRemoteCommand.OpenTvPanel(TvRemotePanel.UNKNOWN), decodedPanel.command)

        val decodedChapter = TvRemoteProtocol.json.decodeFromString(
            TvRemoteCommandRequest.serializer(),
            """{"commandId":"ch1","command":{"type":"select_chapter","skip":"shuffle"}}""",
        )
        assertEquals(TvRemoteCommand.SelectChapter(skip = TvRemoteChapterSkipDirection.UNKNOWN), decodedChapter.command)
    }

    @Test
    fun multipleAvailableTvsFilterMismatchedSkipUnreachableAndFallbackToHealthyMatch() = runTest {
        val userId = "user-1234-abcd"
        val discoveryFlow = MutableStateFlow<List<DiscoveredTvDevice>>(emptyList())
        val transport = MultiTvFakeTransport(
            tvs = mapOf(
                "192.168.1.10" to FakeTvNode("tv-neighbor", "Neighbor TV", "other-user", profileId = 2),
                "192.168.1.11" to FakeTvNode("tv-kids", "Kids Room TV", userId, profileId = 3, profileName = "Kids"),
                "192.168.1.12" to FakeTvNode("tv-down", "Unreachable TV", userId, profileId = 2, unreachable = true),
                "192.168.1.13" to FakeTvNode("tv-living", "Living Room TV", userId, profileId = 2, profileName = "Ofek"),
            ),
        )
        val controller = createController(discoveryFlow, transport)
        controller.start(userId = userId, profileId = 2)
        runCurrent()

        discoveryFlow.value = listOf(
            discovered("NuvioTV-neigh", "192.168.1.10", "tv-neighbor", "Neighbor TV", "other-user", 2),
            discovered("NuvioTV-kids", "192.168.1.11", "tv-kids", "Kids Room TV", userId, 3, "Kids"),
            discovered("NuvioTV-down", "192.168.1.12", "tv-down", "Unreachable TV", userId, 2, "Ofek"),
            DiscoveredTvDevice(serviceName = "NuvioTV-living", host = "192.168.1.13", port = 41820),
        )
        runCurrent()

        val paired = controller.state.value.pairedDevice
        assertNotNull(paired)
        assertEquals("tv-living", paired.deviceId)
        assertEquals("Living Room TV", paired.deviceName)
        assertEquals("192.168.1.13", paired.host)
        assertEquals(0, transport.node("192.168.1.10").pairAttempts)
        assertEquals(0, transport.node("192.168.1.11").pairAttempts)
        assertEquals(1, transport.node("192.168.1.12").pairAttempts)
        assertEquals(1, transport.node("192.168.1.13").pairAttempts)
        assertEquals(1, transport.node("192.168.1.13").infoRequests)

        controller.stop()
    }

    @Test
    fun multipleMatchingTvsSupportDisconnectSuppressionManualSwitchCrossProfileAndFailover() = runTest {
        val userId = "user-multi"
        val discoveryFlow = MutableStateFlow<List<DiscoveredTvDevice>>(emptyList())
        val transport = MultiTvFakeTransport(
            tvs = mapOf(
                "192.168.1.20" to FakeTvNode("tv-living", "Living Room TV", userId, profileId = 1, profileName = "Ofek"),
                "192.168.1.21" to FakeTvNode("tv-bedroom", "Bedroom TV", userId, profileId = 1, profileName = "Ofek"),
                "192.168.1.22" to FakeTvNode("tv-den", "Den TV", userId, profileId = 2, profileName = "Guest"),
                "192.168.1.23" to FakeTvNode("tv-other", "Other Account TV", "different-user", profileId = 1),
            ),
        )
        val living = discovered("NuvioTV-living", "192.168.1.20", "tv-living", "Living Room TV", userId, 1, "Ofek")
        val bedroom = discovered("NuvioTV-bedroom", "192.168.1.21", "tv-bedroom", "Bedroom TV", userId, 1, "Ofek")
        val den = discovered("NuvioTV-den", "192.168.1.22", "tv-den", "Den TV", userId, 2, "Guest")
        val other = discovered("NuvioTV-other", "192.168.1.23", "tv-other", "Other Account TV", "different-user", 1)

        val controller = createController(discoveryFlow, transport)
        controller.start(userId = userId, profileId = 1)
        discoveryFlow.value = listOf(living, bedroom, den, other)
        runCurrent()

        assertEquals("tv-living", controller.state.value.pairedDevice?.deviceId)

        controller.disconnect()
        runCurrent()
        assertNull(controller.state.value.pairedDevice)
        assertEquals(1, transport.node("192.168.1.20").unpairCount)

        controller.connectToDevice(bedroom)
        runCurrent()
        assertEquals("tv-bedroom", controller.state.value.pairedDevice?.deviceId)

        controller.disconnect()
        runCurrent()
        controller.connectToDevice(den)
        runCurrent()
        assertEquals("tv-den", controller.state.value.pairedDevice?.deviceId)
        assertEquals(2, controller.state.value.pairedDevice?.profileId)

        controller.disconnect()
        runCurrent()
        discoveryFlow.value = listOf(other)
        runCurrent()
        controller.connectToDevice(other)
        runCurrent()
        assertNull(controller.state.value.pairedDevice)
        assertTrue(controller.state.value.lastError?.contains("different Nuvio account") == true)

        discoveryFlow.value = listOf(living, bedroom)
        runCurrent()
        assertEquals("tv-living", controller.state.value.pairedDevice?.deviceId)

        discoveryFlow.value = listOf(bedroom)
        runCurrent()
        assertEquals("tv-bedroom", controller.state.value.pairedDevice?.deviceId)

        controller.stop()
    }

    @Test
    fun keepaliveHandlesTransientFailureRecoveryConsecutiveFailureDropAnd401RePair() = runTest {
        val userId = "user-keepalive"
        val discoveryFlow = MutableStateFlow<List<DiscoveredTvDevice>>(emptyList())
        val node = FakeTvNode("tv-1", "Living Room TV", userId, profileId = 1, profileName = "Ofek")
        val transport = MultiTvFakeTransport(tvs = mapOf("192.168.1.50" to node))
        val tv = discovered("NuvioTV-1", "192.168.1.50", "tv-1", "Living Room TV", userId, 1, "Ofek")

        val controller = createController(
            discoveryFlow = discoveryFlow,
            transport = transport,
            keepaliveIntervalMs = 2_000L,
            activePollingIntervalMs = 500L,
        )
        controller.start(userId = userId, profileId = 1)
        discoveryFlow.value = listOf(tv)
        runCurrent()
        assertTrue(controller.state.value.isConnected)

        node.failNextStateRequests = 1
        advanceTimeBy(2_050L)
        runCurrent()
        assertTrue(controller.state.value.isConnected)
        assertTrue(controller.state.value.isConnectionStale)

        advanceTimeBy(2_050L)
        runCurrent()
        assertTrue(controller.state.value.isConnected)
        assertFalse(controller.state.value.isConnectionStale)

        val refreshesBeforeOpen = node.stateRequests
        controller.openSheet()
        runCurrent()
        assertTrue(node.stateRequests > refreshesBeforeOpen)
        advanceTimeBy(550L)
        runCurrent()
        assertTrue(node.stateRequests >= refreshesBeforeOpen + 2)

        node.failNextStateRequests = 5
        advanceTimeBy(550L)
        runCurrent()
        assertTrue(controller.state.value.isConnected)
        assertTrue(controller.state.value.isConnectionStale)
        advanceTimeBy(550L)
        runCurrent()
        assertFalse(controller.state.value.isConnected)
        assertFalse(controller.state.value.isSheetOpen)

        node.failNextStateRequests = 0
        controller.reconnectNow()
        runCurrent()
        assertTrue(controller.state.value.isConnected)
        val tokenBefore401 = controller.state.value.pairedDevice?.sessionToken

        node.rejectNextCommandWith401 = true
        val pingFail = controller.sendPing()
        runCurrent()
        assertTrue(pingFail.isFailure)
        assertTrue(controller.state.value.isConnected)
        assertTrue(controller.state.value.pairedDevice?.sessionToken != tokenBefore401)

        controller.stop()
    }

    @Test
    fun typedCommandBuildersClampBoundsEnrichProfileAndCoverAllActions() = runTest {
        val userId = "user-cmd"
        val discoveryFlow = MutableStateFlow<List<DiscoveredTvDevice>>(emptyList())
        val node = FakeTvNode("tv-1", "Living Room TV", userId, profileId = 4, profileName = "Main")
        val transport = MultiTvFakeTransport(tvs = mapOf("192.168.1.60" to node))
        val controller = createController(discoveryFlow, transport)

        // Sending command while unpaired fails without hitting transport
        assertTrue(controller.sendPing().isFailure)
        assertTrue(node.recordedCommands.isEmpty())

        controller.start(userId = userId, profileId = 4)
        discoveryFlow.value = listOf(discovered("NuvioTV-1", "192.168.1.60", "tv-1", "Living Room TV", userId, 4, "Main"))
        runCurrent()

        controller.sendPing()
        controller.sendTestToast("  Hello  ")
        controller.togglePlayPause(paused = true)
        controller.seekTo(-5000L)
        controller.seekBy(10_000L)
        controller.disableSubtitles()
        controller.selectSubtitle(
            TvRemoteSubtitleOption("internal:1", TvRemoteSubtitleSource.INTERNAL, "English", trackIndex = 1),
        )
        controller.selectSubtitle(
            TvRemoteSubtitleOption("addon:1", TvRemoteSubtitleSource.ADDON, "Hebrew", url = "https://subs/he.srt"),
        )
        controller.adjustSubtitleOffset(250)
        controller.setSubtitleOffset(999_999)
        controller.setSubtitleOffset(-999_999)
        controller.resetSubtitleOffset()
        controller.selectAudioTrack(2)
        controller.adjustAudioDelay(-100)
        controller.resetAudioDelay()
        controller.setAudioAmplification(40)
        controller.setAudioAmplification(-5)
        controller.setNightMode(TvRemoteNightMode.MEDIUM)
        controller.setPlaybackSpeed(9.0f)
        controller.setPlaybackSpeed(0.05f)
        controller.selectChapter(3)
        controller.skipChapter(forward = true)
        controller.skipChapter(forward = false)
        controller.toggleAspectRatio()
        controller.switchEngine()
        controller.toggleStreamInfo()
        controller.toggleStatsHud()
        controller.skipIntro()
        controller.playNextEpisode()
        controller.selectEpisode("tt1:1:2", 1, 2)
        controller.openTvPanel(TvRemotePanel.SOURCES)
        controller.activateProfile(null)
        controller.castMedia(
            TvRemoteCastRequest(
                contentId = "tt1",
                contentType = "movie",
                videoId = "tt1",
                title = "Arrival",
                profileId = null,
            ),
        )
        runCurrent()

        val cmds = node.recordedCommands.map { it.command }
        assertTrue(TvRemoteCommand.Ping in cmds)
        assertTrue(TvRemoteCommand.Toast("Hello") in cmds)
        assertTrue(TvRemoteCommand.PlayPause(paused = true) in cmds)
        assertTrue(TvRemoteCommand.Seek(positionMs = 0L) in cmds)
        assertTrue(TvRemoteCommand.Seek(deltaMs = 10_000L) in cmds)
        assertTrue(TvRemoteCommand.SelectSubtitle(source = TvRemoteSubtitleSource.OFF) in cmds)
        assertTrue(TvRemoteCommand.SelectSubtitle(source = TvRemoteSubtitleSource.INTERNAL, trackIndex = 1) in cmds)
        assertTrue(TvRemoteCommand.SelectSubtitle(source = TvRemoteSubtitleSource.ADDON, id = "addon:1", url = "https://subs/he.srt") in cmds)
        assertTrue(TvRemoteCommand.SetSubtitleOffset(deltaMs = 250) in cmds)
        assertTrue(TvRemoteCommand.SetSubtitleOffset(offsetMs = TvRemoteProtocol.SUBTITLE_OFFSET_MAX_MS) in cmds)
        assertTrue(TvRemoteCommand.SetSubtitleOffset(offsetMs = TvRemoteProtocol.SUBTITLE_OFFSET_MIN_MS) in cmds)
        assertTrue(TvRemoteCommand.SetSubtitleOffset(reset = true) in cmds)
        assertTrue(TvRemoteCommand.SelectAudio(trackIndex = 2) in cmds)
        assertTrue(TvRemoteCommand.SetAudioDelay(deltaMs = -100) in cmds)
        assertTrue(TvRemoteCommand.SetAudioDelay(reset = true) in cmds)
        assertTrue(TvRemoteCommand.SetAudioAmp(db = TvRemoteProtocol.AUDIO_AMP_MAX_DB) in cmds)
        assertTrue(TvRemoteCommand.SetAudioAmp(db = TvRemoteProtocol.AUDIO_AMP_MIN_DB) in cmds)
        assertTrue(TvRemoteCommand.SetNightMode(mode = TvRemoteNightMode.MEDIUM) in cmds)
        assertTrue(TvRemoteCommand.SetPlaybackSpeed(speed = TvRemoteProtocol.PLAYBACK_SPEED_MAX) in cmds)
        assertTrue(TvRemoteCommand.SetPlaybackSpeed(speed = TvRemoteProtocol.PLAYBACK_SPEED_MIN) in cmds)
        assertTrue(TvRemoteCommand.SelectChapter(index = 3) in cmds)
        assertTrue(TvRemoteCommand.SelectChapter(skip = TvRemoteChapterSkipDirection.NEXT) in cmds)
        assertTrue(TvRemoteCommand.SelectChapter(skip = TvRemoteChapterSkipDirection.PREVIOUS) in cmds)
        assertTrue(TvRemoteCommand.ToggleAspectRatio in cmds)
        assertTrue(TvRemoteCommand.SwitchEngine in cmds)
        assertTrue(TvRemoteCommand.ToggleStreamInfo in cmds)
        assertTrue(TvRemoteCommand.ToggleStatsHud in cmds)
        assertTrue(TvRemoteCommand.SkipIntro in cmds)
        assertTrue(TvRemoteCommand.PlayNextEpisode in cmds)
        assertTrue(TvRemoteCommand.SelectEpisode(videoId = "tt1:1:2", season = 1, episode = 2) in cmds)
        assertTrue(TvRemoteCommand.OpenTvPanel(panel = TvRemotePanel.SOURCES) in cmds)
        assertTrue(TvRemoteCommand.ActivateProfile(profileId = 4) in cmds)
        val castCmd = cmds.filterIsInstance<TvRemoteCommand.CastMedia>().single()
        assertEquals(4, castCmd.media?.profileId)

        // Rejected command (ok=false) surfaces error while keeping paired session intact
        node.nextCommandError = TvRemoteProtocol.ERROR_NO_ACTIVE_PLAYER
        val rejected = controller.togglePlayPause()
        assertTrue(rejected.isSuccess)
        assertFalse(rejected.getOrThrow().ok)
        assertEquals(TvRemoteProtocol.ERROR_NO_ACTIVE_PLAYER, controller.state.value.lastError)
        assertTrue(controller.state.value.isConnected)

        // Switching user/profile preserves routePlaybackToTv preference and unpairs previous TV
        controller.setRoutePlaybackToTv(false)
        controller.start(userId = userId, profileId = 5)
        runCurrent()
        assertFalse(controller.state.value.routePlaybackToTv)
        assertEquals(1, node.unpairCount)

        // Blank userId switches to guest LAN discovery mode without signing in, and stop() halts scanning
        controller.start(userId = "   ", profileId = 5)
        runCurrent()
        assertTrue(controller.state.value.isScanning)
        assertFalse(controller.state.value.isMobileSignedIn)
        assertNull(controller.state.value.activeProfileId)
        controller.stop()
        runCurrent()
        assertFalse(controller.state.value.isScanning)
    }

    @Test
    fun discoveryStreamFailureSurfacesErrorAndStopsScanning() = runTest {
        val failingDiscovery = object : TvRemoteDiscoverySource {
            override fun discoverServices(): Flow<List<DiscoveredTvDevice>> = flow {
                throw IllegalStateException("mdns_unavailable")
            }
        }
        val controller = TvRemoteController(
            discoverySource = failingDiscovery,
            transport = MultiTvFakeTransport(emptyMap()),
            identityProvider = FakeIdentityProvider(),
            scope = backgroundScope,
        )
        controller.start(userId = "user-1", profileId = 1)
        runCurrent()

        assertFalse(controller.state.value.isScanning)
        assertEquals("mdns_unavailable", controller.state.value.lastError)
    }

    @Test
    fun httpTransportBuildsCorrectUrlsHeadersAndParsesErrorBodies() = runTest {
        val requests = mutableListOf<Triple<String, String, Map<String, String>>>()
        var nextResponse = TvRemoteRawHttpResponse(200, "{}")
        val fakeHttp = object : TvRemoteHttpClient {
            override suspend fun request(
                method: String,
                url: String,
                headers: Map<String, String>,
                body: String,
                maxResponseBodyBytes: Int,
            ): TvRemoteRawHttpResponse {
                requests += Triple(method, url, headers)
                return nextResponse
            }
        }
        val transport = HttpTvRemoteTransport(httpClient = fakeHttp)

        nextResponse = TvRemoteRawHttpResponse(
            200,
            TvRemoteProtocol.json.encodeToString(
                TvRemoteDeviceInfo(
                    deviceId = "tv-ipv6",
                    deviceName = "Studio TV",
                    accountHash = "0bba3ffff514b0dd",
                    profileId = 1,
                ),
            ),
        )
        val info = transport.fetchInfo("fe80::1", 41820).getOrThrow()
        assertEquals("tv-ipv6", info.deviceId)
        assertEquals("http://[fe80::1]:41820/remote/info", requests.last().second)

        nextResponse = TvRemoteRawHttpResponse(
            403,
            TvRemoteProtocol.json.encodeToString(TvRemotePairResponse(ok = false, error = "profile_mismatch")),
        )
        val pairErr = transport.pair(
            "192.168.1.9",
            41820,
            TvRemotePairRequest(clientId = "c", profileId = 1, nonce = "n", proof = "p"),
        ).exceptionOrNull() as? TvRemoteHttpException
        assertEquals(403, pairErr?.statusCode)
        assertEquals("profile_mismatch", pairErr?.errorCode)

        nextResponse = TvRemoteRawHttpResponse(200, "not-valid-json")
        val stateErr = transport.fetchState("192.168.1.9", 41820, "tok-xyz").exceptionOrNull() as? TvRemoteHttpException
        assertEquals("tok-xyz", requests.last().third[TvRemoteProtocol.TOKEN_HEADER])
        assertEquals("invalid_response", stateErr?.errorCode)
    }

    @Test
    fun castRequestMapperPreservesDirectStreamsAndStripsPhoneLocalUsenetUrls() {
        val directLaunch = PlayerLaunch(
            profileId = 2,
            title = "Dune",
            sourceUrl = "https://cdn.example/dune.mkv",
            sourceHeaders = mapOf("User-Agent" to "Nuvio"),
            streamTitle = "4K HDR",
            providerName = "Torrentio",
            parentMetaId = "tt1160419",
            parentMetaType = "movie",
            torrentInfoHash = "abc123",
            torrentFileIdx = 1,
            torrentTrackers = listOf("udp://tracker.example"),
        )
        val mapper = DefaultTvRemoteCastRequestMapper(isLocalUsenetUrl = { it.startsWith("http://127.0.0.1:19999/") })

        val directCast = mapper.map(
            playerLaunch = directLaunch,
            fallbackContentType = "movie",
            fallbackVideoId = "tt1160419",
            startFromBeginning = true,
            activeProfileId = 2,
        )
        assertEquals("https://cdn.example/dune.mkv", directCast.streamUrl)
        assertEquals("abc123", directCast.infoHash)
        assertEquals(1, directCast.fileIdx)
        assertEquals(listOf("udp://tracker.example"), directCast.sources)
        assertEquals(mapOf("User-Agent" to "Nuvio"), directCast.headers)
        assertEquals(2, directCast.profileId)
        assertTrue(directCast.startFromBeginning)

        val usenetLaunch = directLaunch.copy(sourceUrl = "http://127.0.0.1:19999/usenet/stream.mkv")
        val usenetCast = mapper.map(
            playerLaunch = usenetLaunch,
            fallbackContentType = "movie",
            fallbackVideoId = "tt1160419",
            startFromBeginning = false,
            activeProfileId = 2,
        )
        assertNull(usenetCast.streamUrl)
        assertNull(usenetCast.infoHash)
        assertNull(usenetCast.fileIdx)
        assertNull(usenetCast.sources)
        assertEquals("Dune", usenetCast.title)
        assertEquals("tt1160419", usenetCast.contentId)
    }

    @Test
    fun versionMismatchHandlesDifferentAppVersionsUnsupportedCommandAndProtocolMismatch() = runTest {
        val userId = "user-version-1"
        val discoveryFlow = MutableStateFlow<List<DiscoveredTvDevice>>(emptyList())
        val v2TvNode = FakeTvNode(
            deviceId = "tv-v2-future",
            deviceName = "Future Protocol TV",
            userId = userId,
            profileId = 1,
            profileName = "Ofek",
            protocolVersion = 2,
            appVersion = "9.0.0",
        )
        val olderAppV1TvNode = FakeTvNode(
            deviceId = "tv-older-app",
            deviceName = "Older App TV",
            userId = userId,
            profileId = 1,
            profileName = "Ofek",
            protocolVersion = 1,
            appVersion = "0.9.1",
            rejectUnsupportedCommands = setOf("set_audio_amp"),
        )
        val transport = MultiTvFakeTransport(
            tvs = mapOf(
                "192.168.1.70" to v2TvNode,
                "192.168.1.71" to olderAppV1TvNode,
            ),
        )

        val v2Discovered = discovered(
            serviceName = "NuvioTV-future",
            host = "192.168.1.70",
            deviceId = "tv-v2-future",
            deviceName = "Future Protocol TV",
            userId = userId,
            profileId = 1,
            profileName = "Ofek",
        ).copy(protocolVersion = 2, appVersion = "9.0.0")

        val olderAppDiscovered = discovered(
            serviceName = "NuvioTV-older",
            host = "192.168.1.71",
            deviceId = "tv-older-app",
            deviceName = "Older App TV",
            userId = userId,
            profileId = 1,
            profileName = "Ofek",
        ).copy(protocolVersion = 1, appVersion = "0.9.1")

        val controller = createController(discoveryFlow, transport)
        controller.start(userId = userId, profileId = 1)

        // 1. Auto-pair skips incompatible protocol v2 TV and pairs cleanly with different-appVersion v1 TV
        discoveryFlow.value = listOf(v2Discovered, olderAppDiscovered)
        runCurrent()
        val paired = controller.state.value.pairedDevice
        assertNotNull(paired)
        assertEquals("tv-older-app", paired.deviceId)
        assertEquals("0.9.1", paired.appVersion)
        assertEquals(0, v2TvNode.pairAttempts)

        // 2. Newer mobile sending a command unsupported by older TV gets UNSUPPORTED_COMMAND WITHOUT dropping session
        val unsupported = controller.setAudioAmplification(6)
        assertTrue(unsupported.isSuccess)
        assertFalse(unsupported.getOrThrow().ok)
        assertEquals(TvRemoteProtocol.ERROR_UNSUPPORTED_COMMAND, unsupported.getOrThrow().error)
        assertTrue(controller.state.value.isConnected)

        // 3. Supported v1 commands keep working right after UNSUPPORTED_COMMAND
        val playPause = controller.togglePlayPause()
        assertTrue(playPause.isSuccess)
        assertTrue(playPause.getOrThrow().ok)
        assertNull(controller.state.value.lastError)

        // 4. Manual connect to incompatible protocol v2 TV surfaces friendly update error
        controller.disconnect()
        runCurrent()
        discoveryFlow.value = listOf(v2Discovered)
        runCurrent()
        controller.connectToDevice(v2Discovered)
        runCurrent()
        assertNull(controller.state.value.pairedDevice)
        assertTrue(controller.state.value.lastError?.contains("incompatible remote protocol (v2)") == true)

        // 5. Server rejecting pair with 400 unsupported_protocol surfaces compatible-versions guidance
        val sneakyV2Discovered = v2Discovered.copy(protocolVersion = 1)
        discoveryFlow.value = listOf(sneakyV2Discovered)
        runCurrent()
        controller.connectToDevice(sneakyV2Discovered)
        runCurrent()
        assertNull(controller.state.value.pairedDevice)
        assertTrue(controller.state.value.lastError?.contains("compatible versions") == true)

        controller.stop()
    }

    @Test
    fun wireCompatibilityHandlesOlderMinimalStateAndNewerUnknownJsonFields() = runTest {
        var nextBody = ""
        val transport = HttpTvRemoteTransport(
            httpClient = object : TvRemoteHttpClient {
                override suspend fun request(
                    method: String,
                    url: String,
                    headers: Map<String, String>,
                    body: String,
                    maxResponseBodyBytes: Int,
                ): TvRemoteRawHttpResponse = TvRemoteRawHttpResponse(200, nextBody)
            },
        )

        nextBody = """
            {
              "protocolVersion": 1,
              "deviceId": "tv-newer",
              "deviceName": "Future Shield",
              "appVersion": "5.2.0",
              "accountHash": "0bba3ffff514b0dd",
              "profileId": 1,
              "profileName": "Ofek",
              "futureCapabilities": ["hdr10plus", "spatial_audio"]
            }
        """.trimIndent()
        val newerInfo = transport.fetchInfo("192.168.1.90", 41820).getOrThrow()
        assertEquals("tv-newer", newerInfo.deviceId)
        assertEquals("5.2.0", newerInfo.appVersion)

        nextBody = """
            {
              "ok": true,
              "state": {
                "isPlaying": true,
                "screen": "player",
                "activeTitle": "Legacy Movie",
                "positionMs": 42000,
                "durationMs": 7200000
              }
            }
        """.trimIndent()
        val minimalStateResp = transport.fetchState("192.168.1.90", 41820, "tok-1").getOrThrow()
        val state = requireNotNull(minimalStateResp.state)
        assertTrue(state.isPlaying)
        assertEquals(TvRemoteScreen.PLAYER, state.screen)
        assertEquals("Legacy Movie", state.activeTitle)
        assertEquals(42_000L, state.positionMs)
        assertEquals(1f, state.playbackSpeed)
        assertEquals(TvRemoteNightMode.OFF, state.nightMode)
        assertTrue(state.audioTracks.isEmpty())
        assertTrue(state.chapters.isEmpty())
        assertTrue(state.episodes.isEmpty())
        assertFalse(state.statsHudAvailable)

        nextBody = """
            {
              "ok": true,
              "commandId": "cmd-1",
              "type": "play_pause",
              "message": "toggled",
              "tvTimestampMs": 12345,
              "futureTelemetry": { "codec": "av1" },
              "state": {
                "isPlaying": false,
                "screen": "future_spatial_screen",
                "nightMode": "future_dolby_night",
                "activeTitle": "Future Movie"
              }
            }
        """.trimIndent()
        val cmdResp = transport.sendCommand(
            "192.168.1.90",
            41820,
            "tok-1",
            TvRemoteCommandRequest("cmd-1", TvRemoteCommand.PlayPause()),
        ).getOrThrow()
        assertTrue(cmdResp.ok)
        assertEquals("Future Movie", cmdResp.state?.activeTitle)
        assertEquals(TvRemoteScreen.UNKNOWN, cmdResp.state?.screen)
        assertEquals(TvRemoteNightMode.UNKNOWN, cmdResp.state?.nightMode)
    }

    @Test
    fun openLanCastingSupportsLoggedOutMobileGuestTvCrossAccountAndAccountUpgrade() = runTest {
        val discoveryFlow = MutableStateFlow<List<DiscoveredTvDevice>>(emptyList())
        val guestTvNode = FakeTvNode(
            deviceId = "tv-guest",
            deviceName = "Guest Living Room TV",
            userId = null,
            profileId = 1,
            profileName = "",
            lanPairingAllowed = true,
        )
        val signedInTvNode = FakeTvNode(
            deviceId = "tv-owner",
            deviceName = "Owner Bedroom TV",
            userId = "user-owner",
            profileId = 2,
            profileName = "Owner",
            lanPairingAllowed = true,
        )
        val legacyStrictTvNode = FakeTvNode(
            deviceId = "tv-legacy",
            deviceName = "Legacy TV",
            userId = "user-someone-else",
            profileId = 1,
            profileName = "Other",
            lanPairingAllowed = false,
        )
        val transport = MultiTvFakeTransport(
            mapOf(
                "192.168.1.50" to guestTvNode,
                "192.168.1.51" to signedInTvNode,
                "192.168.1.52" to legacyStrictTvNode,
            ),
        )
        val guestDiscovered = DiscoveredTvDevice(
            serviceName = "NuvioTV-guest",
            host = "192.168.1.50",
            port = 41820,
            deviceId = "tv-guest",
            deviceName = "Guest Living Room TV",
            accountHash = "",
            profileId = 1,
            profileName = "",
            isSignedIn = false,
            lanPairingAllowed = true,
        )
        val signedInDiscovered = discovered(
            serviceName = "NuvioTV-owner",
            host = "192.168.1.51",
            deviceId = "tv-owner",
            deviceName = "Owner Bedroom TV",
            userId = "user-owner",
            profileId = 2,
            profileName = "Owner",
        ).copy(lanPairingAllowed = true)
        val legacyDiscovered = discovered(
            serviceName = "NuvioTV-legacy",
            host = "192.168.1.52",
            deviceId = "tv-legacy",
            deviceName = "Legacy TV",
            userId = "user-someone-else",
            profileId = 1,
            profileName = "Other",
        ).copy(lanPairingAllowed = false)

        val controller = createController(discoveryFlow, transport)

        // 1. Logged-out Mobile discovers TVs without silently auto-pairing, then manually links via LAN mode
        controller.start(userId = null, profileId = null)
        discoveryFlow.value = listOf(signedInDiscovered, guestDiscovered)
        runCurrent()
        assertNull(controller.state.value.pairedDevice)
        assertFalse(controller.state.value.isMobileSignedIn)
        assertEquals(2, controller.state.value.discoveredDevices.size)

        controller.connectToDevice(signedInDiscovered)
        runCurrent()
        val guestPairedToSignedIn = controller.state.value.pairedDevice
        assertNotNull(guestPairedToSignedIn)
        assertEquals("tv-owner", guestPairedToSignedIn.deviceId)
        assertEquals(TvRemoteAuthMode.LAN, guestPairedToSignedIn.authMode)
        assertTrue(guestPairedToSignedIn.tvIsSignedIn)
        assertTrue(controller.togglePlayPause().getOrThrow().ok)

        // 2. Logged-in Mobile (with no profile -> defaults to profile 1) discovers guest TV without auto-pairing
        controller.start(userId = "user-mobile", profileId = null)
        assertEquals(1, controller.state.value.activeProfileId)
        assertTrue(controller.state.value.isMobileSignedIn)
        discoveryFlow.value = listOf(guestDiscovered, legacyDiscovered)
        runCurrent()
        assertNull(controller.state.value.pairedDevice)

        // Manual link to guest TV succeeds in LAN mode with tvIsSignedIn = false
        controller.connectToDevice(guestDiscovered)
        runCurrent()
        val mobilePairedToGuest = controller.state.value.pairedDevice
        assertNotNull(mobilePairedToGuest)
        assertEquals(TvRemoteAuthMode.LAN, mobilePairedToGuest.authMode)
        assertFalse(mobilePairedToGuest.tvIsSignedIn)

        // When guest TV later signs into the SAME account on profile 1, Mobile upgrades automatically to ACCOUNT mode
        guestTvNode.userId = "user-mobile"
        guestTvNode.profileName = "Ofek"
        discoveryFlow.value = listOf(
            guestDiscovered.copy(
                accountHash = TvRemoteProtocol.accountHash("user-mobile"),
                profileName = "Ofek",
                isSignedIn = true,
            ),
        )
        runCurrent()
        val upgraded = controller.state.value.pairedDevice
        assertNotNull(upgraded)
        assertEquals(TvRemoteAuthMode.ACCOUNT, upgraded.authMode)
        assertTrue(upgraded.tvIsSignedIn)

        // 3. Legacy TV with lanPairingAllowed = false on a different account rejects manual link with clear error
        controller.disconnect()
        runCurrent()
        discoveryFlow.value = listOf(legacyDiscovered)
        runCurrent()
        controller.connectToDevice(legacyDiscovered)
        runCurrent()
        assertNull(controller.state.value.pairedDevice)
        assertTrue(controller.state.value.lastError?.contains("different Nuvio account") == true)

        controller.stop()
    }

    // --- Test Fixtures ---

    private fun TestScope.createController(
        discoveryFlow: MutableStateFlow<List<DiscoveredTvDevice>>,
        transport: TvRemoteTransport,
        keepaliveIntervalMs: Long = 8_000L,
        activePollingIntervalMs: Long = 1_000L,
    ): TvRemoteController = TvRemoteController(
        discoverySource = object : TvRemoteDiscoverySource {
            override fun discoverServices(): Flow<List<DiscoveredTvDevice>> = discoveryFlow
        },
        transport = transport,
        identityProvider = FakeIdentityProvider(),
        scope = backgroundScope,
        keepaliveIntervalMs = keepaliveIntervalMs,
        activePollingIntervalMs = activePollingIntervalMs,
        nonceGenerator = { "0011223344556677" },
    )

    private fun discovered(
        serviceName: String,
        host: String,
        deviceId: String,
        deviceName: String,
        userId: String,
        profileId: Int,
        profileName: String = "",
    ) = DiscoveredTvDevice(
        serviceName = serviceName,
        host = host,
        port = 41820,
        deviceId = deviceId,
        deviceName = deviceName,
        accountHash = TvRemoteProtocol.accountHash(userId),
        profileId = profileId,
        profileName = profileName,
    )

    private class FakeIdentityProvider : TvRemoteClientIdentityProvider {
        override fun currentClientId(): String = "nuvio-mobile-9876543210fedcba"
        override fun currentClientMetadata(): DeviceClientMetadata =
            DeviceClientMetadata(deviceName = "Test Phone", platform = "android")
    }

    private class FakeTvNode(
        val deviceId: String,
        val deviceName: String,
        var userId: String?,
        var profileId: Int,
        var profileName: String = "",
        var unreachable: Boolean = false,
        val protocolVersion: Int = TvRemoteProtocol.PROTOCOL_VERSION,
        val appVersion: String = "1.0.0",
        val rejectUnsupportedCommands: Set<String> = emptySet(),
        var lanPairingAllowed: Boolean = false,
    ) {
        var infoRequests = 0
        var pairAttempts = 0
        var stateRequests = 0
        var unpairCount = 0
        var failNextStateRequests = 0
        var rejectNextCommandWith401 = false
        var nextCommandError: String? = null
        var issuedToken: String? = null
        val recordedCommands = mutableListOf<TvRemoteCommandRequest>()
        val accountHash: String get() = userId?.takeIf { it.isNotBlank() }?.let(TvRemoteProtocol::accountHash).orEmpty()
        val isSignedIn: Boolean get() = !userId.isNullOrBlank()
    }

    private class MultiTvFakeTransport(
        private val tvs: Map<String, FakeTvNode>,
    ) : TvRemoteTransport {

        fun node(host: String): FakeTvNode = tvs.getValue(host)

        override suspend fun fetchInfo(host: String, port: Int): Result<TvRemoteDeviceInfo> {
            val tv = tvs[host] ?: return Result.failure(IllegalStateException("Unknown TV $host"))
            tv.infoRequests += 1
            if (tv.unreachable) return Result.failure(RuntimeException("connect_timeout"))
            return Result.success(
                TvRemoteDeviceInfo(
                    protocolVersion = tv.protocolVersion,
                    deviceId = tv.deviceId,
                    deviceName = tv.deviceName,
                    appVersion = tv.appVersion,
                    accountHash = tv.accountHash,
                    profileId = tv.profileId,
                    profileName = tv.profileName,
                    isSignedIn = tv.isSignedIn,
                    lanPairingAllowed = tv.lanPairingAllowed,
                ),
            )
        }

        override suspend fun pair(
            host: String,
            port: Int,
            request: TvRemotePairRequest,
        ): Result<TvRemotePairResponse> {
            val tv = tvs[host] ?: return Result.failure(IllegalStateException("Unknown TV $host"))
            tv.pairAttempts += 1
            if (tv.unreachable) return Result.failure(RuntimeException("connect_timeout"))
            if (request.protocolVersion != tv.protocolVersion) {
                return Result.failure(TvRemoteHttpException(400, TvRemoteProtocol.ERROR_UNSUPPORTED_PROTOCOL))
            }
            val resolvedAuthMode = when (request.authMode) {
                TvRemoteAuthMode.ACCOUNT -> {
                    val signedInUserId = tv.userId?.takeIf { it.isNotBlank() }
                        ?: return Result.failure(TvRemoteHttpException(403, "tv_not_signed_in"))
                    if (request.profileId != tv.profileId) {
                        return Result.failure(TvRemoteHttpException(403, "profile_mismatch"))
                    }
                    val expectedProof = TvRemoteProtocol.pairingProof(
                        userId = signedInUserId,
                        profileId = tv.profileId,
                        tvDeviceId = tv.deviceId,
                        clientId = request.clientId,
                        nonce = request.nonce,
                    )
                    if (request.proof != expectedProof) {
                        return Result.failure(TvRemoteHttpException(403, "identity_mismatch"))
                    }
                    TvRemoteAuthMode.ACCOUNT
                }
                TvRemoteAuthMode.LAN -> {
                    if (!tv.lanPairingAllowed) {
                        return Result.failure(TvRemoteHttpException(403, TvRemoteProtocol.ERROR_LAN_PAIRING_DISABLED))
                    }
                    TvRemoteAuthMode.LAN
                }
                TvRemoteAuthMode.UNKNOWN -> {
                    return Result.failure(TvRemoteHttpException(400, "unsupported_auth_mode"))
                }
            }
            val token = "tok-${tv.deviceId}-${tv.pairAttempts}"
            tv.issuedToken = token
            return Result.success(
                TvRemotePairResponse(
                    ok = true,
                    sessionToken = token,
                    authMode = resolvedAuthMode,
                    tv = TvRemoteDeviceInfo(
                        protocolVersion = tv.protocolVersion,
                        deviceId = tv.deviceId,
                        deviceName = tv.deviceName,
                        appVersion = tv.appVersion,
                        accountHash = tv.accountHash,
                        profileId = tv.profileId,
                        profileName = tv.profileName,
                        isSignedIn = tv.isSignedIn,
                        lanPairingAllowed = tv.lanPairingAllowed,
                    ),
                    state = TvRemotePlaybackState(isPlaying = false, screen = TvRemoteScreen.HOME),
                ),
            )
        }

        override suspend fun fetchState(
            host: String,
            port: Int,
            sessionToken: String,
        ): Result<TvRemoteStateResponse> {
            val tv = tvs[host] ?: return Result.failure(IllegalStateException("Unknown TV $host"))
            tv.stateRequests += 1
            if (tv.unreachable) return Result.failure(RuntimeException("network_down"))
            if (tv.failNextStateRequests > 0) {
                tv.failNextStateRequests -= 1
                return Result.failure(RuntimeException("timeout"))
            }
            if (sessionToken != tv.issuedToken) {
                return Result.failure(TvRemoteHttpException(401, "unauthorized"))
            }
            return Result.success(
                TvRemoteStateResponse(
                    ok = true,
                    tv = TvRemoteDeviceInfo(
                        protocolVersion = tv.protocolVersion,
                        deviceId = tv.deviceId,
                        deviceName = tv.deviceName,
                        appVersion = tv.appVersion,
                        accountHash = tv.accountHash,
                        profileId = tv.profileId,
                        profileName = tv.profileName,
                        isSignedIn = tv.isSignedIn,
                        lanPairingAllowed = tv.lanPairingAllowed,
                    ),
                    state = TvRemotePlaybackState(isPlaying = true, screen = TvRemoteScreen.PLAYER, activeTitle = "Demo"),
                ),
            )
        }

        override suspend fun sendCommand(
            host: String,
            port: Int,
            sessionToken: String,
            request: TvRemoteCommandRequest,
        ): Result<TvRemoteCommandResponse> {
            val tv = tvs[host] ?: return Result.failure(IllegalStateException("Unknown TV $host"))
            if (tv.unreachable) return Result.failure(RuntimeException("network_down"))
            if (tv.rejectNextCommandWith401) {
                tv.rejectNextCommandWith401 = false
                tv.issuedToken = null
                return Result.failure(TvRemoteHttpException(401, "unauthorized"))
            }
            if (sessionToken != tv.issuedToken) {
                return Result.failure(TvRemoteHttpException(401, "unauthorized"))
            }
            tv.recordedCommands += request
            val wireType = request.command.wireType
            if (wireType in tv.rejectUnsupportedCommands || request.command is TvRemoteCommand.Unknown) {
                return Result.success(
                    TvRemoteCommandResponse(
                        ok = false,
                        commandId = request.commandId,
                        type = wireType,
                        error = TvRemoteProtocol.ERROR_UNSUPPORTED_COMMAND,
                    ),
                )
            }
            val error = tv.nextCommandError
            tv.nextCommandError = null
            if (error != null) {
                return Result.success(
                    TvRemoteCommandResponse(ok = false, commandId = request.commandId, type = wireType, error = error),
                )
            }
            return Result.success(
                TvRemoteCommandResponse(
                    ok = true,
                    commandId = request.commandId,
                    type = wireType,
                    message = "ok",
                    tvTimestampMs = 1000L,
                ),
            )
        }

        override suspend fun unpair(host: String, port: Int, sessionToken: String): Result<Unit> {
            val tv = tvs[host] ?: return Result.success(Unit)
            tv.unpairCount += 1
            if (tv.issuedToken == sessionToken) tv.issuedToken = null
            return Result.success(Unit)
        }
    }
}
