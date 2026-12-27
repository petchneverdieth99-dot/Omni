package com.omni.browser.browser

import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import com.omni.browser.util.Ui
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

private const val TUNNEL_MTU = 1500
private const val TUNNEL_ADDRESS = "10.77.0.2"
private const val TUNNEL_WORKERS = 4
private const val DNS_QUERY_TIMEOUT_MS = 4000
private const val DNS_MAX_MESSAGE = 4096

/**
 * 21.0: the DNS choices. [SYSTEM] leaves the phone's own resolver in charge.
 */
object DnsProviders {

    const val SYSTEM = "system"

    class Provider(val id: String, val label: String, val primary: String, val secondary: String)

    val all: List<Provider> = listOf(
        Provider("cloudflare", "Cloudflare (1.1.1.1)", "1.1.1.1", "1.0.0.1"),
        Provider("opendns", "OpenDNS", "208.67.222.222", "208.67.220.220"),
        Provider("google", "Google Public DNS (8.8.8.8)", "8.8.8.8", "8.8.4.4")
    )

    fun find(id: String): Provider? = all.firstOrNull { it.id == id }
}

/**
 * 21.0: reads and writes the IPv4 + UDP packets of a DNS query, with no Android classes, so
 * the byte handling can be checked on its own.
 */
object DnsPacket {

    class Query(val srcIp: ByteArray, val dstIp: ByteArray, val srcPort: Int, val payload: ByteArray)

    /** The DNS query carried by an IPv4/UDP packet to port 53, or null for anything else. */
    fun parseQuery(p: ByteArray): Query? {
        if (p.size < 28) return null
        if (((p[0].toInt() shr 4) and 0x0f) != 4) return null
        val ihl = (p[0].toInt() and 0x0f) * 4
        if (ihl < 20 || p.size < ihl + 8) return null
        if ((p[9].toInt() and 0xff) != 17) return null
        val end = minOf(u16(p, 2), p.size)
        val srcPort = u16(p, ihl)
        val dstPort = u16(p, ihl + 2)
        if (dstPort != 53) return null
        val start = ihl + 8
        val stop = minOf(ihl + u16(p, ihl + 4), end)
        if (stop <= start) return null
        return Query(p.copyOfRange(12, 16), p.copyOfRange(16, 20), srcPort, p.copyOfRange(start, stop))
    }

    /** The packet that answers [query]: from the DNS server back to the asking app. */
    fun buildReply(query: Query, payload: ByteArray): ByteArray {
        val total = 28 + payload.size
        val out = ByteArray(total)
        out[0] = 0x45.toByte()
        put16(out, 2, total)
        put16(out, 6, 0x4000)
        out[8] = 64.toByte()
        out[9] = 17.toByte()
        query.dstIp.copyInto(out, 12)
        query.srcIp.copyInto(out, 16)
        put16(out, 10, checksum(out, 0, 20))
        put16(out, 20, 53)
        put16(out, 22, query.srcPort)
        put16(out, 24, 8 + payload.size)
        // the UDP checksum stays 0: it is optional over IPv4
        payload.copyInto(out, 28)
        return out
    }

    private fun u16(p: ByteArray, i: Int): Int =
        ((p[i].toInt() and 0xff) shl 8) or (p[i + 1].toInt() and 0xff)

    private fun put16(out: ByteArray, i: Int, value: Int) {
        out[i] = (value shr 8).toByte()
        out[i + 1] = value.toByte()
    }

    private fun checksum(buf: ByteArray, off: Int, len: Int): Int {
        var sum = 0L
        var i = off
        val end = off + len
        while (i + 1 < end) {
            sum += (((buf[i].toInt() and 0xff) shl 8) or (buf[i + 1].toInt() and 0xff)).toLong()
            i += 2
        }
        if (i < end) sum += ((buf[i].toInt() and 0xff) shl 8).toLong()
        while ((sum shr 16) != 0L) sum = (sum and 0xffffL) + (sum shr 16)
        return (sum.inv() and 0xffffL).toInt()
    }
}

/**
 * 21.0: changes the DNS server the phone asks. Android only lets a VPN set DNS servers, so while
 * this service runs, every app's DNS questions go to the chosen provider (Cloudflare, OpenDNS or
 * Google). Only the DNS addresses are routed through the tunnel; all other traffic is untouched.
 * The answers come from the provider through a socket that is excluded from the tunnel.
 *
 * It is off by default. The reader gives the VPN permission once, and turns it off again by
 * choosing "System default".
 */
