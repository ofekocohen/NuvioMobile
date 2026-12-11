package com.nuvio.app.features.remote

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Toc
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Replay30
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SubtitlesOff
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.nuvio.app.core.ui.Chip
import com.nuvio.app.core.ui.NuvioActionLabel
import com.nuvio.app.core.ui.NuvioBottomSheetDivider
import com.nuvio.app.core.ui.NuvioIconActionButton
import com.nuvio.app.core.ui.NuvioInputField
import com.nuvio.app.core.ui.NuvioLoadingIndicator
import com.nuvio.app.core.ui.NuvioPrimaryButton
import com.nuvio.app.core.ui.NuvioSectionLabel
import com.nuvio.app.core.ui.NuvioSurfaceCard
import com.nuvio.app.core.ui.NuvioToastController
import com.nuvio.app.core.ui.NuvioTokens
import com.nuvio.app.core.ui.PlatformBackHandler
import com.nuvio.app.core.ui.Slider as NuvioSlider
import com.nuvio.app.core.ui.nuvio
import com.nuvio.app.features.player.AvailableLanguageOptions
import com.nuvio.app.features.player.PlayerSettingsRepository
import com.nuvio.app.features.player.SubtitleLanguageOption
import com.nuvio.app.features.player.normalizeLanguageCode
import com.nuvio.app.features.profiles.AvatarCatalogItem
import com.nuvio.app.features.profiles.AvatarRepository
import com.nuvio.app.features.profiles.NuvioProfile
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.profiles.avatarImageUrl
import com.nuvio.app.features.profiles.parseHexColor
import com.nuvio.app.features.settings.SettingsGroup
import com.nuvio.app.features.settings.SettingsSwitchRow
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.roundToInt

private val ConnectedGreen = Color(0xFF4ADE80)
private val DisconnectedGray = Color(0xFF9CA3AF)
private val GlassPillBaseColor = Color(0xFF1C1C1E)
private val PlaybackSpeedOptions = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
private val AudioAmpOptions = listOf(0, 3, 6, 10, 15)
private val NightModeOptions = listOf(
    TvRemoteNightMode.OFF to "Off",
    TvRemoteNightMode.LIGHT to "Light",
    TvRemoteNightMode.MEDIUM to "Medium",
    TvRemoteNightMode.STRONG to "Strong",
)

private enum class ExpandedRemoteCategory {
    Subtitles,
    Audio,
    Sources,
    Episodes,
    Chapters,
    Speed,
    Display,
    WatchParty,
}

val LocalTvRemoteController = staticCompositionLocalOf<TvRemoteSessionController> { TvRemoteRepository }

@Composable
internal fun TvRemoteControlOverlay(
    visible: Boolean,
    hazeState: HazeState? = null,
    controller: TvRemoteSessionController = LocalTvRemoteController.current,
    onBrowseSourcesForCurrentTvMedia: ((TvRemotePlaybackState) -> Unit)? = null,
    onOpenLinkTvUrl: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val connectionState by controller.state.collectAsStateWithLifecycle()
    val playerSettings by remember {
        PlayerSettingsRepository.ensureLoaded()
        PlayerSettingsRepository.uiState
    }.collectAsStateWithLifecycle()
    val profileState by ProfileRepository.state.collectAsStateWithLifecycle()
    val avatars by AvatarRepository.avatars.collectAsStateWithLifecycle()

    val preferredLanguageCodes = remember(
        playerSettings.preferredSubtitleLanguage,
        playerSettings.secondaryPreferredSubtitleLanguage,
    ) {
        buildList {
            normalizeConfiguredSubtitleLanguage(playerSettings.preferredSubtitleLanguage)?.let(::add)
            normalizeConfiguredSubtitleLanguage(playerSettings.secondaryPreferredSubtitleLanguage)
                ?.takeIf { it !in this }
                ?.let(::add)
        }
    }

    TvRemoteControlOverlayContent(
        visible = visible,
        connectionState = connectionState,
        hazeState = hazeState,
        preferredSubtitleLanguageCodes = preferredLanguageCodes,
        profiles = profileState.profiles,
        avatars = avatars,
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
        onSelectAudioTrack = { controller.selectAudioTrack(it) },
        onAdjustAudioDelay = { controller.adjustAudioDelay(it) },
        onResetAudioDelay = { controller.resetAudioDelay() },
        onSetAudioAmp = { controller.setAudioAmplification(it) },
        onSetNightMode = { controller.setNightMode(it) },
        onSetPlaybackSpeed = { controller.setPlaybackSpeed(it) },
        onSelectChapter = { controller.selectChapter(it) },
        onSkipChapter = { controller.skipChapter(it) },
        onToggleAspectRatio = { controller.toggleAspectRatio() },
        onSwitchEngine = { controller.switchEngine() },
        onToggleStreamInfo = { controller.toggleStreamInfo() },
        onToggleStatsHud = { controller.toggleStatsHud() },
        onSkipIntro = { controller.skipIntro() },
        onPlayNextEpisode = { controller.playNextEpisode() },
        onSelectEpisode = { videoId, season, episode -> controller.selectEpisode(videoId, season, episode) },
        onOpenTvPanel = { controller.openTvPanel(it) },
        onActivateProfile = { controller.activateProfile(it) },
        onBrowseSourcesOnPhone = onBrowseSourcesForCurrentTvMedia,
        onOpenLinkTvUrl = onOpenLinkTvUrl,
        onRefreshState = { controller.refreshState() },
        onDisconnect = { controller.disconnect() },
        onReconnect = { controller.reconnectNow() },
        onConnectDevice = { controller.connectToDevice(it) },
        modifier = modifier,
    )
}

@Composable
internal fun TvRemoteControlOverlayContent(
    visible: Boolean,
    connectionState: TvRemoteConnectionState,
    onOpenSheet: () -> Unit,
    onCloseSheet: () -> Unit,
    onToggleRouteToTv: (Boolean) -> Unit,
    onPlayPause: suspend () -> Result<TvRemoteCommandResponse>,
    onSeekTo: suspend (Long) -> Result<TvRemoteCommandResponse>,
    onSeekBy: suspend (Long) -> Result<TvRemoteCommandResponse>,
    onDisableSubtitles: suspend () -> Result<TvRemoteCommandResponse>,
    onSelectSubtitle: suspend (TvRemoteSubtitleOption) -> Result<TvRemoteCommandResponse>,
    onAdjustSubtitleOffset: suspend (Int) -> Result<TvRemoteCommandResponse>,
    onSetSubtitleOffset: suspend (Int) -> Result<TvRemoteCommandResponse>,
    onResetSubtitleOffset: suspend () -> Result<TvRemoteCommandResponse>,
    onRefreshState: suspend () -> Result<TvRemoteStateResponse>,
    onDisconnect: () -> Unit,
    onReconnect: () -> Unit = {},
    onConnectDevice: (DiscoveredTvDevice) -> Unit = { onReconnect() },
    onSelectAudioTrack: suspend (Int) -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onAdjustAudioDelay: suspend (Int) -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onResetAudioDelay: suspend () -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onSetAudioAmp: suspend (Int) -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onSetNightMode: suspend (TvRemoteNightMode) -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onSetPlaybackSpeed: suspend (Float) -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onSelectChapter: suspend (Int) -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onSkipChapter: suspend (Boolean) -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onToggleAspectRatio: suspend () -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onSwitchEngine: suspend () -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onToggleStreamInfo: suspend () -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onToggleStatsHud: suspend () -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onSkipIntro: suspend () -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onPlayNextEpisode: suspend () -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onSelectEpisode: suspend (String, Int, Int) -> Result<TvRemoteCommandResponse> = { _, _, _ -> Result.failure(UnsupportedOperationException()) },
    onOpenTvPanel: suspend (TvRemotePanel) -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onActivateProfile: suspend (Int?) -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onBrowseSourcesOnPhone: ((TvRemotePlaybackState) -> Unit)? = null,
    onOpenLinkTvUrl: (() -> Unit)? = null,
    preferredSubtitleLanguageCodes: List<String> = emptyList(),
    profiles: List<NuvioProfile> = emptyList(),
    avatars: List<AvatarCatalogItem> = emptyList(),
    hazeState: HazeState? = null,
    modifier: Modifier = Modifier,
) {
    val tokens = MaterialTheme.nuvio
    val paired = connectionState.pairedDevice
    val hasDiscoverableTv = paired != null || connectionState.discoveredDevices.isNotEmpty()
    val showFullScreenRemote = connectionState.isSheetOpen && hasDiscoverableTv
    val haptic = LocalHapticFeedback.current

    Box(modifier = modifier) {
        AnimatedVisibility(
            visible = visible && hasDiscoverableTv && !showFullScreenRemote,
            enter = fadeIn() + scaleIn(initialScale = 0.88f),
            exit = fadeOut() + scaleOut(targetScale = 0.88f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 2.dp, end = 16.dp),
        ) {
            TvRemoteFloatingPill(
                paired = paired,
                hazeState = hazeState,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenSheet()
                },
            )
        }

        AnimatedVisibility(
            visible = showFullScreenRemote,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            PlatformBackHandler(enabled = true) {
                onCloseSheet()
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(tokens.colors.background)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                if (paired != null) {
                    TvRemoteSheetBody(
                        paired = paired,
                        connectionState = connectionState,
                        preferredSubtitleLanguageCodes = preferredSubtitleLanguageCodes,
                        profiles = profiles,
                        avatars = avatars,
                        onToggleRouteToTv = onToggleRouteToTv,
                        onPlayPause = onPlayPause,
                        onSeekTo = onSeekTo,
                        onSeekBy = onSeekBy,
                        onDisableSubtitles = onDisableSubtitles,
                        onSelectSubtitle = onSelectSubtitle,
                        onAdjustSubtitleOffset = onAdjustSubtitleOffset,
                        onSetSubtitleOffset = onSetSubtitleOffset,
                        onResetSubtitleOffset = onResetSubtitleOffset,
                        onSelectAudioTrack = onSelectAudioTrack,
                        onAdjustAudioDelay = onAdjustAudioDelay,
                        onResetAudioDelay = onResetAudioDelay,
                        onSetAudioAmp = onSetAudioAmp,
                        onSetNightMode = onSetNightMode,
                        onSetPlaybackSpeed = onSetPlaybackSpeed,
                        onSelectChapter = onSelectChapter,
                        onSkipChapter = onSkipChapter,
                        onToggleAspectRatio = onToggleAspectRatio,
                        onSwitchEngine = onSwitchEngine,
                        onToggleStreamInfo = onToggleStreamInfo,
                        onToggleStatsHud = onToggleStatsHud,
                        onSkipIntro = onSkipIntro,
                        onPlayNextEpisode = onPlayNextEpisode,
                        onSelectEpisode = onSelectEpisode,
                        onOpenTvPanel = onOpenTvPanel,
                        onActivateProfile = onActivateProfile,
                        onBrowseSourcesOnPhone = onBrowseSourcesOnPhone,
                        onOpenLinkTvUrl = onOpenLinkTvUrl,
                        onRefreshState = onRefreshState,
                        onDisconnect = onDisconnect,
                        onClose = onCloseSheet,
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .imePadding(),
                    )
                } else {
                    TvRemoteUnlinkedScreen(
                        discoveredDevices = connectionState.discoveredDevices,
                        activeProfileId = connectionState.activeProfileId,
                        isMobileSignedIn = connectionState.isMobileSignedIn,
                        mobileAccountHash = connectionState.mobileAccountHash,
                        isConnecting = connectionState.isSendingCommand,
                        lastSummary = connectionState.lastCommandSummary,
                        lastError = connectionState.lastError,
                        profiles = profiles,
                        avatars = avatars,
                        onConnectDevice = onConnectDevice,
                        onReconnect = onReconnect,
                        onClose = onCloseSheet,
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .imePadding(),
                    )
                }
            }
        }
    }
}

