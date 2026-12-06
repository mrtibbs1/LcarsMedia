package com.lcars.media

import com.lcars.media.sync.RemoteDevice
import com.lcars.media.sync.SERVICE_TYPE
import com.lcars.media.sync.Via
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.net.InetAddress
import javax.jmdns.JmDNS
import javax.jmdns.ServiceEvent
import javax.jmdns.ServiceInfo
import javax.jmdns.ServiceListener
import kotlin.concurrent.thread

/** mDNS/DNS-SD via JmDNS: compatible with Android's NsdManager, so the PC and phone find each other. */
class DesktopDiscovery : DeviceDiscovery {
    private val type = "$SERVICE_TYPE.local."
    private val _devices = MutableStateFlow<List<RemoteDevice>>(emptyList())
    override val devices: StateFlow<List<RemoteDevice>> = _devices.asStateFlow()

    @Volatile private var jmdns: JmDNS? = null
    private var myName = ""

    private val listener = object : ServiceListener {
        override fun serviceAdded(event: ServiceEvent) {
            jmdns?.requestServiceInfo(event.type, event.name)
        }

        override fun serviceRemoved(event: ServiceEvent) {
            _devices.update { list -> list.filterNot { it.name == event.name } }
        }

        override fun serviceResolved(event: ServiceEvent) {
            val info = event.info ?: return
            if (event.name == myName) return
            val host = info.inet4Addresses.firstOrNull()?.hostAddress
                ?: info.hostAddresses.firstOrNull()
                ?: return
            if (host in lanAddresses()) return // ourselves on another adapter
            val device = RemoteDevice(event.name, host, info.port, Via.WIFI)
            _devices.update { list -> list.filterNot { it.name == device.name } + device }
        }
    }

    override fun start(name: String, port: Int) {
        myName = name
        thread(isDaemon = true, name = "lcars-mdns") {
            try {
                val address = lanAddresses().firstOrNull()?.let { InetAddress.getByName(it) } ?: InetAddress.getLocalHost()
                val dns = JmDNS.create(address, name)
                jmdns = dns
                dns.registerService(ServiceInfo.create(type, name, port, "LCARS Media"))
                dns.addServiceListener(type, listener)
            } catch (e: Exception) {
                System.err.println("LCARS discovery unavailable: ${e.message}")
            }
        }
    }

    override fun stop() {
        val dns = jmdns ?: return
        jmdns = null
        thread(isDaemon = true) {
            runCatching {
                dns.unregisterAllServices()
                dns.close()
            }
        }
    }
}