class DnsVpnService : VpnService() {

    private var tunnel: ParcelFileDescriptor? = null
    private var workers: ExecutorService? = null
    private val writeLock = Any()
    @Volatile private var running = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopTunnel()
            stopSelf()
            return START_NOT_STICKY
        }
        val providerId: String = intent?.getStringExtra(EXTRA_PROVIDER) ?: ""
        val provider = DnsProviders.find(providerId)
        if (provider == null || !startTunnel(provider)) {
            stopTunnel()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onRevoke() {
        // the reader took the VPN permission back in the system settings
        stopTunnel()
        stopSelf()
    }

    override fun onDestroy() {
        stopTunnel()
        super.onDestroy()
    }

    private fun startTunnel(provider: DnsProviders.Provider): Boolean {
        stopTunnel()
        val pfd: ParcelFileDescriptor? = try {
            Builder()
                .setSession("Omni DNS: " + provider.label)
                .setMtu(TUNNEL_MTU)
                .addAddress(TUNNEL_ADDRESS, 32)
                .addDnsServer(provider.primary)
                .addDnsServer(provider.secondary)
                .addRoute(provider.primary, 32)
                .addRoute(provider.secondary, 32)
                .establish()
        } catch (t: Throwable) {
            null
        }
        if (pfd == null) {
            Ui.toast(this, "Could not change DNS. Check that no other VPN is on.")
            return false
        }
        tunnel = pfd
        running = true
        active = true
        val pool = Executors.newFixedThreadPool(TUNNEL_WORKERS)
        workers = pool
        val reader = Thread(Runnable { readLoop(pfd, pool) }, "omni-dns-reader")
        reader.isDaemon = true
        reader.start()
        return true
    }

    private fun readLoop(pfd: ParcelFileDescriptor, pool: ExecutorService) {
        val input = FileInputStream(pfd.fileDescriptor)
        val output = FileOutputStream(pfd.fileDescriptor)
        val buffer = ByteArray(TUNNEL_MTU)
        try {
            while (running) {
                val length = input.read(buffer)
                if (length < 0) break
                if (length == 0) continue
                val packet = buffer.copyOf(length)
                pool.execute { answer(packet, output) }
            }
        } catch (t: Throwable) {
            // the tunnel was closed: stop, revoke or a new choice
        }
    }

    private fun answer(packet: ByteArray, output: FileOutputStream) {
        val query = DnsPacket.parseQuery(packet) ?: return
        val reply = forward(query) ?: return
        val frame = DnsPacket.buildReply(query, reply)
        if (frame.size > TUNNEL_MTU) return
        synchronized(writeLock) {
            try {
                output.write(frame)
            } catch (t: Throwable) {
                // the tunnel is gone
            }
        }
    }

    /** Sends the question to the provider and returns its answer, or null when there is none. */
    private fun forward(query: DnsPacket.Query): ByteArray? {
        var socket: DatagramSocket? = null
        return try {
            val s = DatagramSocket()
            socket = s
            // the socket must bypass the tunnel, or the question would loop back into it
            if (!protect(s)) return null
            s.soTimeout = DNS_QUERY_TIMEOUT_MS
            val server = InetAddress.getByAddress(query.dstIp)
            s.send(DatagramPacket(query.payload, query.payload.size, server, 53))
            val buffer = ByteArray(DNS_MAX_MESSAGE)
            val response = DatagramPacket(buffer, buffer.size)
            s.receive(response)
            buffer.copyOf(response.length)
        } catch (t: Throwable) {
            null
        } finally {
            try {
                socket?.close()
            } catch (t: Throwable) {
                // ignore
            }
        }
    }

    private fun stopTunnel() {
        running = false
        active = false
        workers?.shutdownNow()
        workers = null
        try {
            tunnel?.close()
        } catch (t: Throwable) {
            // ignore
        }
        tunnel = null
    }

    companion object {
        const val ACTION_STOP = "com.omni.browser.DNS_STOP"
        const val EXTRA_PROVIDER = "provider"

        /** True while the DNS tunnel is up in this process. */
        @Volatile
        var active = false

        fun start(context: Context, providerId: String) {
            context.startService(
                Intent(context, DnsVpnService::class.java).putExtra(EXTRA_PROVIDER, providerId)
            )
        }

        fun stop(context: Context) {
            if (!active) return
            context.startService(Intent(context, DnsVpnService::class.java).setAction(ACTION_STOP))
        }
    }
}
