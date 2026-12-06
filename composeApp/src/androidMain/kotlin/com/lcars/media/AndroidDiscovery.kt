package com.lcars.media

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import com.lcars.media.sync.RemoteDevice
import com.lcars.media.sync.SERVICE_TYPE
import com.lcars.media.sync.Via
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.net.Inet4Address

/** Advertises this phone and finds PCs/phones running LCARS Media using Android's built-in DNS-SD. */
class AndroidDiscovery(context: Context) : DeviceDiscovery {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val main = Handler(Looper.getMainLooper())
    private val _devices = MutableStateFlow<List<RemoteDevice>>(emptyList())
    override val devices: StateFlow<List<RemoteDevice>> = _devices.asStateFlow()

    private var registeredName: String? = null
    private var started = false
    private val pending = ArrayDeque<NsdServiceInfo>()
    private var resolving = false

    private val registration = object : NsdManager.RegistrationListener {
        override fun onServiceRegistered(info: NsdServiceInfo) {
            registeredName = info.serviceName
        }
        override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {}
        override fun onServiceUnregistered(info: NsdServiceInfo) {}
        override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) {}
    }

    private val discovery = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(serviceType: String) {}
        override fun onDiscoveryStopped(serviceType: String) {}
        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}

        override fun onServiceFound(info: NsdServiceInfo) {
            if (info.serviceName == registeredName) return
            main.post {
                pending.addLast(info)
                resolveNext()
            }
        }

        override fun onServiceLost(info: NsdServiceInfo) {
            _devices.update { list -> list.filterNot { it.name == info.serviceName } }
        }
    }

    /** Older Android versions can only resolve one service at a time, so resolves are queued. */
    private fun resolveNext() {
        if (resolving) return
        val next = pending.removeFirstOrNull() ?: return
        resolving = true
        @Suppress("DEPRECATION")
        nsd.resolveService(next, object : NsdManager.ResolveListener {
            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                main.post {
                    resolving = false
                    resolveNext()
                }
            }

            override fun onServiceResolved(info: NsdServiceInfo) {
                @Suppress("DEPRECATION")
                val address = info.host
                val host = (address as? Inet4Address)?.hostAddress ?: address?.hostAddress
                if (host != null && info.serviceName != registeredName && host !in lanAddresses()) {
                    val device = RemoteDevice(info.serviceName, host, info.port, Via.WIFI)
                    _devices.update { list -> list.filterNot { it.name == device.name } + device }
                }
                main.post {
                    resolving = false
                    resolveNext()
                }
            }
        })
    }

    override fun start(name: String, port: Int) {
        if (started) return
        started = true
        val info = NsdServiceInfo().apply {
            serviceName = name
            serviceType = SERVICE_TYPE
            setPort(port)
        }
        runCatching { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, registration) }
        runCatching { nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discovery) }
    }

    override fun stop() {
        if (!started) return
        started = false
        runCatching { nsd.unregisterService(registration) }
        runCatching { nsd.stopServiceDiscovery(discovery) }
    }
}
