package com.nuvio.app.features.remote

import co.touchlab.kermit.Logger
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.get
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import platform.Foundation.NSData
import platform.Foundation.NSNetService
import platform.Foundation.NSNetServiceBrowser
import platform.Foundation.NSNetServiceBrowserDelegateProtocol
import platform.Foundation.NSNetServiceDelegateProtocol
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.posix.AF_INET
import platform.posix.sockaddr
import platform.posix.sockaddr_in

internal actual object TvRemoteDiscovery : TvRemoteDiscoverySource {
    private val log = Logger.withTag("TvRemoteDiscovery.iOS")

    @OptIn(ExperimentalForeignApi::class)
    actual override fun discoverServices(): Flow<List<DiscoveredTvDevice>> = callbackFlow {
        val activeServices = mutableMapOf<String, NSNetService>()
        val resolvedDevices = mutableMapOf<String, DiscoveredTvDevice>()

        fun emitSnapshot() {
            trySend(resolvedDevices.values.sortedBy { it.serviceName })
        }

        val serviceDelegate = object : NSObject(), NSNetServiceDelegateProtocol {
            override fun netServiceDidResolveAddress(sender: NSNetService) {
                val device = sender.toDiscoveredTvDevice() ?: return
                resolvedDevices[device.serviceName] = device
                emitSnapshot()
            }

            override fun netService(sender: NSNetService, didNotResolve: Map<Any?, *>) {
                log.d { "Bonjour resolve failed name=${sender.name} error=$didNotResolve" }
            }
        }

        val browserDelegate = object : NSObject(), NSNetServiceBrowserDelegateProtocol {
            @ObjCSignatureOverride
            override fun netServiceBrowser(
                browser: NSNetServiceBrowser,
                didFindService: NSNetService,
                moreComing: Boolean,
            ) {
                val name = didFindService.name
                activeServices[name] = didFindService
                didFindService.delegate = serviceDelegate
                didFindService.resolveWithTimeout(5.0)
            }

            @ObjCSignatureOverride
            override fun netServiceBrowser(
                browser: NSNetServiceBrowser,
                didRemoveService: NSNetService,
                moreComing: Boolean,
            ) {
                val name = didRemoveService.name
                activeServices.remove(name)?.apply {
                    stop()
                    delegate = null
                }
                if (resolvedDevices.remove(name) != null) {
                    emitSnapshot()
                }
            }

            override fun netServiceBrowser(
                browser: NSNetServiceBrowser,
                didNotSearch: Map<Any?, *>,
            ) {
                log.w { "Bonjour search failed: $didNotSearch" }
            }
        }

        val browser = NSNetServiceBrowser()
        trySend(emptyList())

        dispatch_async(dispatch_get_main_queue()) {
            browser.delegate = browserDelegate
            browser.searchForServicesOfType(TvRemoteProtocol.MDNS_SERVICE_TYPE, inDomain = "local.")
            log.i { "Bonjour discovery started type=${TvRemoteProtocol.MDNS_SERVICE_TYPE}" }
        }

        awaitClose {
            dispatch_async(dispatch_get_main_queue()) {
                browser.stop()
                browser.delegate = null
                activeServices.values.forEach { service ->
                    service.stop()
                    service.delegate = null
                }
                activeServices.clear()
                resolvedDevices.clear()
            }
        }
    }

    @OptIn(ExperimentalForeignApi::class)
    private fun NSNetService.toDiscoveredTvDevice(): DiscoveredTvDevice? {
        val name = name.takeIf { it.isNotBlank() } ?: return null
        val resolvedPort = port.toInt().takeIf { it > 0 } ?: return null
        val host = extractIpv4Address(addresses) ?: hostName?.trimEnd('.') ?: return null
        val txt = parseTxtRecord(TXTRecordData())

        val accountHash = txt[TvRemoteProtocol.TXT_USER_HASH].orEmpty()
        val lanRaw = txt[TvRemoteProtocol.TXT_LAN_PAIRING]?.trim()?.lowercase()
        val lanPairingAllowed = lanRaw == "1" || lanRaw == "true"
        return DiscoveredTvDevice(
            serviceName = name,
            host = host,
            port = resolvedPort,
            protocolVersion = txt[TvRemoteProtocol.TXT_VERSION]?.toIntOrNull()
                ?: TvRemoteProtocol.PROTOCOL_VERSION,
            deviceId = txt[TvRemoteProtocol.TXT_DEVICE_ID].orEmpty(),
            deviceName = txt[TvRemoteProtocol.TXT_DEVICE_NAME].orEmpty().ifBlank { name },
            accountHash = accountHash,
            profileId = txt[TvRemoteProtocol.TXT_PROFILE_ID]?.toIntOrNull(),
            profileName = txt[TvRemoteProtocol.TXT_PROFILE_NAME].orEmpty(),
            appVersion = txt[TvRemoteProtocol.TXT_APP_VERSION].orEmpty(),
            isSignedIn = accountHash.isNotBlank(),
            lanPairingAllowed = lanPairingAllowed,
        )
    }

    @OptIn(ExperimentalForeignApi::class)
    private fun extractIpv4Address(addresses: List<*>?): String? {
        val list = addresses ?: return null
        for (entry in list) {
            val data = entry as? NSData ?: continue
            val rawBytes = data.bytes ?: continue
            val addr = rawBytes.reinterpret<sockaddr>()
            if (addr.pointed.sa_family.toInt() == AF_INET) {
                val sin = rawBytes.reinterpret<sockaddr_in>()
                val octets = sin.pointed.sin_addr.ptr.reinterpret<UByteVar>()
                val ip = "${octets[0]}.${octets[1]}.${octets[2]}.${octets[3]}"
                if (ip != "0.0.0.0" && !ip.startsWith("127.")) {
                    return ip
                }
            }
        }
        return null
    }

    private fun parseTxtRecord(data: NSData?): Map<String, String> {
        if (data == null) return emptyMap()
        val dict = NSNetService.dictionaryFromTXTRecordData(data)
        return buildMap {
            for ((key, value) in dict) {
                val keyStr = key as? String ?: continue
                val valueData = value as? NSData ?: continue
                val valueStr = NSString.create(data = valueData, encoding = NSUTF8StringEncoding) as String?
                    ?: continue
                put(keyStr, valueStr)
            }
        }
    }
}
