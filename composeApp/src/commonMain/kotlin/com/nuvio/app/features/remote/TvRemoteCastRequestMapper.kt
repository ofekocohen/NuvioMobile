package com.nuvio.app.features.remote

import com.nuvio.app.features.player.PlayerLaunch
import com.nuvio.app.features.usenet.UsenetPlayback

interface TvRemoteCastRequestMapper {
    fun map(
        playerLaunch: PlayerLaunch,
        fallbackContentType: String,
        fallbackVideoId: String,
        startFromBeginning: Boolean,
        activeProfileId: Int?,
    ): TvRemoteCastRequest
}

class DefaultTvRemoteCastRequestMapper(
    private val isLocalUsenetUrl: (String) -> Boolean = UsenetPlayback::isEngineUrl,
) : TvRemoteCastRequestMapper {

    override fun map(
        playerLaunch: PlayerLaunch,
        fallbackContentType: String,
        fallbackVideoId: String,
        startFromBeginning: Boolean,
        activeProfileId: Int?,
    ): TvRemoteCastRequest {
        val isPhoneLocalUsenet = isLocalUsenetUrl(playerLaunch.sourceUrl)
        val directUrl = playerLaunch.sourceUrl.takeIf { it.isNotBlank() && !isPhoneLocalUsenet }
        val infoHash = playerLaunch.torrentInfoHash ?: playerLaunch.stream?.p2pInfoHash
        return TvRemoteCastRequest(
            contentId = playerLaunch.parentMetaId,
            contentType = playerLaunch.parentMetaType.ifBlank { playerLaunch.contentType ?: fallbackContentType },
            videoId = playerLaunch.videoId ?: fallbackVideoId,
            title = playerLaunch.title,
            poster = playerLaunch.poster,
            backdrop = playerLaunch.background,
            logo = playerLaunch.logo,
            season = playerLaunch.seasonNumber,
            episode = playerLaunch.episodeNumber,
            episodeTitle = playerLaunch.episodeTitle,
            startFromBeginning = startFromBeginning,
            streamUrl = directUrl,
            streamName = playerLaunch.streamTitle.takeIf { it.isNotBlank() },
            streamDescription = playerLaunch.streamSubtitle,
            headers = playerLaunch.sourceHeaders.takeIf { it.isNotEmpty() },
            addonName = playerLaunch.providerName.takeIf { it.isNotBlank() },
            addonLogo = playerLaunch.stream?.addonLogo,
            filename = playerLaunch.sourceFilename ?: playerLaunch.torrentFilename,
            videoHash = playerLaunch.subtitleExtras?.videoHash,
            videoSize = playerLaunch.subtitleExtras?.videoSize,
            bingeGroup = playerLaunch.bingeGroup,
            infoHash = if (isPhoneLocalUsenet) null else infoHash,
            fileIdx = if (isPhoneLocalUsenet) null else (playerLaunch.torrentFileIdx ?: playerLaunch.stream?.p2pFileIdx),
            sources = if (isPhoneLocalUsenet) {
                null
            } else {
                playerLaunch.stream?.sources?.takeIf { it.isNotEmpty() }
                    ?: playerLaunch.torrentTrackers.takeIf { it.isNotEmpty() }
            },
            contentLanguage = playerLaunch.contentLanguage,
            streamType = playerLaunch.streamType,
            clearKeys = playerLaunch.stream?.behaviorHints?.clearKeys,
            profileId = activeProfileId,
        )
    }

    companion object : TvRemoteCastRequestMapper by DefaultTvRemoteCastRequestMapper()
}
