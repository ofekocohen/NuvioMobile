package com.nuvio.app.features.remote

import kotlinx.coroutines.flow.Flow

interface TvRemoteDiscoverySource {
    fun discoverServices(): Flow<List<DiscoveredTvDevice>>
}

internal expect object TvRemoteDiscovery : TvRemoteDiscoverySource {
    override fun discoverServices(): Flow<List<DiscoveredTvDevice>>
}