@Composable
private fun TvRemoteFloatingPill(
    paired: PairedTvDevice?,
    hazeState: HazeState?,
    onClick: () -> Unit,
) {
    val isConnected = paired != null
    val isPlaying = paired?.state?.isPlaying == true
    val dotColor = if (isConnected) ConnectedGreen else DisconnectedGray
    val shape = RoundedCornerShape(999.dp)

    Box(
        modifier = Modifier
            .clip(shape)
            .then(
                if (hazeState != null) {
                    Modifier.hazeEffect(state = hazeState) {
                        blurRadius = 24.dp
                        backgroundColor = GlassPillBaseColor
                        tints = listOf(HazeTint(Color.Transparent))
                        noiseFactor = 0f
                    }
                } else {
                    Modifier
                },
            )
            .drawWithCache {
                val fill = GlassPillBaseColor.copy(alpha = if (hazeState != null) 0.55f else 0.78f)
                val topRimColor = if (isConnected) {
                    ConnectedGreen.copy(alpha = 0.36f)
                } else {
                    Color.White.copy(alpha = 0.27f)
                }
                val edge = Brush.verticalGradient(
                    listOf(topRimColor, Color.White.copy(alpha = 0.04f)),
                )
                val strokeWidth = 0.85.dp.toPx()
                onDrawBehind {
                    drawRect(fill)
                    drawRoundRect(
                        brush = edge,
                        topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f),
                        size = Size(size.width - strokeWidth, size.height - strokeWidth),
                        cornerRadius = CornerRadius((size.height - strokeWidth) / 2f),
                        style = Stroke(strokeWidth),
                    )
                }
            }
            .semantics { contentDescription = "Nuvio TV Remote" }
            .clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Icon(
                imageVector = Icons.Filled.Tv,
                contentDescription = null,
                tint = if (isConnected) Color.White else Color.White.copy(alpha = 0.72f),
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = when {
                    !isConnected -> "TV"
                    isPlaying -> "TV · Playing"
                    else -> "TV"
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (isConnected) Color.White else Color.White.copy(alpha = 0.72f),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ProfileAvatarBadge(
    profileId: Int?,
    profileName: String,
    profiles: List<NuvioProfile>,
    avatars: List<AvatarCatalogItem>,
    size: Dp = 18.dp,
) {
    val matchedProfile = remember(profileId, profileName, profiles) {
        profiles.firstOrNull { profileId != null && it.profileIndex == profileId }
            ?: profiles.firstOrNull { profileName.isNotBlank() && it.name.equals(profileName, ignoreCase = true) }
    }
    val imageUrl = remember(matchedProfile, avatars) {
        matchedProfile?.avatarUrl?.takeIf { it.isNotBlank() }
            ?: matchedProfile?.avatarId?.let { id ->
                avatars.firstOrNull { it.id == id }?.let(::avatarImageUrl)
            }
    }
    val bgColor = remember(matchedProfile) {
        matchedProfile?.avatarColorHex?.let(::parseHexColor) ?: Color(0xFF1E88E5)
    }
    val initial = (matchedProfile?.name?.ifBlank { profileName } ?: profileName)
        .trim()
        .firstOrNull()
        ?.uppercaseChar()
        ?.toString()
        ?: "?"

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(bgColor),
    ) {
        if (imageUrl != null) {
            AsyncImage(
                model = imageUrl,
                contentDescription = profileName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape),
            )
        } else {
            Text(
                text = initial,
                fontSize = (size.value * 0.52f).sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun NuvioSecondaryActionButton(
    text: String,
    icon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = tokens.shapes.compactCard,
        color = tokens.colors.surfaceCard,
        contentColor = if (enabled) tokens.colors.textPrimary else tokens.colors.textDisabled,
        border = BorderStroke(
            width = tokens.borders.thin,
            color = if (enabled) tokens.colors.borderStrong else tokens.colors.borderDefault,
        ),
        modifier = modifier.height(NuvioTokens.Space.s40 + NuvioTokens.Space.s4),
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = NuvioTokens.Space.s14),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (enabled) tokens.colors.textPrimary else tokens.colors.textDisabled,
                    modifier = Modifier.size(tokens.icons.sm + NuvioTokens.Space.s2),
                )
                Spacer(Modifier.width(NuvioTokens.Space.s8))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = if (enabled) tokens.colors.textPrimary else tokens.colors.textDisabled,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (trailingIcon != null) {
                Spacer(Modifier.width(NuvioTokens.Space.s6))
                Icon(
                    imageVector = trailingIcon,
                    contentDescription = null,
                    tint = if (enabled) tokens.colors.textPrimary else tokens.colors.textDisabled,
                    modifier = Modifier.size(tokens.icons.sm + NuvioTokens.Space.s2),
                )
            }
        }
    }
}

@Composable
private fun RemoteErrorBanner(error: String) {
    val tokens = MaterialTheme.nuvio
    Surface(
        shape = tokens.shapes.compactCard,
        color = tokens.colors.danger.copy(alpha = 0.14f),
        border = BorderStroke(tokens.borders.thin, tokens.colors.danger.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = friendlyRemoteError(error),
            style = MaterialTheme.typography.bodySmall,
            color = tokens.colors.danger,
            modifier = Modifier.padding(horizontal = NuvioTokens.Space.s14, vertical = NuvioTokens.Space.s10),
        )
    }
}

@Composable
private fun TvRemoteUnlinkedScreen(
    discoveredDevices: List<DiscoveredTvDevice>,
    activeProfileId: Int?,
    isMobileSignedIn: Boolean,
    mobileAccountHash: String,
    isConnecting: Boolean,
    lastSummary: String?,
    lastError: String?,
    profiles: List<NuvioProfile>,
    avatars: List<AvatarCatalogItem>,
    onConnectDevice: (DiscoveredTvDevice) -> Unit,
    onReconnect: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = MaterialTheme.nuvio
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = tokens.spacing.screenHorizontal, vertical = tokens.spacing.screenTop),
        verticalArrangement = Arrangement.spacedBy(tokens.spacing.listGap),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            NuvioIconActionButton(
                icon = Icons.Default.KeyboardArrowDown,
                contentDescription = "Close TV Remote",
                tint = tokens.colors.textPrimary,
                onClick = onClose,
            )
            Spacer(Modifier.width(NuvioTokens.Space.s4))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "TV Remote",
                    style = MaterialTheme.typography.titleLarge,
                    color = tokens.colors.textPrimary,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s6),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(DisconnectedGray),
                    )
                    Text(
                        text = lastSummary?.takeIf { it.isNotBlank() } ?: "Not linked",
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        NuvioSectionLabel(
            text = "AVAILABLE TVS ON YOUR WI-FI",
            modifier = Modifier.padding(horizontal = NuvioTokens.Space.s4),
        )

        SettingsGroup(isTablet = false) {
            Column(
                verticalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s10),
                modifier = Modifier.padding(tokens.spacing.cardPaddingCompact),
            ) {
                if (discoveredDevices.isEmpty()) {
                    Text(
                        text = "No Nuvio TV devices found right now. Make sure Nuvio is open on your TV on the same Wi-Fi.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.colors.textMuted,
                    )
                    NuvioSecondaryActionButton(
                        text = "Try reconnecting",
                        icon = Icons.Default.Refresh,
                        enabled = !isConnecting,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onReconnect,
                    )
                } else {
                    discoveredDevices.forEachIndexed { index, device ->
                        if (index > 0) {
                            NuvioBottomSheetDivider()
                        }
                        val sameAccount = isMobileSignedIn &&
                            device.accountHash.isNotBlank() &&
                            device.accountHash.equals(mobileAccountHash, ignoreCase = true)
                        val profileLabel = device.profileName.ifBlank {
                            if (device.isSignedIn) device.profileId?.let { "Profile #$it" }.orEmpty() else ""
                        }
                        val isDifferentProfile = sameAccount &&
                            activeProfileId != null &&
                            device.profileId != null &&
                            device.profileId != activeProfileId
                        val statusText = when {
                            sameAccount && isDifferentProfile && profileLabel.isNotBlank() ->
                                "$profileLabel · Different profile"
                            sameAccount && profileLabel.isNotBlank() ->
                                profileLabel
                            !device.isSignedIn ->
                                "Not signed in · Guest cast"
                            isMobileSignedIn ->
                                "Different account · Guest cast"
                            profileLabel.isNotBlank() ->
                                "$profileLabel · Guest cast"
                            else ->
                                "Guest cast"
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = NuvioTokens.Space.s4),
                        ) {
                            Surface(
                                modifier = Modifier.size(NuvioTokens.Space.s40),
                                color = tokens.colors.accent.copy(alpha = tokens.opacity.pressed),
                                shape = tokens.shapes.compactCard,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Tv,
                                        contentDescription = null,
                                        tint = tokens.colors.accent,
                                        modifier = Modifier.size(tokens.icons.md),
                                    )
                                }
                            }
                            Spacer(Modifier.width(NuvioTokens.Space.s12))
                            Column(
                                verticalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s3),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = device.deviceName.ifBlank { device.serviceName },
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = tokens.colors.textPrimary,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s6),
                                ) {
                                    if (sameAccount && profileLabel.isNotBlank()) {
                                        ProfileAvatarBadge(
                                            profileId = device.profileId,
                                            profileName = profileLabel,
                                            profiles = profiles,
                                            avatars = avatars,
                                            size = 16.dp,
                                        )
                                    }
                                    Text(
                                        text = statusText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = tokens.colors.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Spacer(Modifier.width(NuvioTokens.Space.s10))
                            Surface(
                                onClick = { onConnectDevice(device) },
                                enabled = !isConnecting,
                                shape = tokens.shapes.button,
                                color = tokens.colors.accent,
                                contentColor = tokens.colors.onAccent,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s6),
                                    modifier = Modifier.padding(
                                        horizontal = NuvioTokens.Space.s14,
                                        vertical = NuvioTokens.Space.s10,
                                    ),
                                ) {
                                    if (isConnecting) {
                                        NuvioLoadingIndicator(
                                            color = tokens.colors.onAccent,
                                            size = NuvioTokens.Space.s16,
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.Link,
                                            contentDescription = null,
                                            tint = tokens.colors.onAccent,
                                            modifier = Modifier.size(tokens.icons.sm),
                                        )
                                    }
                                    Text(
                                        text = "Link",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = tokens.colors.onAccent,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        lastError?.let { RemoteErrorBanner(it) }
    }
}

@Composable
internal fun TvRemoteSheetBody(
    paired: PairedTvDevice,
    connectionState: TvRemoteConnectionState,
    onToggleRouteToTv: (Boolean) -> Unit,
    onPlayPause: suspend () -> Result<TvRemoteCommandResponse>,
    onSeekTo: suspend (Long) -> Result<TvRemoteCommandResponse>,
    onSeekBy: suspend (Long) -> Result<TvRemoteCommandResponse>,
    onDisableSubtitles: suspend () -> Result<TvRemoteCommandResponse>,
    onSelectSubtitle: suspend (TvRemoteSubtitleOption) -> Result<TvRemoteCommandResponse>,
    onAdjustSubtitleOffset: suspend (Int) -> Result<TvRemoteCommandResponse>,
    onSetSubtitleOffset: suspend (Int) -> Result<TvRemoteCommandResponse>,
    onResetSubtitleOffset: suspend () -> Result<TvRemoteCommandResponse>,
    onRefreshState: suspend () -> Result<TvRemoteStateResponse>,
    onDisconnect: () -> Unit,
    onClose: (() -> Unit)? = null,
    onSelectAudioTrack: suspend (Int) -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onAdjustAudioDelay: suspend (Int) -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onResetAudioDelay: suspend () -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onSetAudioAmp: suspend (Int) -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onSetNightMode: suspend (TvRemoteNightMode) -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onSetPlaybackSpeed: suspend (Float) -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onSelectChapter: suspend (Int) -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onSkipChapter: suspend (Boolean) -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onToggleAspectRatio: suspend () -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onSwitchEngine: suspend () -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onToggleStreamInfo: suspend () -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onToggleStatsHud: suspend () -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onSkipIntro: suspend () -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onPlayNextEpisode: suspend () -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onSelectEpisode: suspend (String, Int, Int) -> Result<TvRemoteCommandResponse> = { _, _, _ -> Result.failure(UnsupportedOperationException()) },
    onOpenTvPanel: suspend (TvRemotePanel) -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onActivateProfile: suspend (Int?) -> Result<TvRemoteCommandResponse> = { Result.failure(UnsupportedOperationException()) },
    onBrowseSourcesOnPhone: ((TvRemotePlaybackState) -> Unit)? = null,
    onOpenLinkTvUrl: (() -> Unit)? = null,
    preferredSubtitleLanguageCodes: List<String> = emptyList(),
    profiles: List<NuvioProfile> = emptyList(),
    avatars: List<AvatarCatalogItem> = emptyList(),
    modifier: Modifier = Modifier,
) {
    val tokens = MaterialTheme.nuvio
    val coroutineScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val tvState = paired.state
    val isActivelyPlayingScreen = tvState.screen == TvRemoteScreen.PLAYER

    val mobileProfileName = remember(connectionState.activeProfileId, profiles) {
        profiles.firstOrNull { it.profileIndex == connectionState.activeProfileId }?.name
            ?.takeIf { it.isNotBlank() }
    }

    // All categories start collapsed; only one expanded at a time for a tidy controller
    var expandedCategory by remember(tvState.contentId, tvState.season, tvState.episode) {
        mutableStateOf<ExpandedRemoteCategory?>(null)
    }
    var showSubtitlePickerView by remember(tvState.contentId, tvState.season, tvState.episode) {
        mutableStateOf(false)
    }

    val latestOnPlayPause by rememberUpdatedState(onPlayPause)
    val latestOnSeekTo by rememberUpdatedState(onSeekTo)
    val latestOnSeekBy by rememberUpdatedState(onSeekBy)
    val latestOnDisableSubtitles by rememberUpdatedState(onDisableSubtitles)
    val latestOnSelectSubtitle by rememberUpdatedState(onSelectSubtitle)
    val latestOnAdjustSubtitleOffset by rememberUpdatedState(onAdjustSubtitleOffset)
    val latestOnSetSubtitleOffset by rememberUpdatedState(onSetSubtitleOffset)
    val latestOnResetSubtitleOffset by rememberUpdatedState(onResetSubtitleOffset)
    val latestOnRefreshState by rememberUpdatedState(onRefreshState)
    val latestOnSelectAudioTrack by rememberUpdatedState(onSelectAudioTrack)
    val latestOnAdjustAudioDelay by rememberUpdatedState(onAdjustAudioDelay)
    val latestOnResetAudioDelay by rememberUpdatedState(onResetAudioDelay)
    val latestOnSetAudioAmp by rememberUpdatedState(onSetAudioAmp)
    val latestOnSetNightMode by rememberUpdatedState(onSetNightMode)
    val latestOnSetPlaybackSpeed by rememberUpdatedState(onSetPlaybackSpeed)
    val latestOnSelectChapter by rememberUpdatedState(onSelectChapter)
    val latestOnSkipChapter by rememberUpdatedState(onSkipChapter)
    val latestOnToggleAspectRatio by rememberUpdatedState(onToggleAspectRatio)
    val latestOnSwitchEngine by rememberUpdatedState(onSwitchEngine)
    val latestOnToggleStreamInfo by rememberUpdatedState(onToggleStreamInfo)
    val latestOnToggleStatsHud by rememberUpdatedState(onToggleStatsHud)
    val latestOnSkipIntro by rememberUpdatedState(onSkipIntro)
    val latestOnPlayNextEpisode by rememberUpdatedState(onPlayNextEpisode)
    val latestOnSelectEpisode by rememberUpdatedState(onSelectEpisode)
    val latestOnOpenTvPanel by rememberUpdatedState(onOpenTvPanel)
    val latestOnActivateProfile by rememberUpdatedState(onActivateProfile)

    val runAction: (suspend () -> Result<TvRemoteCommandResponse>) -> Unit = remember(coroutineScope) {
        { block ->
            coroutineScope.launch {
                val result = block()
                result.onSuccess { response ->
                    if (!response.ok) {
                        NuvioToastController.show(friendlyRemoteError(response.error))
                    }
                }.onFailure { error ->
                    NuvioToastController.show(error.message ?: "TV unreachable")
                }
            }
        }
    }

    // Dedicated full-height searchable Subtitle Picker sub-view
    if (showSubtitlePickerView && isActivelyPlayingScreen) {
        PlatformBackHandler(enabled = true) {
            showSubtitlePickerView = false
        }
        SubtitlePickerSubView(
            state = tvState,
            preferredLanguageCodes = preferredSubtitleLanguageCodes,
            onBack = { showSubtitlePickerView = false },
            onDisableSubtitles = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                runAction { latestOnDisableSubtitles() }
            },
            onSelectSubtitle = { option ->
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                runAction { latestOnSelectSubtitle(option) }
                showSubtitlePickerView = false
            },
            modifier = modifier,
        )
        return
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = tokens.spacing.screenHorizontal, vertical = tokens.spacing.screenTop),
        verticalArrangement = Arrangement.spacedBy(tokens.spacing.listGap),
    ) {
        // 1. Connected TV Header (scoped to stable metadata so playback ticks don't recompose it)
        ConnectedTvHeader(
            deviceName = paired.deviceName,
            profileId = paired.profileId,
            profileName = paired.profileName,
            authMode = paired.authMode,
            tvIsSignedIn = paired.tvIsSignedIn,
            isConnectionStale = connectionState.isConnectionStale,
            showRefreshButton = connectionState.isConnectionStale || connectionState.lastError != null,
            profiles = profiles,
            avatars = avatars,
            onClose = onClose,
            onRefresh = remember(coroutineScope) { { coroutineScope.launch { latestOnRefreshState() }; Unit } },
            onDisconnect = onDisconnect,
        )

        // 2. Auto-Cast Toggle Card (reuses Nuvio's SettingsGroup + SettingsSwitchRow)
        AutoCastToggleCard(
            deviceName = paired.deviceName,
            routePlaybackToTv = connectionState.routePlaybackToTv,
            onToggleRouteToTv = onToggleRouteToTv,
        )

        // 2b. Subtle guest / cross-account sync notice (with quick nuvio.tv/link shortcut when TV is signed out)
        if (paired.authMode == TvRemoteAuthMode.LAN) {
            TvRemoteAccountSyncNoticeCard(
                isMobileSignedIn = connectionState.isMobileSignedIn,
                tvIsSignedIn = paired.tvIsSignedIn,
                onOpenLinkTvUrl = onOpenLinkTvUrl,
            )
        }

        // 3. Now Playing & Playback Transport Card
        NowPlayingTransportCard(
            deviceName = paired.deviceName,
            mobileProfileId = connectionState.activeProfileId,
            mobileProfileName = mobileProfileName,
            canActivateProfileRemotely = paired.authMode == TvRemoteAuthMode.ACCOUNT,
            state = tvState,
            onActivateProfile = remember(haptic, runAction) {
                { profileId ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    runAction { latestOnActivateProfile(profileId) }
                }
            },
            onPlayPause = remember(haptic, runAction) {
                {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    runAction { latestOnPlayPause() }
                }
            },
            onSeekTo = remember(runAction) { { pos -> runAction { latestOnSeekTo(pos) } } },
            onSeekBy = remember(haptic, runAction) {
                { delta ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    runAction { latestOnSeekBy(delta) }
                }
            },
            onSkipIntro = remember(haptic, runAction) {
                {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    runAction { latestOnSkipIntro() }
                }
            },
            onPlayNextEpisode = remember(haptic, runAction) {
                {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    runAction { latestOnPlayNextEpisode() }
                }
            },
        )

        // 4. Player Controls Categories — ONLY shown while something is actually playing on TV
        if (isActivelyPlayingScreen) {
            NuvioSectionLabel(
                text = "PLAYER CONTROLS",
                modifier = Modifier.padding(top = NuvioTokens.Space.s4, start = NuvioTokens.Space.s4),
            )

            // 4a. Subtitles (scoped inputs so 1s position ticks never recompose it)
            SubtitlesCategoryCard(
                subtitlesOff = tvState.subtitlesOff,
                activeSubtitleLabel = tvState.activeSubtitleLabel,
                subtitleOffsetMs = tvState.subtitleOffsetMs,
                expanded = expandedCategory == ExpandedRemoteCategory.Subtitles,
                onToggleExpand = remember {
                    {
                        expandedCategory = if (expandedCategory == ExpandedRemoteCategory.Subtitles) {
                            null
                        } else {
                            ExpandedRemoteCategory.Subtitles
                        }
                    }
                },
                onAdjustOffsetDelta = remember(haptic, runAction) {
                    { delta ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        runAction { latestOnAdjustSubtitleOffset(delta) }
                    }
                },
                onSetOffset = remember(runAction) { { target -> runAction { latestOnSetSubtitleOffset(target) } } },
                onResetOffset = remember(haptic, runAction) {
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        runAction { latestOnResetSubtitleOffset() }
                    }
                },
                onOpenPicker = remember { { showSubtitlePickerView = true } },
            )

            // 4b. Audio
            AudioCategoryCard(
                audioTracks = tvState.audioTracks,
                activeAudioLabel = tvState.activeAudioLabel,
                audioDelayMs = tvState.audioDelayMs,
                audioAmplificationDb = tvState.audioAmplificationDb,
                audioAmplificationAvailable = tvState.audioAmplificationAvailable,
                nightMode = tvState.nightMode,
                nightModeAvailable = tvState.nightModeAvailable,
                expanded = expandedCategory == ExpandedRemoteCategory.Audio,
                onToggleExpand = remember {
                    {
                        expandedCategory = if (expandedCategory == ExpandedRemoteCategory.Audio) {
                            null
                        } else {
                            ExpandedRemoteCategory.Audio
                        }
                    }
                },
                onSelectAudioTrack = remember(haptic, runAction) {
                    { index ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        runAction { latestOnSelectAudioTrack(index) }
                    }
                },
                onAdjustAudioDelay = remember(haptic, runAction) {
                    { delta ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        runAction { latestOnAdjustAudioDelay(delta) }
                    }
                },
                onResetAudioDelay = remember(haptic, runAction) {
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        runAction { latestOnResetAudioDelay() }
                    }
                },
                onSetAudioAmp = remember(haptic, runAction) {
                    { db ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        runAction { latestOnSetAudioAmp(db) }
                    }
                },
                onSetNightMode = remember(haptic, runAction) {
                    { mode ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        runAction { latestOnSetNightMode(mode) }
                    }
                },
            )

            // 4c. Sources
            SourcesCategoryCard(
                currentStreamAddon = tvState.currentStreamAddon,
                currentStreamName = tvState.currentStreamName,
                canBrowseOnPhone = onBrowseSourcesOnPhone != null && !tvState.contentId.isNullOrBlank(),
                expanded = expandedCategory == ExpandedRemoteCategory.Sources,
                onToggleExpand = remember {
                    {
                        expandedCategory = if (expandedCategory == ExpandedRemoteCategory.Sources) {
                            null
                        } else {
                            ExpandedRemoteCategory.Sources
                        }
                    }
                },
                onBrowseOnPhone = { onBrowseSourcesOnPhone?.invoke(tvState) },
                onOpenSourcesOnTv = remember(runAction) { { runAction { latestOnOpenTvPanel(TvRemotePanel.SOURCES) } } },
            )

            // 4d. Episodes (only for series)
            val isSeries = tvState.contentType.equals("series", ignoreCase = true) ||
                tvState.season != null ||
                tvState.episodes.isNotEmpty()
            if (isSeries) {
                EpisodesCategoryCard(
                    subtitleTitle = tvState.subtitleTitle,
                    season = tvState.season,
                    episode = tvState.episode,
                    hasNextEpisode = tvState.hasNextEpisode,
                    nextEpisodeLabel = tvState.nextEpisodeLabel,
                    episodes = tvState.episodes,
                    expanded = expandedCategory == ExpandedRemoteCategory.Episodes,
                    onToggleExpand = remember {
                        {
                            expandedCategory = if (expandedCategory == ExpandedRemoteCategory.Episodes) {
                                null
                            } else {
                                ExpandedRemoteCategory.Episodes
                            }
                        }
                    },
                    onPlayNextEpisode = remember(haptic, runAction) {
                        {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            runAction { latestOnPlayNextEpisode() }
                        }
                    },
                    onSelectEpisode = remember(haptic, runAction) {
                        { videoId, season, ep ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            runAction { latestOnSelectEpisode(videoId, season, ep) }
                        }
                    },
                    onOpenEpisodesOnTv = remember(runAction) { { runAction { latestOnOpenTvPanel(TvRemotePanel.EPISODES) } } },
                )
            }

            // 4e. Chapters
            if (tvState.chapters.isNotEmpty()) {
                ChaptersCategoryCard(
                    chapters = tvState.chapters,
                    expanded = expandedCategory == ExpandedRemoteCategory.Chapters,
                    onToggleExpand = remember {
                        {
                            expandedCategory = if (expandedCategory == ExpandedRemoteCategory.Chapters) {
                                null
                            } else {
                                ExpandedRemoteCategory.Chapters
                            }
                        }
                    },
                    onSkipChapter = remember(runAction) { { forward -> runAction { latestOnSkipChapter(forward) } } },
                    onSelectChapter = remember(haptic, runAction) {
                        { idx ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            runAction { latestOnSelectChapter(idx) }
                        }
                    },
                )
            }

            // 4f. Playback Speed
            SpeedCategoryCard(
                playbackSpeed = tvState.playbackSpeed,
                expanded = expandedCategory == ExpandedRemoteCategory.Speed,
                onToggleExpand = remember {
                    {
                        expandedCategory = if (expandedCategory == ExpandedRemoteCategory.Speed) {
                            null
                        } else {
                            ExpandedRemoteCategory.Speed
                        }
                    }
                },
                onSelectSpeed = remember(haptic, runAction) {
                    { speed ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        runAction { latestOnSetPlaybackSpeed(speed) }
                    }
                },
            )

            // 4g. Display & Info
            DisplayCategoryCard(
                aspectModeLabel = tvState.aspectModeLabel,
                playerEngineLabel = tvState.playerEngineLabel,
                showStreamInfo = tvState.showStreamInfo,
                statsHudAvailable = tvState.statsHudAvailable,
                statsHudEnabled = tvState.statsHudEnabled,
                expanded = expandedCategory == ExpandedRemoteCategory.Display,
                onToggleExpand = remember {
                    {
                        expandedCategory = if (expandedCategory == ExpandedRemoteCategory.Display) {
                            null
                        } else {
                            ExpandedRemoteCategory.Display
                        }
                    }
                },
                onToggleAspectRatio = remember(haptic, runAction) {
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        runAction { latestOnToggleAspectRatio() }
                    }
                },
                onSwitchEngine = remember(haptic, runAction) {
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        runAction { latestOnSwitchEngine() }
                    }
                },
                onToggleStreamInfo = remember(haptic, runAction) {
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        runAction { latestOnToggleStreamInfo() }
                    }
                },
                onToggleStatsHud = remember(runAction) { { runAction { latestOnToggleStatsHud() } } },
            )

            // 4h. Watch Party
            WatchPartyCategoryCard(
                partyCode = tvState.partyCode,
                partyMemberCount = tvState.partyMemberCount,
                expanded = expandedCategory == ExpandedRemoteCategory.WatchParty,
                onToggleExpand = remember {
                    {
                        expandedCategory = if (expandedCategory == ExpandedRemoteCategory.WatchParty) {
                            null
                        } else {
                            ExpandedRemoteCategory.WatchParty
                        }
                    }
                },
                onOpenWatchPartyOnTv = remember(haptic, runAction) {
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        runAction { latestOnOpenTvPanel(TvRemotePanel.PARTY) }
                    }
                },
            )
        }

        // Error feedback banner (if any)
        connectionState.lastError?.let { RemoteErrorBanner(it) }

        Spacer(Modifier.height(NuvioTokens.Space.s16))
    }
}

