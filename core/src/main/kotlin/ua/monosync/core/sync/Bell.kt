package ua.monosync.core.sync

import java.io.Closeable
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import kotlin.concurrent.thread

/** The PC rings, the phone comes to sync. Only the paired PC can ring. */
class Bell(key: String, private val onRing: (full: Boolean) -> Unit) : Closeable {
    private val udp = runCatching { DatagramSocket(PORT) }.getOrElse { DatagramSocket(0) }
    val port get() = udp.localPort

    init {
        val soft = note(key, false); val full = note(key, true)
        thread(isDaemon = true, name = "sync-bell") {
            var last = 0L
            while (!udp.isClosed) runCatching {
                val p = DatagramPacket(ByteArray(64), 64)
                udp.receive(p)
                val got = p.data.copyOf(p.length)
                val all = got.contentEquals(full)
                if (!all && !got.contentEquals(soft)) return@runCatching
                val now = System.nanoTime()
                if (now - last > 1_500_000_000) { last = now; onRing(all) }
            }.onFailure { if (!udp.isClosed) Thread.sleep(200) }
        }
    }

    override fun close() = udp.close()

    companion object {
        const val PORT = 47619
        private fun note(key: String, full: Boolean) = "monosync~".toByteArray() + bellCode(key, full)

        fun ring(host: String, port: Int, key: String, full: Boolean) = runCatching {
            DatagramSocket().use { s -> note(key, full).let { s.send(DatagramPacket(it, it.size, InetAddress.getByName(host), port)) } }
        }.isSuccess
    }
}
