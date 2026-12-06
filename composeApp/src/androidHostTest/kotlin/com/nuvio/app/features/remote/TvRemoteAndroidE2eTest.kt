package com.nuvio.app.features.remote

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nuvio.app.core.auth.DeviceClientMetadata
import com.nuvio.app.features.addons.AddonHttpClientProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TvRemoteAndroidE2eTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var testScope: CoroutineScope

    @Before
    fun setUp() {
        AddonHttpClientProvider.initialize(RuntimeEnvironment.getApplication())
        testScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    @After
    fun tearDown() {
        testScope.cancel()
    }

    @Test
    fun mdnsTxtRecordRoundTripMatchesNuvioTvSchema() {
        val userId = "user-e2e-ofek"
        val accountHash = TvRemoteProtocol.accountHash(userId)
        val attributes = mapOf<String, ByteArray?>(
            TvRemoteProtocol.TXT_VERSION to "1".encodeToByteArray(),
            TvRemoteProtocol.TXT_DEVICE_ID to "nuvio-tv-e2e123456".encodeToByteArray(),
            TvRemoteProtocol.TXT_DEVICE_NAME to "Living Room Shield TV".encodeToByteArray(),
            TvRemoteProtocol.TXT_USER_HASH to accountHash.encodeToByteArray(),
            TvRemoteProtocol.TXT_PROFILE_ID to "2".encodeToByteArray(),
            TvRemoteProtocol.TXT_PROFILE_NAME to "Ofek".encodeToByteArray(),
            TvRemoteProtocol.TXT_APP_VERSION to "1.0.0-e2e".encodeToByteArray(),
        )

        val parsed = TvRemoteDiscovery.parseDiscoveredTvDevice(
            serviceName = "NuvioTV-123456",
            host = "192.168.1.44",
            port = 41820,
            attributes = attributes,
        )

        assertNotNull(parsed)
        assertEquals("NuvioTV-123456", parsed.serviceName)
        assertEquals("192.168.1.44", parsed.host)
        assertEquals(41820, parsed.port)
        assertEquals(1, parsed.protocolVersion)
        assertEquals("nuvio-tv-e2e123456", parsed.deviceId)
        assertEquals("Living Room Shield TV", parsed.deviceName)
        assertEquals(accountHash, parsed.accountHash)
        assertEquals(2, parsed.profileId)
        assertEquals("Ofek", parsed.profileName)
        assertEquals("1.0.0-e2e", parsed.appVersion)

        // Newer TV advertising extra future TXT keys and a newer appVersion parses cleanly
        val newerAttributes = attributes + mapOf(
            TvRemoteProtocol.TXT_APP_VERSION to "4.9.0-beta".encodeToByteArray(),
            "futureCap" to "dolby_vision,hdr10plus".encodeToByteArray(),
            "extraFlag" to "1".encodeToByteArray(),
        )
        val parsedNewer = TvRemoteDiscovery.parseDiscoveredTvDevice(
            serviceName = "NuvioTV-123456",
            host = "192.168.1.44",
            port = 41820,
            attributes = newerAttributes,
        )
        assertNotNull(parsedNewer)
        assertEquals("4.9.0-beta", parsedNewer.appVersion)
        assertEquals(1, parsedNewer.protocolVersion)
    }

    @Test
    fun protocolContractCoversAllCommandsUnknownEnumsUnknownTypesAndHashParity() {
        // 1. Hash & pairing proof parity with NuvioTV golden vectors
        assertEquals("0bba3ffff514b0dd", TvRemoteProtocol.accountHash("user-1234-abcd"))
        assertEquals(
            "59d8cc7e8b1dae5c70acfdfa1c94c5cd2609cf9ad3d324b444583f220c4951cf",
            TvRemoteProtocol.pairingProof(
                userId = "user-1234-abcd",
                profileId = 2,
                tvDeviceId = "nuvio-tv-abcdef123456",
                clientId = "nuvio-mobile-9876543210fedcba",
                nonce = "0011223344556677",
            ),
        )

        // 2. Every sealed TvRemoteCommand variant round-trips cleanly
        val commands: List<TvRemoteCommand> = listOf(
            TvRemoteCommand.Ping,
            TvRemoteCommand.Toast("Hello"),
            TvRemoteCommand.PlayPause(paused = true),
            TvRemoteCommand.Seek(deltaMs = 10_000L),
            TvRemoteCommand.SelectSubtitle(source = TvRemoteSubtitleSource.OFF),
            TvRemoteCommand.SetSubtitleOffset(offsetMs = 500),
            TvRemoteCommand.CastMedia(
                TvRemoteCastRequest(
                    contentId = "tt1",
                    contentType = "movie",
                    videoId = "tt1",
                    title = "Dune",
                ),
            ),
            TvRemoteCommand.SelectAudio(trackIndex = 0),
            TvRemoteCommand.SetAudioDelay(reset = true),
            TvRemoteCommand.SetAudioAmp(db = 6),
            TvRemoteCommand.SetNightMode(mode = TvRemoteNightMode.LIGHT),
            TvRemoteCommand.SetPlaybackSpeed(speed = 1.25f),
            TvRemoteCommand.SelectChapter(skip = TvRemoteChapterSkipDirection.NEXT),
            TvRemoteCommand.ToggleAspectRatio,
            TvRemoteCommand.SwitchEngine,
            TvRemoteCommand.ToggleStreamInfo,
            TvRemoteCommand.ToggleStatsHud,
            TvRemoteCommand.SkipIntro,
            TvRemoteCommand.PlayNextEpisode,
            TvRemoteCommand.SelectEpisode(videoId = "tt1:1:1", season = 1, episode = 1),
            TvRemoteCommand.OpenTvPanel(panel = TvRemotePanel.CHAPTERS),
            TvRemoteCommand.ActivateProfile(profileId = 1),
        )
        commands.forEach { cmd ->
            val req = TvRemoteCommandRequest(commandId = "id-${cmd.wireType}", command = cmd)
            val wire = TvRemoteProtocol.json.encodeToString(TvRemoteCommandRequest.serializer(), req)
            val decoded = TvRemoteProtocol.json.decodeFromString(TvRemoteCommandRequest.serializer(), wire)
            assertEquals(req, decoded)
        }

        // 3. Unknown enum values & unknown command discriminator decode safely without throwing
        val futureState = TvRemoteProtocol.json.decodeFromString(
            TvRemotePlaybackState.serializer(),
            """{"screen":"hologram","nightMode":"midnight_v3","subtitles":[{"id":"a","source":"neural","label":"AI"}]}""",
        )
        assertEquals(TvRemoteScreen.UNKNOWN, futureState.screen)
        assertEquals(TvRemoteNightMode.UNKNOWN, futureState.nightMode)
        assertEquals(TvRemoteSubtitleSource.UNKNOWN, futureState.subtitles.single().source)

        val unknownReq = TvRemoteProtocol.json.decodeFromString(
            TvRemoteCommandRequest.serializer(),
            """{"commandId":"unk-1","command":{"type":"future_ambilight_sync","intensity":80}}""",
        )
        assertEquals(TvRemoteCommand.Unknown("future_ambilight_sync"), unknownReq.command)
    }

    @Test
    fun endToEndRemoteControlCastSubtitlesOffsetAndComposeUi() {
        val liveServer = startTvBackend()
        try {
            val userId = "user-e2e-ofek"
            val otherUserId = "user-other-person"
            val discoveryFlow = MutableStateFlow<List<DiscoveredTvDevice>>(emptyList())
            val controller = TvRemoteController(
                discoveryFlowProvider = { discoveryFlow },
                transport = HttpTvRemoteTransport,
                clientIdProvider = { "nuvio-mobile-pixel10proxl" },
                clientMetadataProvider = { DeviceClientMetadata("Google Pixel 10 Pro XL", "android") },
                scope = testScope,
                keepaliveIntervalMs = 60_000L,
                activePollingIntervalMs = 60_000L,
            )

            // 1. Direct security checks over real HTTP against TV server
            runBlocking {
                val info = HttpTvRemoteTransport.fetchInfo("127.0.0.1", liveServer.port).getOrThrow()
                assertEquals(liveServer.deviceId, info.deviceId)
                assertEquals(TvRemoteProtocol.accountHash(userId), info.accountHash)
                assertEquals(2, info.profileId)

                val wrongUserErr = HttpTvRemoteTransport.pair(
                    host = "127.0.0.1",
                    port = liveServer.port,
                    request = TvRemotePairRequest(
                        clientId = "nuvio-mobile-pixel10proxl",
                        clientName = "Google Pixel 10 Pro XL",
                        platform = "android",
                        profileId = 2,
                        nonce = "aabbccdd11223344",
                        proof = TvRemoteProtocol.pairingProof(
                            userId = otherUserId,
                            profileId = 2,
                            tvDeviceId = liveServer.deviceId,
                            clientId = "nuvio-mobile-pixel10proxl",
                            nonce = "aabbccdd11223344",
                        ),
                    ),
                ).exceptionOrNull() as? TvRemoteHttpException
                assertEquals(403, wrongUserErr?.statusCode)
                assertEquals("identity_mismatch", wrongUserErr?.errorCode)

                val wrongProfileErr = HttpTvRemoteTransport.pair(
                    host = "127.0.0.1",
                    port = liveServer.port,
                    request = TvRemotePairRequest(
                        clientId = "nuvio-mobile-pixel10proxl",
                        clientName = "Google Pixel 10 Pro XL",
                        platform = "android",
                        profileId = 1,
                        nonce = "aabbccdd11223344",
                        proof = TvRemoteProtocol.pairingProof(
                            userId = userId,
                            profileId = 1,
                            tvDeviceId = liveServer.deviceId,
                            clientId = "nuvio-mobile-pixel10proxl",
                            nonce = "aabbccdd11223344",
                        ),
                    ),
                ).exceptionOrNull() as? TvRemoteHttpException
                assertEquals(403, wrongProfileErr?.statusCode)
                assertEquals("profile_mismatch", wrongProfileErr?.errorCode)
            }

            // 2. Mount real Compose Remote Sheet + Floating Pill bound to live controller
            compose.setContent {
                MaterialTheme {
                    val state by controller.state.collectAsState()
                    val paired = state.pairedDevice
                    TvRemoteControlOverlayContent(
                        visible = true,
                        connectionState = state.copy(isSheetOpen = false),
                        onOpenSheet = { controller.openSheet() },
                        onCloseSheet = { controller.closeSheet() },
                        onToggleRouteToTv = { controller.setRoutePlaybackToTv(it) },
                        onPlayPause = { controller.togglePlayPause() },
                        onSeekTo = { controller.seekTo(it) },
                        onSeekBy = { controller.seekBy(it) },
                        onDisableSubtitles = { controller.disableSubtitles() },
                        onSelectSubtitle = { controller.selectSubtitle(it) },
                        onAdjustSubtitleOffset = { controller.adjustSubtitleOffset(it) },
                        onSetSubtitleOffset = { controller.setSubtitleOffset(it) },
                        onResetSubtitleOffset = { controller.resetSubtitleOffset() },
                        onRefreshState = { controller.refreshState() },
                        onDisconnect = { controller.disconnect() },
                    )
                    if (state.isSheetOpen && paired != null) {
                        TvRemoteSheetBody(
                            paired = paired,
                            connectionState = state,
                            onToggleRouteToTv = { controller.setRoutePlaybackToTv(it) },
                            onPlayPause = { controller.togglePlayPause() },
                            onSeekTo = { controller.seekTo(it) },
                            onSeekBy = { controller.seekBy(it) },
                            onDisableSubtitles = { controller.disableSubtitles() },
                            onSelectSubtitle = { controller.selectSubtitle(it) },
                            onAdjustSubtitleOffset = { controller.adjustSubtitleOffset(it) },
                            onSetSubtitleOffset = { controller.setSubtitleOffset(it) },
                            onResetSubtitleOffset = { controller.resetSubtitleOffset() },
                            onRefreshState = { controller.refreshState() },
                            onDisconnect = { controller.disconnect() },
                        )
                    }
                }
            }

            // Floating remote pill hidden while unpaired
            assertEquals(0, compose.onAllNodesWithContentDescription("Nuvio TV Remote").fetchSemanticsNodes().size)

            // 3. Auto-discover without TXT records -> enriches via /remote/info & auto-pairs
            controller.start(userId = userId, profileId = 2)
            discoveryFlow.value = listOf(
                DiscoveredTvDevice(
                    serviceName = liveServer.serviceName,
                    host = "127.0.0.1",
                    port = liveServer.port,
                ),
            )
            waitUntil(timeoutMs = 5_000L) { controller.state.value.isConnected }
            assertEquals(1, liveServer.activeSessionCount())

            // Floating remote pill appears automatically; tapping it opens the Remote Sheet
            compose.waitUntil(timeoutMillis = 5_000L) {
                compose.onAllNodesWithContentDescription("Nuvio TV Remote").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription("Nuvio TV Remote").assertIsDisplayed().performClick()
            compose.waitUntil(timeoutMillis = 5_000L) {
                compose.onAllNodesWithText("Living Room Shield TV").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Living Room Shield TV is ready").assertIsDisplayed()

            // 4. Cast a series episode from mobile to TV -> TV transitions to active player state!
            runBlocking {
                val castResult = controller.castMedia(
                    TvRemoteCastRequest(
                        contentId = "tt0903747",
                        contentType = "series",
                        videoId = "tt0903747:1:3",
                        title = "Breaking Bad",
                        season = 1,
                        episode = 3,
                        episodeTitle = "...And the Bag's in the River",
                    ),
                )
                assertTrue(castResult.isSuccess && castResult.getOrThrow().ok)
            }
            compose.waitUntil(timeoutMillis = 5_000L) {
                compose.onAllNodesWithText("Breaking Bad").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onAllNodesWithText("S1 · E3 — ...And the Bag's in the River").onFirst().assertIsDisplayed()

            // 5. Playback controls: Pause -> Play -> Forward 10s
            compose.onNodeWithContentDescription("Pause TV").performClick()
            compose.waitUntil(timeoutMillis = 5_000L) {
                compose.onAllNodesWithContentDescription("Play TV").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription("Forward 10 seconds").performClick()
            waitUntil(timeoutMs = 5_000L) {
                (controller.state.value.pairedDevice?.state?.positionMs ?: 0L) >= 70_000L
            }

            // 6. Subtitle Picker: expand Subtitles -> Change subtitle / language -> select Hebrew -> turn Off
            compose.onNodeWithText("Subtitles").performScrollTo().assertIsDisplayed().performClick()
            compose.onNodeWithText("Change subtitle / language").performScrollTo().assertIsDisplayed().performClick()
            compose.onNodeWithText("OpenSubtitles").performScrollTo().assertIsDisplayed().performClick()
            compose.waitUntil(timeoutMillis = 5_000L) {
                controller.state.value.pairedDevice?.state?.activeSubtitleLabel?.contains("Hebrew") == true
            }
            compose.onNodeWithText("Change subtitle / language").performScrollTo().performClick()
            compose.onNodeWithText("Disable subtitles").performScrollTo().performClick()
            compose.waitUntil(timeoutMillis = 5_000L) {
                controller.state.value.pairedDevice?.state?.subtitlesOff == true
            }

            // 7. Subtitle Offset Tuner (inside expanded Subtitles card): +500ms -> -100ms (+400 ms) -> Reset (0 ms)
            compose.onNodeWithText("0 ms").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("+500ms").performScrollTo().performClick()
            compose.waitUntil(timeoutMillis = 5_000L) {
                compose.onAllNodesWithText("+500 ms").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("-100ms").performScrollTo().performClick()
            compose.waitUntil(timeoutMillis = 5_000L) {
                compose.onAllNodesWithText("+400 ms").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Reset").performScrollTo().performClick()
            compose.waitUntil(timeoutMillis = 5_000L) {
                compose.onAllNodesWithText("0 ms").fetchSemanticsNodes().isNotEmpty()
            }

            // Verify TV received every command
            val commands = liveServer.recordedCommands()
            assertTrue(commands.any { it.contains(":cast:Breaking Bad") }, "Missing cast command: $commands")
            assertTrue(commands.any { it.contains(":play_pause:") }, "Missing play_pause command: $commands")
            assertTrue(commands.any { it.contains(":seek:") }, "Missing seek command: $commands")
            assertTrue(commands.any { it.contains(":select_subtitle:addon:he-1") }, "Missing Hebrew subtitle select: $commands")
            assertTrue(commands.any { it.contains(":select_subtitle:off") }, "Missing subtitle off: $commands")
            assertTrue(commands.any { it.contains(":offset:500") }, "Missing +500ms offset: $commands")
            assertTrue(commands.any { it.contains(":offset:400") }, "Missing +400ms offset: $commands")
            assertTrue(commands.any { it.contains(":offset:0") }, "Missing reset offset: $commands")

            // 8. Profile switch on TV invalidates session immediately, then auto-re-pairs on matching profile
            liveServer.updateIdentity(userId = userId, profileId = 3, profileName = "Kids")
            runBlocking {
                val err = controller.refreshState().exceptionOrNull() as? TvRemoteHttpException
                assertEquals(401, err?.statusCode)
            }
            assertNull(controller.state.value.pairedDevice)

            controller.start(userId = userId, profileId = 3)
            discoveryFlow.value = listOf(
                DiscoveredTvDevice(
                    serviceName = liveServer.serviceName,
                    host = "127.0.0.1",
                    port = liveServer.port,
                    deviceId = liveServer.deviceId,
                    deviceName = "Living Room Shield TV",
                    accountHash = TvRemoteProtocol.accountHash(userId),
                    profileId = 3,
                    profileName = "Kids",
                ),
            )
            waitUntil(timeoutMs = 5_000L) { controller.state.value.pairedDevice?.profileId == 3 }

            // 9. Disconnect via Compose UI -> sends POST /remote/unpair -> TV active sessions = 0
            controller.openSheet()
            compose.waitUntil(timeoutMillis = 5_000L) {
                compose.onAllNodesWithContentDescription("Disconnect TV").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription("Disconnect TV").performScrollTo().performClick()
            waitUntil(timeoutMs = 5_000L) { !controller.state.value.isConnected && liveServer.activeSessionCount() == 0 }
            assertFalse(controller.state.value.isConnected)
            assertEquals(0, liveServer.activeSessionCount())

            controller.stop()
        } finally {
            liveServer.close()
        }
    }

    @Test
    fun multiTvDiscoveryDisconnectAndSwitchViaComposeUi() {
        val livingRoom = InProcessMockTvBackend(
            deviceId = "nuvio-tv-living-1",
            serviceName = "NuvioTV-living",
            deviceName = "Living Room Shield TV",
        )
        val bedroom = InProcessMockTvBackend(
            deviceId = "nuvio-tv-bedroom-2",
            serviceName = "NuvioTV-bedroom",
            deviceName = "Bedroom OLED TV",
        )
        try {
            val userId = "user-e2e-ofek"
            val discoveryFlow = MutableStateFlow<List<DiscoveredTvDevice>>(emptyList())
            val controller = TvRemoteController(
                discoveryFlowProvider = { discoveryFlow },
                transport = HttpTvRemoteTransport,
                clientIdProvider = { "nuvio-mobile-pixel10proxl" },
                clientMetadataProvider = { DeviceClientMetadata("Google Pixel 10 Pro XL", "android") },
                scope = testScope,
                keepaliveIntervalMs = 60_000L,
                activePollingIntervalMs = 60_000L,
            )

            compose.setContent {
                MaterialTheme {
                    val state by controller.state.collectAsState()
                    TvRemoteControlOverlayContent(
                        visible = true,
                        connectionState = state,
                        onOpenSheet = { controller.openSheet() },
                        onCloseSheet = { controller.closeSheet() },
                        onToggleRouteToTv = { controller.setRoutePlaybackToTv(it) },
                        onPlayPause = { controller.togglePlayPause() },
                        onSeekTo = { controller.seekTo(it) },
                        onSeekBy = { controller.seekBy(it) },
                        onDisableSubtitles = { controller.disableSubtitles() },
                        onSelectSubtitle = { controller.selectSubtitle(it) },
                        onAdjustSubtitleOffset = { controller.adjustSubtitleOffset(it) },
                        onSetSubtitleOffset = { controller.setSubtitleOffset(it) },
                        onResetSubtitleOffset = { controller.resetSubtitleOffset() },
                        onRefreshState = { controller.refreshState() },
                        onDisconnect = { controller.disconnect() },
                        onReconnect = { controller.reconnectNow() },
                        onConnectDevice = { controller.connectToDevice(it) },
                    )
                }
            }

            controller.start(userId = userId, profileId = 2)
            discoveryFlow.value = listOf(
                DiscoveredTvDevice(
                    serviceName = livingRoom.serviceName,
                    host = "127.0.0.1",
                    port = livingRoom.port,
                    deviceId = livingRoom.deviceId,
                    deviceName = "Living Room Shield TV",
                    accountHash = TvRemoteProtocol.accountHash(userId),
                    profileId = 2,
                    profileName = "Ofek",
                ),
                DiscoveredTvDevice(
                    serviceName = bedroom.serviceName,
                    host = "127.0.0.1",
                    port = bedroom.port,
                    deviceId = bedroom.deviceId,
                    deviceName = "Bedroom OLED TV",
                    accountHash = TvRemoteProtocol.accountHash(userId),
                    profileId = 2,
                    profileName = "Ofek",
                ),
            )
            waitUntil(timeoutMs = 5_000L) { controller.state.value.pairedDevice?.deviceId == livingRoom.deviceId }
            assertEquals(1, livingRoom.activeSessionCount())
            assertEquals(0, bedroom.activeSessionCount())

            // Open sheet, disconnect Living Room TV -> Unlinked screen lists BOTH available TVs
            compose.waitUntil(timeoutMillis = 5_000L) {
                compose.onAllNodesWithContentDescription("Nuvio TV Remote").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription("Nuvio TV Remote").performClick()
            compose.waitUntil(timeoutMillis = 5_000L) {
                compose.onAllNodesWithContentDescription("Disconnect TV").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription("Disconnect TV").performClick()
            waitUntil(timeoutMs = 5_000L) { !controller.state.value.isConnected && livingRoom.activeSessionCount() == 0 }

            // Select Bedroom OLED TV via its Link button in the discovered TVs list (index 1)
            compose.waitUntil(timeoutMillis = 5_000L) {
                compose.onAllNodesWithText("Bedroom OLED TV").fetchSemanticsNodes().isNotEmpty() &&
                    compose.onAllNodesWithText("Link").fetchSemanticsNodes().size >= 2
            }
            compose.onNodeWithText("Bedroom OLED TV").assertIsDisplayed()
            compose.onAllNodesWithText("Link")[1].performClick()
            waitUntil(timeoutMs = 5_000L) { controller.state.value.pairedDevice?.deviceId == bedroom.deviceId }
            assertEquals(0, livingRoom.activeSessionCount())
            assertEquals(1, bedroom.activeSessionCount())

            // Cast to Bedroom TV and confirm only Bedroom TV received the cast
            runBlocking {
                val castResult = controller.castMedia(
                    TvRemoteCastRequest(
                        contentId = "tt1375666",
                        contentType = "movie",
                        videoId = "tt1375666",
                        title = "Inception",
                    ),
                )
                assertTrue(castResult.isSuccess && castResult.getOrThrow().ok)
            }
            assertTrue(bedroom.recordedCommands().any { it.contains(":cast:Inception") })
            assertTrue(livingRoom.recordedCommands().isEmpty())

            // Contract check over live HTTP: unknown command discriminator returns UNSUPPORTED_COMMAND
            // without invalidating the session
            runBlocking {
                val unknownResp = controller.sendCommand(TvRemoteCommand.Unknown("future_v2_gesture")).getOrThrow()
                assertFalse(unknownResp.ok)
                assertEquals(TvRemoteProtocol.ERROR_UNSUPPORTED_COMMAND, unknownResp.error)
                assertTrue(controller.state.value.isConnected)
                assertTrue(controller.sendPing().getOrThrow().ok)
            }

            controller.stop()
        } finally {
            livingRoom.close()
            bedroom.close()
        }
    }

    @Test
    fun guestTvOpenLanCastingShowsGuestNoticeAndLinkTvShortcutOverLiveHttp() {
        val guestTv = InProcessMockTvBackend(
            deviceId = "nuvio-tv-guest-01",
            serviceName = "NuvioTV-guest1",
            deviceName = "Guest Lounge TV",
            initialUserId = null,
            initialProfileId = 1,
            initialProfileName = "",
            lanPairingAllowed = true,
        )
        try {
            val discovered = MutableStateFlow<List<DiscoveredTvDevice>>(emptyList())
            val controller = TvRemoteController(
                discoveryFlowProvider = { discovered },
                transport = HttpTvRemoteTransport,
                clientIdProvider = { "nuvio-mobile-guest-e2e" },
                clientMetadataProvider = { DeviceClientMetadata("Pixel 9", "android") },
            )
            var linkTvClicked = false

            compose.setContent {
                MaterialTheme {
                    val state by controller.state.collectAsState()
                    TvRemoteControlOverlayContent(
                        visible = true,
                        connectionState = state,
                        onOpenSheet = { controller.openSheet() },
                        onCloseSheet = { controller.closeSheet() },
                        onToggleRouteToTv = { controller.setRoutePlaybackToTv(it) },
                        onPlayPause = { controller.togglePlayPause() },
                        onSeekTo = { controller.seekTo(it) },
                        onSeekBy = { controller.seekBy(it) },
                        onDisableSubtitles = { controller.disableSubtitles() },
                        onSelectSubtitle = { controller.selectSubtitle(it) },
                        onAdjustSubtitleOffset = { controller.adjustSubtitleOffset(it) },
                        onSetSubtitleOffset = { controller.setSubtitleOffset(it) },
                        onResetSubtitleOffset = { controller.resetSubtitleOffset() },
                        onRefreshState = { controller.refreshState() },
                        onDisconnect = { controller.disconnect() },
                        onReconnect = { controller.reconnectNow() },
                        onConnectDevice = { controller.connectToDevice(it) },
                        onOpenLinkTvUrl = { linkTvClicked = true },
                    )
                }
            }

            // Mobile is signed in, TV is NOT signed in (guest LAN mode)
            controller.start(userId = "user-e2e-ofek", profileId = 1)
            discovered.value = listOf(
                DiscoveredTvDevice(
                    serviceName = guestTv.serviceName,
                    host = "127.0.0.1",
                    port = guestTv.port,
                    deviceId = guestTv.deviceId,
                    deviceName = "Guest Lounge TV",
                    accountHash = "",
                    profileId = 1,
                    profileName = "",
                    isSignedIn = false,
                    lanPairingAllowed = true,
                ),
            )

            // Floating TV pill appears (unpaired, no silent auto-pair for guest TV)
            compose.waitUntil(timeoutMillis = 5_000L) {
                compose.onAllNodesWithContentDescription("Nuvio TV Remote").fetchSemanticsNodes().isNotEmpty()
            }
            assertFalse(controller.state.value.isConnected)
            compose.onNodeWithContentDescription("Nuvio TV Remote").performClick()

            // Unlinked screen shows guest cast status and Link button
            compose.waitUntil(timeoutMillis = 5_000L) {
                compose.onAllNodesWithText("Not signed in · Guest cast").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Link").performClick()

            // Connected in LAN mode with Guest TV header + watch progress sync notice + Sign in TV shortcut
            waitUntil(timeoutMs = 5_000L) { controller.state.value.isConnected }
            assertEquals(TvRemoteAuthMode.LAN, controller.state.value.pairedDevice?.authMode)
            assertFalse(controller.state.value.pairedDevice?.tvIsSignedIn ?: true)

            compose.waitUntil(timeoutMillis = 5_000L) {
                compose.onAllNodesWithText("Sign in TV").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Guest TV").assertIsDisplayed()
            compose.onNodeWithText("TV is not signed in — watch progress won't sync.").assertIsDisplayed()
            compose.onNodeWithText("Sign in TV").performClick()
            assertTrue(linkTvClicked)

            // Direct stream cast works against the signed-out guest TV
            runBlocking {
                val castResult = controller.castMedia(
                    TvRemoteCastRequest(
                        contentId = "tt0133093",
                        contentType = "movie",
                        videoId = "tt0133093",
                        title = "The Matrix",
                        streamUrl = "https://cdn.example/matrix.mkv",
                    ),
                )
                assertTrue(castResult.isSuccess && castResult.getOrThrow().ok)
            }
            assertTrue(guestTv.recordedCommands().any { it.contains(":cast:The Matrix") })

            controller.stop()
        } finally {
            guestTv.close()
        }
    }

    private fun waitUntil(timeoutMs: Long, condition: () -> Boolean) {
        runBlocking {
            val deadline = System.currentTimeMillis() + timeoutMs
            while (!condition()) {
                if (System.currentTimeMillis() >= deadline) {
                    throw AssertionError("Timed out after ${timeoutMs}ms waiting for condition")
                }
                delay(25)
            }
        }
    }

    private interface TestTvBackend : AutoCloseable {
        val port: Int
        val deviceId: String
        val serviceName: String
        fun updateIdentity(userId: String, profileId: Int, profileName: String)
        fun activeSessionCount(): Int
        fun recordedCommands(): List<String>
    }

    private fun startTvBackend(): TestTvBackend {
        val harnessCp = (System.getProperty("nuvio.tv.harness.cp") ?: System.getenv("NUVIO_TV_HARNESS_CP"))
            ?.takeIf { it.isNotBlank() }
        return if (harnessCp != null) {
            RealNuvioTvSubprocessBackend(harnessCp).also {
                println("[E2E] Started REAL NuvioTV TvRemoteHttpServer subprocess on 127.0.0.1:${it.port}")
            }
        } else {
            InProcessMockTvBackend().also {
                println("[E2E] Started standalone MockWebServer TV backend on 127.0.0.1:${it.port}")
            }
        }
    }

    private class RealNuvioTvSubprocessBackend(classpath: String) : TestTvBackend {
        private val process: Process = ProcessBuilder(
            "java",
            "-cp",
            classpath,
            "TvRemoteServerHarness",
            "nuvio-tv-e2e123456",
            "Living Room Shield TV",
            "user-e2e-ofek",
            "2",
            "Ofek",
        ).redirectErrorStream(true).start()

        private val reader = BufferedReader(InputStreamReader(process.inputStream))
        private val writer = BufferedWriter(OutputStreamWriter(process.outputStream))

        override val port: Int
        override val deviceId: String
        override val serviceName: String

        init {
            val ready = reader.readLine()
                ?: error("Real NuvioTV harness exited before printing READY")
            check(ready.startsWith("READY ")) { "Unexpected NuvioTV harness line: $ready" }
            val parts = ready.split(" ")
            port = parts[1].toInt()
            deviceId = parts[2]
            serviceName = parts[3]
        }

        @Synchronized
        private fun rpc(line: String): String {
            writer.write(line)
            writer.newLine()
            writer.flush()
            return reader.readLine() ?: error("NuvioTV harness closed stdout on: $line")
        }

        override fun updateIdentity(userId: String, profileId: Int, profileName: String) {
            val resp = rpc("IDENTITY|$userId|$profileId|$profileName")
            check(resp.startsWith("IDENTITY_OK")) { "Unexpected IDENTITY response: $resp" }
        }

        override fun activeSessionCount(): Int {
            val resp = rpc("SESSIONS")
            check(resp.startsWith("SESSIONS ")) { "Unexpected SESSIONS response: $resp" }
            return resp.removePrefix("SESSIONS ").trim().toInt()
        }

        override fun recordedCommands(): List<String> {
            val resp = rpc("COMMANDS")
            check(resp.startsWith("COMMANDS")) { "Unexpected COMMANDS response: $resp" }
            val body = resp.removePrefix("COMMANDS").trim()
            return if (body.isEmpty()) emptyList() else body.split(";")
        }

        override fun close() {
            runCatching { rpc("QUIT") }
            process.destroy()
        }
    }

    private class InProcessMockTvBackend(
        override val deviceId: String = "nuvio-tv-e2e123456",
        override val serviceName: String = "NuvioTV-123456",
        private val deviceName: String = "Living Room Shield TV",
        initialUserId: String? = "user-e2e-ofek",
        initialProfileId: Int = 2,
        initialProfileName: String = "Ofek",
        private val lanPairingAllowed: Boolean = true,
    ) : TestTvBackend {

        private data class Identity(val userId: String?, val profileId: Int, val profileName: String)

        private val identityRef = AtomicReference(Identity(initialUserId, initialProfileId, initialProfileName))
        private val stateRef = AtomicReference(TvRemotePlaybackState(isPlaying = false, screen = TvRemoteScreen.HOME))
        private val tokenRef = AtomicReference<String?>(null)
        private val tokenCounter = AtomicInteger(0)
        private val commands = CopyOnWriteArrayList<String>()

        private fun defaultSubtitles(selectedId: String?): List<TvRemoteSubtitleOption> = listOf(
            TvRemoteSubtitleOption("internal:0", TvRemoteSubtitleSource.INTERNAL, "English", "English", "SRT", trackIndex = 0, isSelected = selectedId == "internal:0"),
            TvRemoteSubtitleOption("addon:he-1", TvRemoteSubtitleSource.ADDON, "Hebrew", "Hebrew", "OpenSubtitles", url = "https://subs.example/he.srt", isSelected = selectedId == "addon:he-1"),
            TvRemoteSubtitleOption("addon:es-1", TvRemoteSubtitleSource.ADDON, "Spanish", "Spanish", "SubDL", url = "https://subs.example/es.srt", isSelected = selectedId == "addon:es-1"),
        )

        private val server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val id = identityRef.get()
                    val accountHash = id.userId?.takeIf { it.isNotBlank() }?.let(TvRemoteProtocol::accountHash).orEmpty()
                    val isSignedIn = !id.userId.isNullOrBlank()
                    val info = TvRemoteDeviceInfo(
                        deviceId = deviceId,
                        deviceName = deviceName,
                        appVersion = "1.0.0-e2e",
                        accountHash = accountHash,
                        profileId = id.profileId,
                        profileName = id.profileName,
                        isSignedIn = isSignedIn,
                        lanPairingAllowed = lanPairingAllowed,
                    )
                    return when (request.target) {
                        "/remote/info" -> okJson(TvRemoteProtocol.json.encodeToString(info))
                        "/remote/pair" -> {
                            val req = TvRemoteProtocol.json.decodeFromString<TvRemotePairRequest>(
                                request.body?.utf8().orEmpty(),
                            )
                            val authMode = when (req.authMode) {
                                TvRemoteAuthMode.ACCOUNT -> {
                                    val signedInUserId = id.userId?.takeIf { it.isNotBlank() }
                                        ?: return jsonResponse(403, TvRemoteProtocol.json.encodeToString(TvRemotePairResponse(ok = false, error = "tv_not_signed_in")))
                                    if (req.profileId != id.profileId) {
                                        return jsonResponse(403, TvRemoteProtocol.json.encodeToString(TvRemotePairResponse(ok = false, error = "profile_mismatch")))
                                    }
                                    val expected = TvRemoteProtocol.pairingProof(signedInUserId, id.profileId, deviceId, req.clientId, req.nonce)
                                    if (req.proof != expected) {
                                        return jsonResponse(403, TvRemoteProtocol.json.encodeToString(TvRemotePairResponse(ok = false, error = "identity_mismatch")))
                                    }
                                    TvRemoteAuthMode.ACCOUNT
                                }
                                TvRemoteAuthMode.LAN -> {
                                    if (!lanPairingAllowed) {
                                        return jsonResponse(403, TvRemoteProtocol.json.encodeToString(TvRemotePairResponse(ok = false, error = TvRemoteProtocol.ERROR_LAN_PAIRING_DISABLED)))
                                    }
                                    TvRemoteAuthMode.LAN
                                }
                                TvRemoteAuthMode.UNKNOWN -> {
                                    return jsonResponse(400, TvRemoteProtocol.json.encodeToString(TvRemotePairResponse(ok = false, error = "unsupported_auth_mode")))
                                }
                            }
                            val token = "tok-${tokenCounter.incrementAndGet()}"
                            tokenRef.set(token)
                            okJson(TvRemoteProtocol.json.encodeToString(TvRemotePairResponse(ok = true, sessionToken = token, authMode = authMode, tv = info, state = stateRef.get())))
                        }
                        "/remote/state" -> {
                            val token = request.headers[TvRemoteProtocol.TOKEN_HEADER]
                            if (token == null || token != tokenRef.get()) {
                                jsonResponse(401, TvRemoteProtocol.json.encodeToString(TvRemoteStateResponse(ok = false, error = "unauthorized")))
                            } else {
                                okJson(TvRemoteProtocol.json.encodeToString(TvRemoteStateResponse(ok = true, tv = info, state = stateRef.get())))
                            }
                        }
                        "/remote/command" -> {
                            val token = request.headers[TvRemoteProtocol.TOKEN_HEADER]
                            if (token == null || token != tokenRef.get()) {
                                return jsonResponse(401, TvRemoteProtocol.json.encodeToString(TvRemoteCommandResponse(ok = false, error = "unauthorized")))
                            }
                            val req = TvRemoteProtocol.json.decodeFromString(
                                TvRemoteCommandRequest.serializer(),
                                request.body?.utf8().orEmpty(),
                            )
                            val cur = stateRef.get()
                            val resp = when (val command = req.command) {
                                is TvRemoteCommand.CastMedia -> {
                                    val cast = requireNotNull(command.media)
                                    val ep = if (cast.season != null && cast.episode != null) {
                                        "S${cast.season} · E${cast.episode}" + (cast.episodeTitle?.let { " — $it" }.orEmpty())
                                    } else {
                                        null
                                    }
                                    val next = TvRemotePlaybackState(
                                        isPlaying = true,
                                        screen = TvRemoteScreen.PLAYER,
                                        activeTitle = cast.title,
                                        subtitleTitle = ep,
                                        contentId = cast.contentId,
                                        contentType = cast.contentType,
                                        season = cast.season,
                                        episode = cast.episode,
                                        positionMs = 60_000L,
                                        durationMs = 5_400_000L,
                                        subtitleOffsetMs = 0,
                                        subtitlesOff = false,
                                        activeSubtitleLabel = "English · SRT",
                                        subtitles = defaultSubtitles("internal:0"),
                                    )
                                    stateRef.set(next)
                                    commands += "mobile:cast:${cast.title}"
                                    TvRemoteCommandResponse(ok = true, commandId = req.commandId, type = command.wireType, message = "casting", state = next)
                                }
                                is TvRemoteCommand.PlayPause -> {
                                    val next = cur.copy(isPlaying = command.paused?.let { !it } ?: !cur.isPlaying)
                                    stateRef.set(next)
                                    commands += "mobile:play_pause:${next.isPlaying}"
                                    TvRemoteCommandResponse(ok = true, commandId = req.commandId, type = command.wireType, message = "toggled", state = next)
                                }
                                is TvRemoteCommand.Seek -> {
                                    val nextPos = (command.positionMs ?: (cur.positionMs + (command.deltaMs ?: 0L))).coerceAtLeast(0L)
                                    val next = cur.copy(positionMs = nextPos)
                                    stateRef.set(next)
                                    commands += "mobile:seek:$nextPos"
                                    TvRemoteCommandResponse(ok = true, commandId = req.commandId, type = command.wireType, message = "seeked", state = next)
                                }
                                is TvRemoteCommand.SelectSubtitle -> {
                                    val selectedId = when (command.source) {
                                        TvRemoteSubtitleSource.INTERNAL -> "internal:${command.trackIndex}"
                                        TvRemoteSubtitleSource.ADDON -> command.id
                                        TvRemoteSubtitleSource.OFF, TvRemoteSubtitleSource.UNKNOWN -> null
                                    }
                                    val subs = defaultSubtitles(selectedId)
                                    val active = subs.firstOrNull { it.isSelected }
                                    val next = cur.copy(
                                        subtitlesOff = active == null,
                                        activeSubtitleLabel = active?.let { "${it.label} · ${it.detail}" },
                                        subtitles = subs,
                                    )
                                    stateRef.set(next)
                                    commands += "mobile:select_subtitle:${selectedId ?: "off"}"
                                    TvRemoteCommandResponse(ok = true, commandId = req.commandId, type = command.wireType, message = "ok", state = next)
                                }
                                is TvRemoteCommand.SetSubtitleOffset -> {
                                    val nextOffset = when {
                                        command.reset -> 0
                                        command.deltaMs != null -> cur.subtitleOffsetMs + command.deltaMs
                                        command.offsetMs != null -> command.offsetMs
                                        else -> cur.subtitleOffsetMs
                                    }
                                    val next = cur.copy(subtitleOffsetMs = nextOffset)
                                    stateRef.set(next)
                                    commands += "mobile:offset:$nextOffset"
                                    TvRemoteCommandResponse(ok = true, commandId = req.commandId, type = command.wireType, message = "${nextOffset}ms", state = next)
                                }
                                is TvRemoteCommand.Unknown -> {
                                    TvRemoteCommandResponse(
                                        ok = false,
                                        commandId = req.commandId,
                                        type = command.rawType,
                                        error = TvRemoteProtocol.ERROR_UNSUPPORTED_COMMAND,
                                        state = cur,
                                    )
                                }
                                TvRemoteCommand.Ping -> TvRemoteCommandResponse(ok = true, commandId = req.commandId, type = command.wireType, message = "pong", state = cur)
                                else -> TvRemoteCommandResponse(ok = true, commandId = req.commandId, type = command.wireType, message = "ok", state = cur)
                            }
                            okJson(TvRemoteProtocol.json.encodeToString(resp))
                        }
                        "/remote/unpair" -> {
                            tokenRef.set(null)
                            okJson(TvRemoteProtocol.json.encodeToString(TvRemoteUnpairResponse(ok = true)))
                        }
                        else -> jsonResponse(404, "{}")
                    }
                }
            }
            start()
        }

        override val port: Int = server.port

        override fun updateIdentity(userId: String, profileId: Int, profileName: String) {
            identityRef.set(Identity(userId, profileId, profileName))
            tokenRef.set(null)
        }

        override fun activeSessionCount(): Int = if (tokenRef.get() != null) 1 else 0

        override fun recordedCommands(): List<String> = commands.toList()

        override fun close() = server.close()

        private fun okJson(body: String) = jsonResponse(200, body)

        private fun jsonResponse(code: Int, body: String) = MockResponse(code = code, body = body)
    }
}