@Composable
private fun ConnectedTvHeader(
    deviceName: String,
    profileId: Int,
    profileName: String,
    authMode: TvRemoteAuthMode,
    tvIsSignedIn: Boolean,
    isConnectionStale: Boolean,
    showRefreshButton: Boolean,
    profiles: List<NuvioProfile>,
    avatars: List<AvatarCatalogItem>,
    onClose: (() -> Unit)?,
    onRefresh: () -> Unit,
    onDisconnect: () -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (onClose != null) {
            NuvioIconActionButton(
                icon = Icons.Default.KeyboardArrowDown,
                contentDescription = "Close TV Remote",
                tint = tokens.colors.textPrimary,
                onClick = onClose,
            )
            Spacer(Modifier.width(NuvioTokens.Space.s4))
        } else {
            Surface(
                shape = tokens.shapes.compactCard,
                color = ConnectedGreen.copy(alpha = 0.16f),
                modifier = Modifier.size(NuvioTokens.Space.s40),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Tv,
                        contentDescription = null,
                        tint = ConnectedGreen,
                        modifier = Modifier.size(tokens.icons.md),
                    )
                }
            }
            Spacer(Modifier.width(NuvioTokens.Space.s12))
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s2),
            modifier = Modifier.weight(1f),
        ) {
            Text(
                text = deviceName,
                style = MaterialTheme.typography.titleLarge,
                color = tokens.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val profileLabel = when {
                !tvIsSignedIn -> "Guest TV"
                authMode == TvRemoteAuthMode.LAN -> {
                    val base = profileName.takeIf { it.isNotBlank() } ?: "Profile #$profileId"
                    "$base · Guest cast"
                }
                else -> profileName.takeIf { it.isNotBlank() } ?: "Profile #$profileId"
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s6),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (isConnectionStale) tokens.colors.danger else ConnectedGreen),
                )
                if (authMode == TvRemoteAuthMode.ACCOUNT) {
                    ProfileAvatarBadge(
                        profileId = profileId,
                        profileName = profileLabel,
                        profiles = profiles,
                        avatars = avatars,
                        size = 16.dp,
                    )
                }
                Text(
                    text = profileLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (showRefreshButton) {
            NuvioIconActionButton(
                icon = Icons.Default.Refresh,
                contentDescription = "Refresh TV State",
                tint = tokens.colors.textMuted,
                onClick = onRefresh,
            )
        }
        NuvioIconActionButton(
            icon = Icons.Default.LinkOff,
            contentDescription = "Disconnect TV",
            tint = tokens.colors.textMuted,
            onClick = onDisconnect,
        )
    }
}

