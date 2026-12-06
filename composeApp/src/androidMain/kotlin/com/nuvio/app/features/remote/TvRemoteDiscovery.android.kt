package com.nuvio.app.features.remote

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.annotation.RequiresApi
import co.touchlab.kermit.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

internal actual object TvRemoteDiscovery : TvRemoteDiscoverySource {
    private val log = Logger.withTag("TvRemoteDiscovery.Android")
    private var appContext: Context? = null
    // Shared daemon executor that is never shut down, preventing NsdManager's async
    // onServiceInfoCallbackUnregistered() from throwing RejectedExecutionException on ConnectivityThread.
    private val sharedApi34Executor: Executor by lazy {
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "NuvioTvRemoteNsd").apply { isDaemon = true }
        }
    }

    fun initialize(context: Context) {
        appContext = context.applicationContext
    }

    actual override fun discoverServices(): Flow<List<DiscoveredTvDevice>> = callbackFlow {
        val context = appContext
        val nsdManager = context?.getSystemService(Context.NSD_SERVICE) as? NsdManager
        if (context == null || nsdManager == null) {
            log.w { "NsdManager unavailable; skipping LAN TV discovery" }
            trySend(emptyList())
            awaitClose {}
            return@callbackFlow
        }

        val multicastLock = acquireMulticastLock(context)
        val isClosed = AtomicBoolean(false)
        val discoveredByServiceName = ConcurrentHashMap<String, DiscoveredTvDevice>()
        val api34Callbacks = ConcurrentHashMap<String, NsdManager.ServiceInfoCallback>()
        val api34Executor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Executor { command ->
                sharedApi34Executor.execute {
                    if (!isClosed.get()) {
                        runCatching { command.run() }
                    }
                }
            }
        } else {
            null
        }
        val legacyResolveQueue = Channel<NsdServiceInfo>(Channel.UNLIMITED)

        fun emitSnapshot() {
            if (!isClosed.get()) {
                trySend(discoveredByServiceName.values.sortedBy { it.serviceName })
            }
        }

        val legacyResolverJob = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            launch(Dispatchers.IO) {
                for (pending in legacyResolveQueue) {
                    val resolved = resolveLegacy(nsdManager, pending) ?: continue
                    val device = resolved.toDiscoveredTvDevice() ?: continue
                    discoveredByServiceName[device.serviceName] = device
                    emitSnapshot()
                }
            }
        } else {
            null
        }

        val discoveryListener = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                log.w { "NSD start discovery failed errorCode=$errorCode" }
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                log.d { "NSD stop discovery failed errorCode=$errorCode" }
            }

            override fun onDiscoveryStarted(serviceType: String) {
                log.i { "NSD discovery started type=$serviceType" }
            }

            override fun onDiscoveryStopped(serviceType: String) {
                log.i { "NSD discovery stopped type=$serviceType" }
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                val name = serviceInfo.serviceName ?: return
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && api34Executor != null) {
                    registerApi34Callback(
                        nsdManager = nsdManager,
                        serviceInfo = serviceInfo,
                        executor = api34Executor,
                        callbacks = api34Callbacks,
                        onResolved = { device ->
                            discoveredByServiceName[device.serviceName] = device
                            emitSnapshot()
                        },
                        onLost = { lostName ->
                            if (discoveredByServiceName.remove(lostName) != null) {
                                emitSnapshot()
                            }
                        },
                    )
                } else {
                    legacyResolveQueue.trySend(serviceInfo)
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                val name = serviceInfo.serviceName ?: return
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    api34Callbacks.remove(name)?.let { cb ->
                        runCatching { nsdManager.unregisterServiceInfoCallback(cb) }
                    }
                }
                if (discoveredByServiceName.remove(name) != null) {
                    emitSnapshot()
                }
            }
        }

        trySend(emptyList())
        val started = runCatching {
            nsdManager.discoverServices(
                TvRemoteProtocol.MDNS_SERVICE_TYPE,
                NsdManager.PROTOCOL_DNS_SD,
                discoveryListener,
            )
            true
        }.getOrElse { error ->
            log.w(error) { "Failed to start NSD discovery" }
            false
        }

        awaitClose {
            isClosed.set(true)
            legacyResolverJob?.cancel()
            legacyResolveQueue.close()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                api34Callbacks.values.forEach { cb ->
                    runCatching { nsdManager.unregisterServiceInfoCallback(cb) }
                }
                api34Callbacks.clear()
            }
            if (started) {
                runCatching { nsdManager.stopServiceDiscovery(discoveryListener) }
            }
            runCatching {
                if (multicastLock?.isHeld == true) multicastLock.release()
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun registerApi34Callback(
        nsdManager: NsdManager,
        serviceInfo: NsdServiceInfo,
        executor: Executor,
        callbacks: ConcurrentHashMap<String, NsdManager.ServiceInfoCallback>,
        onResolved: (DiscoveredTvDevice) -> Unit,
        onLost: (String) -> Unit,
    ) {
        val name = serviceInfo.serviceName ?: return
        callbacks.remove(name)?.let { existing ->
            runCatching { nsdManager.unregisterServiceInfoCallback(existing) }
        }
        val callback = object : NsdManager.ServiceInfoCallback {
            override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                log.w { "NSD service info callback registration failed name=$name error=$errorCode" }
            }

            override fun onServiceUpdated(updated: NsdServiceInfo) {
                updated.toDiscoveredTvDevice()?.let(onResolved)
            }

            override fun onServiceLost() {
                onLost(name)
            }

            override fun onServiceInfoCallbackUnregistered() = Unit
        }
        callbacks[name] = callback
        runCatching {
            nsdManager.registerServiceInfoCallback(serviceInfo, executor, callback)
        }.onFailure { error ->
            callbacks.remove(name)
            log.w(error) { "registerServiceInfoCallback failed for $name" }
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun resolveLegacy(
        nsdManager: NsdManager,
        serviceInfo: NsdServiceInfo,
    ): NsdServiceInfo? = withTimeoutOrNull(4_000L) {
        suspendCancellableCoroutine { cont ->
            val listener = object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                    log.d { "NSD legacy resolve failed name=${info.serviceName} error=$errorCode" }
                    if (cont.isActive) cont.resume(null)
                }

                override fun onServiceResolved(info: NsdServiceInfo) {
                    if (cont.isActive) cont.resume(info)
                }
            }
            runCatching {
                nsdManager.resolveService(serviceInfo, listener)
            }.onFailure { error ->
                log.d(error) { "resolveService threw for ${serviceInfo.serviceName}" }
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    private fun NsdServiceInfo.toDiscoveredTvDevice(): DiscoveredTvDevice? {
        val name = serviceName?.takeIf { it.isNotBlank() } ?: return null
        val port = port.takeIf { it > 0 } ?: return null
        val host = selectPreferredHostAddress() ?: return null
        val raw = runCatching { attributes }.getOrNull().orEmpty()
        return parseDiscoveredTvDevice(
            serviceName = name,
            host = host,
            port = port,
            attributes = raw,
        )
    }

    internal fun parseDiscoveredTvDevice(
        serviceName: String,
        host: String,
        port: Int,
        attributes: Map<String, ByteArray?>,
    ): DiscoveredTvDevice? {
        if (serviceName.isBlank() || host.isBlank() || port <= 0) return null
        val txt = buildMap {
            for ((key, value) in attributes) {
                if (value != null) {
                    put(key, value.decodeToString())
                }
            }
        }
        val accountHash = txt[TvRemoteProtocol.TXT_USER_HASH].orEmpty()
        val lanRaw = txt[TvRemoteProtocol.TXT_LAN_PAIRING]?.trim()?.lowercase()
        val lanPairingAllowed = lanRaw == "1" || lanRaw == "true"
        return DiscoveredTvDevice(
            serviceName = serviceName,
            host = host,
            port = port,
            protocolVersion = txt[TvRemoteProtocol.TXT_VERSION]?.toIntOrNull()
                ?: TvRemoteProtocol.PROTOCOL_VERSION,
            deviceId = txt[TvRemoteProtocol.TXT_DEVICE_ID].orEmpty(),
            deviceName = txt[TvRemoteProtocol.TXT_DEVICE_NAME].orEmpty().ifBlank { serviceName },
            accountHash = accountHash,
            profileId = txt[TvRemoteProtocol.TXT_PROFILE_ID]?.toIntOrNull(),
            profileName = txt[TvRemoteProtocol.TXT_PROFILE_NAME].orEmpty(),
            appVersion = txt[TvRemoteProtocol.TXT_APP_VERSION].orEmpty(),
            isSignedIn = accountHash.isNotBlank(),
            lanPairingAllowed = lanPairingAllowed,
        )
    }

    @Suppress("DEPRECATION")
    private fun NsdServiceInfo.selectPreferredHostAddress(): String? {
        val addresses: List<InetAddress> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            hostAddresses.orEmpty()
        } else {
            listOfNotNull(host)
        }
        val preferred = addresses.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?: addresses.firstOrNull { !it.isLoopbackAddress && !it.isLinkLocalAddress }
            ?: addresses.firstOrNull()
            ?: return null
        return preferred.hostAddress?.substringBefore('%')
    }

    private fun acquireMulticastLock(context: Context): WifiManager.MulticastLock? =
        runCatching {
            val wifi = context.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return null
            wifi.createMulticastLock("NuvioMobileRemoteMdns").apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()
}