@Composable
private fun AutoCastToggleCard(
    deviceName: String,
    routePlaybackToTv: Boolean,
    onToggleRouteToTv: (Boolean) -> Unit,
) {
    SettingsGroup(isTablet = false) {
        SettingsSwitchRow(
            title = "Cast Play taps to TV",
            description = if (routePlaybackToTv) {
                "Pick a stream on your phone to play on $deviceName"
            } else {
                "Playback stays on this phone"
            },
            checked = routePlaybackToTv,
            isTablet = false,
            onCheckedChange = onToggleRouteToTv,
        )
    }
}

@Composable
private fun TvRemoteAccountSyncNoticeCard(
    isMobileSignedIn: Boolean,
    tvIsSignedIn: Boolean,
    onOpenLinkTvUrl: (() -> Unit)?,
) {
    val tokens = MaterialTheme.nuvio
    val message = when {
        isMobileSignedIn && !tvIsSignedIn ->
            "TV is not signed in — watch progress won't sync."
        isMobileSignedIn && tvIsSignedIn ->
            "TV is using a different account — watch progress won't sync to your account."
        !isMobileSignedIn && tvIsSignedIn ->
            "Connected as guest — controls this TV's active session."
        else ->
            "Guest LAN session — direct streams play on TV without signing in."
    }
    val showSignInAction = isMobileSignedIn && !tvIsSignedIn && onOpenLinkTvUrl != null

    Surface(
        shape = tokens.shapes.compactCard,
        color = tokens.colors.surfaceCard,
        border = BorderStroke(tokens.borders.thin, tokens.colors.borderDefault),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s10),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = NuvioTokens.Space.s14, vertical = NuvioTokens.Space.s10),
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = tokens.colors.textMuted,
                modifier = Modifier.size(tokens.icons.sm),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = tokens.colors.textMuted,
                modifier = Modifier.weight(1f),
            )
            if (showSignInAction) {
                Surface(
                    onClick = onOpenLinkTvUrl,
                    shape = tokens.shapes.button,
                    color = tokens.colors.accent.copy(alpha = tokens.opacity.pressed),
                ) {
                    Text(
                        text = "Sign in TV",
                        style = MaterialTheme.typography.labelMedium,
                        color = tokens.colors.accent,
                        modifier = Modifier.padding(
                            horizontal = NuvioTokens.Space.s10,
                            vertical = NuvioTokens.Space.s6,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun SubtitlesCategoryCard(
    subtitlesOff: Boolean,
    activeSubtitleLabel: String?,
    subtitleOffsetMs: Int,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onAdjustOffsetDelta: (Int) -> Unit,
    onSetOffset: (Int) -> Unit,
    onResetOffset: () -> Unit,
    onOpenPicker: () -> Unit,
) {
    val subtitleSummary = if (subtitlesOff) {
        "Off"
    } else {
        val base = activeSubtitleLabel ?: "On"
        if (subtitleOffsetMs != 0) "$base · ${formatShortOffset(subtitleOffsetMs)}" else base
    }
    CollapsibleRemoteCategoryCard(
        icon = Icons.Default.ClosedCaption,
        title = "Subtitles",
        summary = subtitleSummary,
        expanded = expanded,
        onToggleExpand = onToggleExpand,
    ) {
        SubtitleOffsetControlsContent(
            offsetMs = subtitleOffsetMs,
            onAdjustDelta = onAdjustOffsetDelta,
            onSetOffset = onSetOffset,
            onReset = onResetOffset,
        )
        Spacer(Modifier.height(NuvioTokens.Space.s4))
        NuvioSecondaryActionButton(
            text = "Change subtitle / language",
            icon = Icons.Default.Search,
            modifier = Modifier.fillMaxWidth(),
            onClick = onOpenPicker,
        )
    }
}

@Composable
private fun AudioCategoryCard(
    audioTracks: List<TvRemoteAudioOption>,
    activeAudioLabel: String?,
    audioDelayMs: Int,
    audioAmplificationDb: Int,
    audioAmplificationAvailable: Boolean,
    nightMode: TvRemoteNightMode,
    nightModeAvailable: Boolean,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onSelectAudioTrack: (Int) -> Unit,
    onAdjustAudioDelay: (Int) -> Unit,
    onResetAudioDelay: () -> Unit,
    onSetAudioAmp: (Int) -> Unit,
    onSetNightMode: (TvRemoteNightMode) -> Unit,
) {
    val audioSummary = buildString {
        append(activeAudioLabel?.takeIf { it.isNotBlank() } ?: "Default")
        if (audioDelayMs != 0) append(" · ${formatOffsetMs(audioDelayMs)}")
        if (audioAmplificationDb > 0) append(" · +${audioAmplificationDb}dB")
    }
    CollapsibleRemoteCategoryCard(
        icon = Icons.AutoMirrored.Filled.VolumeUp,
        title = "Audio",
        summary = audioSummary,
        expanded = expanded,
        onToggleExpand = onToggleExpand,
    ) {
        AudioCategoryContent(
            audioTracks = audioTracks,
            audioDelayMs = audioDelayMs,
            audioAmplificationDb = audioAmplificationDb,
            audioAmplificationAvailable = audioAmplificationAvailable,
            nightMode = nightMode,
            nightModeAvailable = nightModeAvailable,
            onSelectAudioTrack = onSelectAudioTrack,
            onAdjustAudioDelay = onAdjustAudioDelay,
            onResetAudioDelay = onResetAudioDelay,
            onSetAudioAmp = onSetAudioAmp,
            onSetNightMode = onSetNightMode,
        )
    }
}

@Composable
private fun SourcesCategoryCard(
    currentStreamAddon: String?,
    currentStreamName: String?,
    canBrowseOnPhone: Boolean,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onBrowseOnPhone: () -> Unit,
    onOpenSourcesOnTv: () -> Unit,
) {
    val sourceSummary = listOfNotNull(
        currentStreamAddon?.takeIf { it.isNotBlank() },
        currentStreamName?.takeIf { it.isNotBlank() },
    ).joinToString(" · ").ifBlank { "Switch stream source" }
    CollapsibleRemoteCategoryCard(
        icon = Icons.Default.SwapHoriz,
        title = "Sources",
        summary = sourceSummary,
        expanded = expanded,
        onToggleExpand = onToggleExpand,
    ) {
        if (canBrowseOnPhone) {
            NuvioPrimaryButton(
                text = "Pick another source on phone",
                onClick = onBrowseOnPhone,
            )
        }
        NuvioSecondaryActionButton(
            text = "Open Sources on TV",
            icon = Icons.Filled.Tv,
            modifier = Modifier.fillMaxWidth(),
            onClick = onOpenSourcesOnTv,
        )
    }
}

@Composable
private fun EpisodesCategoryCard(
    subtitleTitle: String?,
    season: Int?,
    episode: Int?,
    hasNextEpisode: Boolean,
    nextEpisodeLabel: String?,
    episodes: List<TvRemoteEpisodeOption>,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onPlayNextEpisode: () -> Unit,
    onSelectEpisode: (String, Int, Int) -> Unit,
    onOpenEpisodesOnTv: () -> Unit,
) {
    val episodeSummary = subtitleTitle?.takeIf { it.isNotBlank() }
        ?: if (season != null && episode != null) "S$season · E$episode" else "Episodes"
    CollapsibleRemoteCategoryCard(
        icon = Icons.AutoMirrored.Filled.List,
        title = "Episodes",
        summary = episodeSummary,
        expanded = expanded,
        onToggleExpand = onToggleExpand,
    ) {
        if (hasNextEpisode) {
            NuvioPrimaryButton(
                text = nextEpisodeLabel?.let { "Next: $it" } ?: "Play Next Episode",
                onClick = onPlayNextEpisode,
            )
        }
        episodes.forEach { ep ->
            SelectableRemoteRow(
                title = "E${ep.episode} · ${ep.title}",
                detail = "Season ${ep.season}",
                isSelected = ep.isCurrent,
                enabled = true,
                onClick = { onSelectEpisode(ep.videoId, ep.season, ep.episode) },
            )
        }
        NuvioSecondaryActionButton(
            text = "Open Episodes on TV",
            icon = Icons.Filled.Tv,
            modifier = Modifier.fillMaxWidth(),
            onClick = onOpenEpisodesOnTv,
        )
    }
}

@Composable
private fun ChaptersCategoryCard(
    chapters: List<TvRemoteChapterOption>,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onSkipChapter: (Boolean) -> Unit,
    onSelectChapter: (Int) -> Unit,
) {
    val currentChapter = chapters.firstOrNull { it.isCurrent }
    CollapsibleRemoteCategoryCard(
        icon = Icons.AutoMirrored.Filled.Toc,
        title = "Chapters",
        summary = currentChapter?.title ?: "${chapters.size} chapters",
        expanded = expanded,
        onToggleExpand = onToggleExpand,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s8),
            modifier = Modifier.fillMaxWidth(),
        ) {
            NuvioSecondaryActionButton(
                text = "Previous",
                icon = Icons.Default.SkipPrevious,
                modifier = Modifier.weight(1f),
                onClick = { onSkipChapter(false) },
            )
            NuvioSecondaryActionButton(
                text = "Next",
                trailingIcon = Icons.Default.SkipNext,
                modifier = Modifier.weight(1f),
                onClick = { onSkipChapter(true) },
            )
        }
        chapters.forEach { chapter ->
            SelectableRemoteRow(
                title = chapter.title,
                detail = formatDurationMs(chapter.startMs),
                isSelected = chapter.isCurrent,
                enabled = true,
                onClick = { onSelectChapter(chapter.index) },
            )
        }
    }
}

@Composable
private fun SpeedCategoryCard(
    playbackSpeed: Float,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onSelectSpeed: (Float) -> Unit,
) {
    CollapsibleRemoteCategoryCard(
        icon = Icons.Default.Speed,
        title = "Playback Speed",
        summary = formatSpeed(playbackSpeed),
        expanded = expanded,
        onToggleExpand = onToggleExpand,
    ) {
        SpeedSelectorContent(
            currentSpeed = playbackSpeed,
            onSelectSpeed = onSelectSpeed,
        )
    }
}

@Composable
private fun DisplayCategoryCard(
    aspectModeLabel: String?,
    playerEngineLabel: String?,
    showStreamInfo: Boolean,
    statsHudAvailable: Boolean,
    statsHudEnabled: Boolean,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onToggleAspectRatio: () -> Unit,
    onSwitchEngine: () -> Unit,
    onToggleStreamInfo: () -> Unit,
    onToggleStatsHud: () -> Unit,
) {
    val displaySummary = listOfNotNull(
        aspectModeLabel?.takeIf { it.isNotBlank() },
        playerEngineLabel?.takeIf { it.isNotBlank() },
    ).joinToString(" · ").ifBlank { "Aspect ratio & player" }
    CollapsibleRemoteCategoryCard(
        icon = Icons.Default.AspectRatio,
        title = "Display & Info",
        summary = displaySummary,
        expanded = expanded,
        onToggleExpand = onToggleExpand,
    ) {
        NuvioSecondaryActionButton(
            text = "Cycle Aspect Ratio (${aspectModeLabel ?: "Fit"})",
            icon = Icons.Default.AspectRatio,
            modifier = Modifier.fillMaxWidth(),
            onClick = onToggleAspectRatio,
        )
        NuvioSecondaryActionButton(
            text = "Switch Player Engine (${playerEngineLabel ?: "Default"})",
            icon = Icons.Default.SwapHoriz,
            modifier = Modifier.fillMaxWidth(),
            onClick = onSwitchEngine,
        )
        NuvioSecondaryActionButton(
            text = if (showStreamInfo) "Hide Stream Info on TV" else "Show Stream Info on TV",
            icon = Icons.Default.Info,
            modifier = Modifier.fillMaxWidth(),
            onClick = onToggleStreamInfo,
        )
        if (statsHudAvailable) {
            SettingsSwitchRow(
                title = "Player Stats HUD on TV",
                checked = statsHudEnabled,
                isTablet = false,
                horizontalPadding = NuvioTokens.Space.s4,
                onCheckedChange = { onToggleStatsHud() },
            )
        }
    }
}

@Composable
private fun WatchPartyCategoryCard(
    partyCode: String?,
    partyMemberCount: Int,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onOpenWatchPartyOnTv: () -> Unit,
) {
    val partySummary = partyCode?.takeIf { it.isNotBlank() }?.let { code ->
        "Room $code · $partyMemberCount watching"
    } ?: "Start or join"
    CollapsibleRemoteCategoryCard(
        icon = Icons.Rounded.Groups,
        title = "Watch Party",
        summary = partySummary,
        expanded = expanded,
        onToggleExpand = onToggleExpand,
    ) {
        NuvioSecondaryActionButton(
            text = if (!partyCode.isNullOrBlank()) {
                "Open Watch Party ($partyCode) on TV"
            } else {
                "Open Watch Party on TV"
            },
            icon = Icons.Rounded.Groups,
            modifier = Modifier.fillMaxWidth(),
            onClick = onOpenWatchPartyOnTv,
        )
    }
}

@Composable
private fun CollapsibleRemoteCategoryCard(
    icon: ImageVector,
    title: String,
    summary: String,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    content: @Composable () -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    Surface(
        shape = tokens.shapes.card,
        color = tokens.colors.surface,
        border = BorderStroke(
            width = if (expanded) tokens.borders.thin else tokens.borders.hairline,
            color = if (expanded) tokens.colors.borderSelected else tokens.colors.borderSubtle,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = NuvioTokens.Space.s16, vertical = NuvioTokens.Space.s14),
            ) {
                Surface(
                    modifier = Modifier.size(NuvioTokens.Space.s36),
                    color = tokens.colors.accent.copy(
                        alpha = if (expanded) tokens.opacity.selected else tokens.opacity.pressed,
                    ),
                    shape = tokens.shapes.compactCard,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = tokens.colors.accent,
                            modifier = Modifier.size(tokens.icons.md),
                        )
                    }
                }
                Spacer(Modifier.width(NuvioTokens.Space.s14))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyLarge,
                        color = tokens.colors.textPrimary,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (summary.isNotBlank()) {
                        Spacer(Modifier.height(NuvioTokens.Space.s2))
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(NuvioTokens.Space.s8))
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                    tint = tokens.colors.textMuted,
                    modifier = Modifier.size(tokens.icons.lg),
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s10),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = NuvioTokens.Space.s16,
                            end = NuvioTokens.Space.s16,
                            bottom = NuvioTokens.Space.s16,
                        ),
                ) {
                    NuvioBottomSheetDivider()
                    content()
                }
            }
        }
    }
}

@Composable
private fun NowPlayingTransportCard(
    deviceName: String,
    mobileProfileId: Int?,
    mobileProfileName: String?,
    canActivateProfileRemotely: Boolean,
    state: TvRemotePlaybackState,
    onActivateProfile: (Int?) -> Unit,
    onPlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onSkipIntro: () -> Unit,
    onPlayNextEpisode: () -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    val isProfileSelection = state.screen == TvRemoteScreen.PROFILE_SELECTION
    val isPlayerActive = !isProfileSelection && (state.screen == TvRemoteScreen.PLAYER || state.activeTitle != null)

    NuvioSurfaceCard {
        if (isProfileSelection) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s10),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = NuvioTokens.Space.s6),
            ) {
                Surface(
                    shape = tokens.shapes.compactCard,
                    color = tokens.colors.accent.copy(alpha = tokens.opacity.pressed),
                    modifier = Modifier.size(NuvioTokens.Space.s48),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Tv,
                            contentDescription = null,
                            tint = tokens.colors.accent,
                            modifier = Modifier.size(tokens.icons.lg),
                        )
                    }
                }
                Text(
                    text = "$deviceName is on profile selection",
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.colors.textPrimary,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = if (canActivateProfileRemotely) {
                        "Play any movie or episode to open your profile on TV automatically, or continue now."
                    } else {
                        "Pick a profile on your TV to start casting."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.colors.textMuted,
                    textAlign = TextAlign.Center,
                )
                if (canActivateProfileRemotely) {
                    NuvioPrimaryButton(
                        text = mobileProfileName?.let { "Continue as $it on TV" } ?: "Continue with my profile on TV",
                        onClick = { onActivateProfile(mobileProfileId) },
                    )
                }
            }
        } else if (!isPlayerActive) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s8),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = NuvioTokens.Space.s6),
            ) {
                Surface(
                    shape = tokens.shapes.compactCard,
                    color = tokens.colors.surfaceCard,
                    modifier = Modifier.size(NuvioTokens.Space.s48),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Tv,
                            contentDescription = null,
                            tint = tokens.colors.textMuted,
                            modifier = Modifier.size(tokens.icons.lg),
                        )
                    }
                }
                Text(
                    text = "$deviceName is ready",
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.colors.textPrimary,
                )
                Text(
                    text = "Tap any movie or episode in Nuvio, pick a stream on your phone, and it will play on your TV.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.colors.textMuted,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            val durationMs = state.durationMs.coerceAtLeast(0L)
            var isDragging by remember(state.contentId, state.activeTitle, state.season, state.episode) {
                mutableStateOf(false)
            }
            var dragPositionMs by remember(state.contentId, state.activeTitle, state.season, state.episode) {
                mutableFloatStateOf(state.positionMs.toFloat())
            }
            val displayedPositionMs = if (isDragging) {
                dragPositionMs.toLong()
            } else {
                state.positionMs.coerceIn(0L, durationMs.coerceAtLeast(state.positionMs))
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s12),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s12),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val artworkUrl = state.backdropUrl?.takeIf { it.isNotBlank() }
                        ?: state.posterUrl?.takeIf { it.isNotBlank() }
                    Surface(
                        shape = tokens.shapes.compactCard,
                        color = tokens.colors.surfaceCard,
                        modifier = Modifier.size(width = NuvioTokens.Space.s72, height = 46.dp),
                    ) {
                        if (artworkUrl != null) {
                            AsyncImage(
                                model = artworkUrl,
                                contentDescription = state.activeTitle,
                                contentScale = ContentScale.Crop,
                            )
                        } else {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Tv,
                                    contentDescription = null,
                                    tint = tokens.colors.textMuted,
                                    modifier = Modifier.size(tokens.icons.md),
                                )
                            }
                        }
                    }

                    Column(
                        verticalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s2),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = state.activeTitle.orEmpty().ifBlank { "Now Playing" },
                            style = MaterialTheme.typography.titleMedium,
                            color = tokens.colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        state.subtitleTitle?.takeIf { it.isNotBlank() }?.let { epLine ->
                            Text(
                                text = epLine,
                                style = MaterialTheme.typography.bodyMedium,
                                color = tokens.colors.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val statusText = when {
                            state.screen == TvRemoteScreen.STREAM -> "Loading stream on TV…"
                            state.isBuffering -> "Buffering…"
                            state.isPlaying -> "Playing"
                            else -> "Paused"
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (state.isPlaying) ConnectedGreen else tokens.colors.accent,
                        )
                    }
                }

                if (durationMs > 0L) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        NuvioSlider(
                            value = displayedPositionMs.toFloat().coerceIn(0f, durationMs.toFloat()),
                            onValueChange = { next ->
                                isDragging = true
                                dragPositionMs = next
                            },
                            onValueChangeFinished = {
                                val target = dragPositionMs.toLong().coerceIn(0L, durationMs)
                                isDragging = false
                                onSeekTo(target)
                            },
                            valueRange = 0f..durationMs.toFloat(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = formatDurationMs(displayedPositionMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = tokens.colors.textMuted,
                            )
                            Text(
                                text = formatDurationMs(durationMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = tokens.colors.textMuted,
                            )
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val controlsEnabled = state.screen == TvRemoteScreen.PLAYER
                    val iconTint = if (controlsEnabled) tokens.colors.textPrimary else tokens.colors.textDisabled
                    IconButton(
                        enabled = controlsEnabled,
                        onClick = { onSeekBy(-30_000L) },
                    ) {
                        Icon(
                            imageVector = Icons.Default.Replay30,
                            contentDescription = "Rewind 30 seconds",
                            tint = iconTint,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                    IconButton(
                        enabled = controlsEnabled,
                        onClick = { onSeekBy(-10_000L) },
                    ) {
                        Icon(
                            imageVector = Icons.Default.Replay10,
                            contentDescription = "Rewind 10 seconds",
                            tint = iconTint,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = tokens.colors.accent,
                        contentColor = tokens.colors.onAccent,
                        modifier = Modifier
                            .size(NuvioTokens.Space.s56)
                            .alpha(if (controlsEnabled) NuvioTokens.Opacity.visible else tokens.opacity.disabled)
                            .semantics {
                                contentDescription = if (state.isPlaying) "Pause TV" else "Play TV"
                            }
                            .clickable(enabled = controlsEnabled, onClick = onPlayPause),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = tokens.colors.onAccent,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                    }
                    IconButton(
                        enabled = controlsEnabled,
                        onClick = { onSeekBy(10_000L) },
                    ) {
                        Icon(
                            imageVector = Icons.Default.Forward10,
                            contentDescription = "Forward 10 seconds",
                            tint = iconTint,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    IconButton(
                        enabled = controlsEnabled,
                        onClick = { onSeekBy(30_000L) },
                    ) {
                        Icon(
                            imageVector = Icons.Default.Forward30,
                            contentDescription = "Forward 30 seconds",
                            tint = iconTint,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }

                if (state.hasSkipIntro || state.hasNextEpisode) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s8),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (state.hasSkipIntro) {
                            NuvioSecondaryActionButton(
                                text = "Skip Intro",
                                icon = Icons.Default.SkipNext,
                                modifier = Modifier.weight(1f),
                                onClick = onSkipIntro,
                            )
                        }
                        if (state.hasNextEpisode) {
                            NuvioSecondaryActionButton(
                                text = "Next Episode",
                                icon = Icons.Default.SkipNext,
                                modifier = Modifier.weight(1f),
                                onClick = onPlayNextEpisode,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubtitleOffsetControlsContent(
    offsetMs: Int,
    onAdjustDelta: (Int) -> Unit,
    onSetOffset: (Int) -> Unit,
    onReset: () -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    var sliderDragging by remember { mutableStateOf(false) }
    var sliderDraftMs by remember(offsetMs) { mutableFloatStateOf(offsetMs.toFloat()) }
    val shownOffsetMs = if (sliderDragging) sliderDraftMs.roundToInt() else offsetMs
    val sliderMin = minOf(-10_000, offsetMs - 5_000).coerceAtLeast(TvRemoteProtocol.SUBTITLE_OFFSET_MIN_MS)
    val sliderMax = maxOf(10_000, offsetMs + 5_000).coerceAtMost(TvRemoteProtocol.SUBTITLE_OFFSET_MAX_MS)

    Column(
        verticalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s10),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "Timing Offset",
                style = MaterialTheme.typography.bodyLarge,
                color = tokens.colors.textPrimary,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = formatOffsetMs(shownOffsetMs),
                style = MaterialTheme.typography.titleMedium,
                color = if (shownOffsetMs == 0) tokens.colors.textPrimary else tokens.colors.accent,
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s6),
            modifier = Modifier.fillMaxWidth(),
        ) {
            OffsetStepButton("-500ms", true, Modifier.weight(1f)) { onAdjustDelta(-500) }
            OffsetStepButton("-100ms", true, Modifier.weight(1f)) { onAdjustDelta(-100) }
            OffsetStepButton("Reset", offsetMs != 0, Modifier.weight(1f)) { onReset() }
            OffsetStepButton("+100ms", true, Modifier.weight(1f)) { onAdjustDelta(100) }
            OffsetStepButton("+500ms", true, Modifier.weight(1f)) { onAdjustDelta(500) }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s8),
            modifier = Modifier.fillMaxWidth(),
        ) {
            OffsetStepButton("-2s", true, Modifier.weight(1f)) { onAdjustDelta(-2_000) }
            OffsetStepButton("-1s", true, Modifier.weight(1f)) { onAdjustDelta(-1_000) }
            OffsetStepButton("+1s", true, Modifier.weight(1f)) { onAdjustDelta(1_000) }
            OffsetStepButton("+2s", true, Modifier.weight(1f)) { onAdjustDelta(2_000) }
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            NuvioSlider(
                value = shownOffsetMs.toFloat().coerceIn(sliderMin.toFloat(), sliderMax.toFloat()),
                onValueChange = { raw ->
                    sliderDragging = true
                    sliderDraftMs = ((raw / 100f).roundToInt() * 100).toFloat()
                },
                onValueChangeFinished = {
                    val target = ((sliderDraftMs / 100f).roundToInt() * 100)
                        .coerceIn(
                            TvRemoteProtocol.SUBTITLE_OFFSET_MIN_MS,
                            TvRemoteProtocol.SUBTITLE_OFFSET_MAX_MS,
                        )
                    sliderDragging = false
                    onSetOffset(target)
                },
                valueRange = sliderMin.toFloat()..sliderMax.toFloat(),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = formatShortOffset(sliderMin),
                    style = MaterialTheme.typography.labelMedium,
                    color = tokens.colors.textMuted,
                )
                Text(
                    text = when {
                        shownOffsetMs == 0 -> "In sync"
                        shownOffsetMs < 0 -> "${formatAbsSeconds(shownOffsetMs)} earlier"
                        else -> "${formatAbsSeconds(shownOffsetMs)} later"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = tokens.colors.textMuted,
                )
                Text(
                    text = formatShortOffset(sliderMax),
                    style = MaterialTheme.typography.labelMedium,
                    color = tokens.colors.textMuted,
                )
            }
        }
    }
}

private data class PreferredLanguageChip(
    val code: String,
    val label: String,
    val count: Int,
)

@Composable
private fun SubtitlePickerSubView(
    state: TvRemotePlaybackState,
    preferredLanguageCodes: List<String>,
    onBack: () -> Unit,
    onDisableSubtitles: () -> Unit,
    onSelectSubtitle: (TvRemoteSubtitleOption) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = MaterialTheme.nuvio
    var searchQuery by remember(state.contentId, state.season, state.episode) { mutableStateOf("") }

    val configuredLanguageLabels = preferredLanguageCodes.associateWith { code ->
        val res = AvailableLanguageOptions.firstOrNull {
            normalizeLanguageCode(it.code) == code
        }?.labelRes
        if (res != null) stringResource(res) else code.uppercase()
    }

    val preferredChips = remember(state.subtitles, preferredLanguageCodes, configuredLanguageLabels) {
        preferredLanguageCodes.map { code ->
            val matchingCount = state.subtitles.count { option ->
                subtitleMatchesLanguageCode(option, code)
            }
            PreferredLanguageChip(
                code = code,
                label = configuredLanguageLabels[code] ?: code.uppercase(),
                count = matchingCount,
            )
        }
    }

    val defaultSelectedLangCode = remember(preferredChips) {
        preferredChips.firstOrNull { it.count > 0 }?.code
    }
    var selectedLanguageCode by remember(state.contentId, state.season, state.episode) {
        mutableStateOf<String?>(null)
    }
    var userChangedFilter by remember(state.contentId, state.season, state.episode) {
        mutableStateOf(false)
    }
    LaunchedEffect(defaultSelectedLangCode) {
        if (!userChangedFilter && defaultSelectedLangCode != null) {
            selectedLanguageCode = defaultSelectedLangCode
        }
    }

    val normalizedQuery = searchQuery.trim()
    val filteredSubtitles = remember(state.subtitles, selectedLanguageCode, normalizedQuery) {
        when {
            normalizedQuery.isNotBlank() -> {
                val queryCode = normalizeLanguageCode(normalizedQuery)
                state.subtitles.filter { opt ->
                    opt.label.contains(normalizedQuery, ignoreCase = true) ||
                        opt.language.contains(normalizedQuery, ignoreCase = true) ||
                        opt.detail.contains(normalizedQuery, ignoreCase = true) ||
                        (queryCode != null && subtitleMatchesLanguageCode(opt, queryCode))
                }
            }
            selectedLanguageCode != null -> {
                state.subtitles.filter { opt -> subtitleMatchesLanguageCode(opt, selectedLanguageCode!!) }
            }
            else -> state.subtitles
        }
    }

    val internalTracks = remember(filteredSubtitles) {
        filteredSubtitles.filter { it.source == TvRemoteSubtitleSource.INTERNAL }
    }
    val addonTracks = remember(filteredSubtitles) {
        filteredSubtitles.filter { it.source == TvRemoteSubtitleSource.ADDON }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = tokens.spacing.screenHorizontal, vertical = tokens.spacing.screenTop),
        verticalArrangement = Arrangement.spacedBy(tokens.spacing.listGap),
    ) {
        // Top bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            NuvioIconActionButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back to Remote",
                tint = tokens.colors.textPrimary,
                onClick = onBack,
            )
            Spacer(Modifier.width(NuvioTokens.Space.s4))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Choose Subtitle",
                    style = MaterialTheme.typography.titleLarge,
                    color = tokens.colors.textPrimary,
                )
                Text(
                    text = if (state.subtitlesOff) "Current: Off" else "Current: ${state.activeSubtitleLabel ?: "Active"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (state.subtitlesLoading) {
                NuvioLoadingIndicator(size = NuvioTokens.Space.s24)
            }
        }

        // Search box (reuses NuvioInputField)
        NuvioInputField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = "Search language or subtitle…",
            trailingContent = if (searchQuery.isNotEmpty()) {
                {
                    NuvioIconActionButton(
                        icon = Icons.Default.Close,
                        contentDescription = "Clear search",
                        tint = tokens.colors.textMuted,
                        onClick = { searchQuery = "" },
                    )
                }
            } else {
                {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = tokens.colors.textMuted,
                        modifier = Modifier.size(tokens.icons.md),
                    )
                }
            },
        )

        // Profile primary/secondary language chips + All (reuses Nuvio's Chip)
        if (preferredChips.isNotEmpty() && normalizedQuery.isBlank()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s8),
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(preferredChips, key = { it.code }) { chip ->
                    Chip(
                        label = "${chip.label} (${chip.count})",
                        selected = selectedLanguageCode == chip.code,
                        onClick = {
                            userChangedFilter = true
                            selectedLanguageCode = if (selectedLanguageCode == chip.code) null else chip.code
                        },
                    )
                }
                item(key = "all") {
                    Chip(
                        label = "All (${state.subtitles.size})",
                        selected = selectedLanguageCode == null,
                        onClick = {
                            userChangedFilter = true
                            selectedLanguageCode = null
                        },
                    )
                }
            }
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s8),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (normalizedQuery.isBlank()) {
                SelectableRemoteRow(
                    title = "Off",
                    detail = "Disable subtitles",
                    isSelected = state.subtitlesOff,
                    enabled = true,
                    leadingIcon = Icons.Default.SubtitlesOff,
                    onClick = {
                        onDisableSubtitles()
                        onBack()
                    },
                )
            }

            if (internalTracks.isNotEmpty()) {
                NuvioSectionLabel(
                    text = "EMBEDDED TRACKS",
                    modifier = Modifier.padding(top = NuvioTokens.Space.s6, start = NuvioTokens.Space.s4),
                )
                internalTracks.forEach { track ->
                    SelectableRemoteRow(
                        title = track.label,
                        detail = track.detail,
                        isSelected = track.isSelected,
                        enabled = true,
                        onClick = { onSelectSubtitle(track) },
                    )
                }
            }

            if (addonTracks.isNotEmpty()) {
                NuvioSectionLabel(
                    text = "ONLINE SUBTITLES",
                    modifier = Modifier.padding(top = NuvioTokens.Space.s6, start = NuvioTokens.Space.s4),
                )
                addonTracks.forEach { sub ->
                    SelectableRemoteRow(
                        title = sub.label,
                        detail = sub.detail,
                        isSelected = sub.isSelected,
                        enabled = true,
                        onClick = { onSelectSubtitle(sub) },
                    )
                }
            }

            if (internalTracks.isEmpty() && addonTracks.isEmpty() && !state.subtitlesLoading) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = NuvioTokens.Space.s8, horizontal = NuvioTokens.Space.s4),
                ) {
                    Text(
                        text = when {
                            normalizedQuery.isNotBlank() -> "No subtitles matching \"$normalizedQuery\"."
                            selectedLanguageCode != null -> "No subtitles found in ${configuredLanguageLabels[selectedLanguageCode] ?: selectedLanguageCode}."
                            else -> "No subtitle tracks available for this stream."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.colors.textMuted,
                        modifier = Modifier.weight(1f),
                    )
                    if (normalizedQuery.isNotBlank() || selectedLanguageCode != null) {
                        Spacer(Modifier.width(NuvioTokens.Space.s12))
                        NuvioActionLabel(
                            text = "Show all",
                            onClick = {
                                searchQuery = ""
                                userChangedFilter = true
                                selectedLanguageCode = null
                            },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AudioCategoryContent(
    audioTracks: List<TvRemoteAudioOption>,
    audioDelayMs: Int,
    audioAmplificationDb: Int,
    audioAmplificationAvailable: Boolean,
    nightMode: TvRemoteNightMode,
    nightModeAvailable: Boolean,
    onSelectAudioTrack: (Int) -> Unit,
    onAdjustAudioDelay: (Int) -> Unit,
    onResetAudioDelay: () -> Unit,
    onSetAudioAmp: (Int) -> Unit,
    onSetNightMode: (TvRemoteNightMode) -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    if (audioTracks.isNotEmpty()) {
        NuvioSectionLabel(text = "AUDIO TRACKS")
        audioTracks.forEach { track ->
            SelectableRemoteRow(
                title = track.label,
                detail = track.detail,
                isSelected = track.isSelected,
                enabled = true,
                onClick = { onSelectAudioTrack(track.index) },
            )
        }
    } else {
        Text(
            text = "No alternate audio tracks reported for this stream.",
            style = MaterialTheme.typography.bodyMedium,
            color = tokens.colors.textMuted,
        )
    }

    // Audio Delay
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth().padding(top = NuvioTokens.Space.s4),
    ) {
        Text(
            text = "Audio Delay",
            style = MaterialTheme.typography.bodyLarge,
            color = tokens.colors.textPrimary,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = formatOffsetMs(audioDelayMs),
            style = MaterialTheme.typography.titleMedium,
            color = if (audioDelayMs == 0) tokens.colors.textPrimary else tokens.colors.accent,
        )
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s6),
        modifier = Modifier.fillMaxWidth(),
    ) {
        OffsetStepButton("-250ms", true, Modifier.weight(1f)) { onAdjustAudioDelay(-250) }
        OffsetStepButton("-50ms", true, Modifier.weight(1f)) { onAdjustAudioDelay(-50) }
        OffsetStepButton("Reset", audioDelayMs != 0, Modifier.weight(1f)) { onResetAudioDelay() }
        OffsetStepButton("+50ms", true, Modifier.weight(1f)) { onAdjustAudioDelay(50) }
        OffsetStepButton("+250ms", true, Modifier.weight(1f)) { onAdjustAudioDelay(250) }
    }

    if (audioAmplificationAvailable) {
        Text(
            text = "Audio Boost",
            style = MaterialTheme.typography.bodyLarge,
            color = tokens.colors.textPrimary,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(top = NuvioTokens.Space.s4),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s8),
            verticalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s8),
            modifier = Modifier.fillMaxWidth(),
        ) {
            AudioAmpOptions.forEach { db ->
                Chip(
                    label = if (db == 0) "Off" else "+${db} dB",
                    selected = audioAmplificationDb == db,
                    onClick = { onSetAudioAmp(db) },
                )
            }
        }
    }

    if (nightModeAvailable) {
        Text(
            text = "Night Mode",
            style = MaterialTheme.typography.bodyLarge,
            color = tokens.colors.textPrimary,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(top = NuvioTokens.Space.s4),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s8),
            verticalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s8),
            modifier = Modifier.fillMaxWidth(),
        ) {
            NightModeOptions.forEach { (value, label) ->
                Chip(
                    label = label,
                    selected = nightMode == value,
                    onClick = { onSetNightMode(value) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpeedSelectorContent(
    currentSpeed: Float,
    onSelectSpeed: (Float) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s8),
        verticalArrangement = Arrangement.spacedBy(NuvioTokens.Space.s8),
        modifier = Modifier.fillMaxWidth(),
    ) {
        PlaybackSpeedOptions.forEach { speed ->
            val selected = abs(currentSpeed - speed) < 0.01f
            Chip(
                label = formatSpeed(speed),
                selected = selected,
                onClick = { onSelectSpeed(speed) },
            )
        }
    }
}

@Composable
private fun SelectableRemoteRow(
    title: String,
    detail: String,
    isSelected: Boolean,
    enabled: Boolean,
    leadingIcon: ImageVector? = null,
    onClick: () -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    Surface(
        shape = tokens.shapes.compactCard,
        color = if (isSelected) tokens.colors.overlaySelected else tokens.colors.surfaceCard,
        border = BorderStroke(
            width = if (isSelected) tokens.borders.thin else tokens.borders.hairline,
            color = if (isSelected) tokens.colors.borderSelected else tokens.colors.borderSubtle,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = NuvioTokens.Space.s14, vertical = NuvioTokens.Space.s12),
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = if (isSelected) tokens.colors.accent else tokens.colors.textMuted,
                    modifier = Modifier.size(tokens.icons.md),
                )
                Spacer(Modifier.width(NuvioTokens.Space.s10))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isSelected) tokens.colors.accent else tokens.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (detail.isNotBlank()) {
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (isSelected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Selected",
                    tint = tokens.colors.accent,
                    modifier = Modifier.size(tokens.icons.md),
                )
            }
        }
    }
}

@Composable
private fun OffsetStepButton(
    label: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(NuvioTokens.Radius.md),
        color = if (enabled) tokens.colors.surfaceCard else Color.Transparent,
        contentColor = if (enabled) tokens.colors.textPrimary else tokens.colors.textDisabled,
        border = BorderStroke(
            width = tokens.borders.thin,
            color = if (enabled) tokens.colors.borderStrong else tokens.colors.borderDefault,
        ),
        modifier = modifier,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = NuvioTokens.Space.s4, vertical = NuvioTokens.Space.s10),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (enabled) tokens.colors.textPrimary else tokens.colors.textDisabled,
                maxLines = 1,
            )
        }
    }
}

private fun normalizeConfiguredSubtitleLanguage(raw: String?): String? {
    val trimmed = raw?.trim()?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
    if (trimmed == SubtitleLanguageOption.NONE || trimmed == SubtitleLanguageOption.FORCED || trimmed == SubtitleLanguageOption.DEVICE) {
        return null
    }
    return normalizeLanguageCode(trimmed)
}

private fun subtitleMatchesLanguageCode(option: TvRemoteSubtitleOption, targetCode: String): Boolean {
    val optLangCode = normalizeLanguageCode(option.language)
    if (optLangCode != null && (optLangCode == targetCode || optLangCode.substringBefore('-') == targetCode.substringBefore('-'))) {
        return true
    }
    val optLabelCode = normalizeLanguageCode(option.label)
    if (optLabelCode != null && (optLabelCode == targetCode || optLabelCode.substringBefore('-') == targetCode.substringBefore('-'))) {
        return true
    }
    return false
}

private fun formatSpeed(speed: Float): String {
    val rounded = (speed * 100f).roundToInt()
    return when {
        rounded % 100 == 0 -> "${rounded / 100}.0x"
        rounded % 10 == 0 -> "${rounded / 100}.${(rounded % 100) / 10}x"
        else -> "${rounded / 100}.${(rounded % 100).toString().padStart(2, '0')}x"
    }
}

internal fun formatDurationMs(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L)) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    val mm = minutes.toString().padStart(2, '0')
    val ss = seconds.toString().padStart(2, '0')
    return if (hours > 0L) "$hours:$mm:$ss" else "$minutes:$ss"
}

internal fun formatOffsetMs(offsetMs: Int): String = when {
    offsetMs > 0 -> "+${offsetMs} ms"
    offsetMs < 0 -> "${offsetMs} ms"
    else -> "0 ms"
}

internal fun formatShortOffset(offsetMs: Int): String {
    val sign = if (offsetMs > 0) "+" else if (offsetMs < 0) "-" else ""
    val absMs = abs(offsetMs)
    val wholeSeconds = absMs / 1000
    val tenths = (absMs % 1000) / 100
    return if (tenths == 0) "$sign${wholeSeconds}s" else "$sign$wholeSeconds.${tenths}s"
}

private fun formatAbsSeconds(offsetMs: Int): String {
    val absMs = abs(offsetMs)
    val whole = absMs / 1000
    val hundredths = (absMs % 1000) / 10
    return if (absMs < 1000) {
        "${absMs}ms"
    } else if (hundredths == 0) {
        "${whole}s"
    } else {
        "$whole.${hundredths.toString().padStart(2, '0').trimEnd('0')}s"
    }
}

internal fun friendlyRemoteError(code: String?): String = when (code) {
    "tv_profile_not_selected" -> "Select a profile on your TV first"
    TvRemoteProtocol.ERROR_NO_ACTIVE_PLAYER -> "Start playback on TV first"
    "subtitle_not_found" -> "That subtitle is no longer available on TV"
    "episode_not_found" -> "That episode is not loaded on TV yet"
    "unauthorized" -> "TV session expired — reconnecting…"
    TvRemoteProtocol.ERROR_PROFILE_SWITCH_REQUIRES_ACCOUNT ->
        "Pick a profile on your TV first (profile switching requires the same Nuvio account)"
    TvRemoteProtocol.ERROR_LAN_PAIRING_DISABLED ->
        "Guest LAN casting is disabled on this TV"
    TvRemoteProtocol.ERROR_PROFILE_LOCKED ->
        "That profile is PIN-locked — unlock it on your TV first"
    TvRemoteProtocol.ERROR_UNSUPPORTED_PROTOCOL -> "Update Nuvio Mobile and Nuvio TV to compatible versions"
    TvRemoteProtocol.ERROR_UNSUPPORTED_COMMAND,
    "unknown_command",
    -> "Update Nuvio TV to use this control"
    null, "" -> "Command failed"
    else -> code.replace('_', ' ').replaceFirstChar { it.uppercase() }
}
