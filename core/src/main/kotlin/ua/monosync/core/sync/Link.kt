package ua.monosync.core.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.Semaphore
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.thread

/** What the QR code on the PC carries: where to find it and the shared key. */
@Serializable
data class Pairing(val hosts: List<String>, val port: Int, val key: String, val name: String = "") {
    fun code() = "monosync:1?h=${hosts.joinToString(",")}&p=$port&k=$key&n=${URLEncoder.encode(name, "UTF-8")}"

    companion object {
        fun newKey(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) })

        fun parse(text: String): Pairing? = runCatching {
            val t = text.trim()
            if (!t.startsWith("monosync:1?")) return null
            val q = t.substringAfter('?').split('&').associate { it.substringBefore('=') to it.substringAfter('=') }
            val hosts = q.getValue("h").split(',').filter { h -> h.split('.').let { p -> p.size == 4 && p.all { it.toInt() in 0..255 } } }
            val port = q.getValue("p").toInt()
            val key = q.getValue("k")
            if (hosts.isEmpty() || port !in 1..65535 || Base64.getUrlDecoder().decode(key).size != 32) null
            else Pairing(hosts, port, key, URLDecoder.decode(q["n"].orEmpty(), "UTF-8").take(60))
        }.getOrNull()
    }
}

@Serializable
data class SyncRequest(val op: String, val rev: String = "", val patch: Patch? = null, val device: String = "", val bell: Int = 0, val skin: SkinPart? = null, val driveAt: Long = 0, val drive: DriveKey? = null)

@Serializable
data class SyncReply(val status: String, val snapshot: Snapshot? = null, val skin: SkinPart? = null, val driveAt: Long = 0, val drive: DriveKey? = null) {
    companion object {
        const val OK = "ok"
        const val SAME = "same"
        const val CONFLICT = "conflict"
        const val DEMO = "demo"
    }
}

class WrongKey : IOException("wrong key")

private const val MAGIC = 0x4d53594e
private const val FRAME_LIMIT = 48 shl 20
private const val TEXT_LIMIT = 192 shl 20

private fun hmac(key: ByteArray, label: String, vararg parts: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run {
    init(SecretKeySpec(key, "HmacSHA256"))
    update(label.toByteArray())
    parts.forEach(::update)
    doFinal()
}

private fun rawKey(key: String) = Base64.getUrlDecoder().decode(key)

/** An encrypted conversation: both sides prove they know the key, then talk in AES-GCM frames. */
internal class Channel(private val socket: Socket, key: ByteArray, server: Boolean) : Closeable {
    private val input = DataInputStream(socket.getInputStream().buffered())
    private val output = DataOutputStream(socket.getOutputStream().buffered())
    private val sendKey: SecretKeySpec
    private val readKey: SecretKeySpec
    private var sent = 0L
    private var got = 0L

    init {
        val mine = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val theirs = ByteArray(32)
        val proof = ByteArray(32)
        val client: ByteArray
        val host: ByteArray
        if (server) {
            if (input.readInt() != MAGIC) throw IOException("not a monosync phone")
            input.readFully(theirs)
            client = theirs; host = mine
            output.write(host)
            output.write(hmac(key, "pc", client, host))
            output.flush()
            input.readFully(proof)
            if (!MessageDigest.isEqual(proof, hmac(key, "phone", client, host))) throw WrongKey()
        } else {
            client = mine
            output.writeInt(MAGIC)
            output.write(client)
            output.flush()
            input.readFully(theirs)
            host = theirs
            input.readFully(proof)
            if (!MessageDigest.isEqual(proof, hmac(key, "pc", client, host))) throw WrongKey()
            output.write(hmac(key, "phone", client, host))
            output.flush()
        }
        val toPc = SecretKeySpec(hmac(key, "to pc", client, host), "AES")
        val toPhone = SecretKeySpec(hmac(key, "to phone", client, host), "AES")
        sendKey = if (server) toPhone else toPc
        readKey = if (server) toPc else toPhone
    }

    private fun cipher(mode: Int, key: SecretKeySpec, n: Long) = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, key, GCMParameterSpec(128, ByteArray(12) { i -> if (i < 4) 0 else (n ushr (8 * (11 - i))).toByte() }))
    }

    fun send(text: String) {
        val packed = ByteArrayOutputStream().also { b -> GZIPOutputStream(b).use { it.write(text.toByteArray()) } }.toByteArray()
        val body = cipher(Cipher.ENCRYPT_MODE, sendKey, sent++).doFinal(packed)
        if (body.size > FRAME_LIMIT) throw IOException("too much data")
        output.writeInt(body.size)
        output.write(body)
        output.flush()
    }

    fun read(): String {
        val size = input.readInt()
        if (size !in 16..FRAME_LIMIT) throw IOException("bad frame")
        val body = ByteArray(size).also(input::readFully)
        val packed = cipher(Cipher.DECRYPT_MODE, readKey, got++).doFinal(body)
        val out = ByteArrayOutputStream()
        GZIPInputStream(ByteArrayInputStream(packed)).use { z ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = z.read(buf)
                if (n < 0) break
                if (out.size() + n > TEXT_LIMIT) throw IOException("too much data")
                out.write(buf, 0, n)
            }
        }
        return out.toString("UTF-8")
    }

    override fun close() = socket.close()
}

internal fun bellCode(key: String, full: Boolean) = hmac(rawKey(key), if (full) "ring all" else "ring").copyOf(16)
private fun hello(key: String) = "monosync?".toByteArray() + hmac(rawKey(key), "find").copyOf(16)
private fun here(key: String) = "monosync!".toByteArray() + hmac(rawKey(key), "here").copyOf(16)

/** The PC side. [handle] answers one request at a time. */
class LinkServer(private val key: String, port: Int = 0, private val handle: (SyncRequest) -> SyncReply) : Closeable {
    private val tcp = runCatching { ServerSocket(port) }.getOrElse { ServerSocket(0) }
    private val udp = runCatching { DatagramSocket(tcp.localPort) }.getOrNull()
    private val slots = Semaphore(4)
    @Volatile private var open = true
    val port get() = tcp.localPort
    /** The phone that asked last. */
    @Volatile var peer: String? = null
        private set

    init {
        thread(isDaemon = true, name = "sync-tcp") {
            while (open) {
                val s = runCatching { tcp.accept() }.getOrNull() ?: if (open && !tcp.isClosed) { Thread.sleep(200); continue } else break
                if (!slots.tryAcquire()) { s.close(); continue }
                thread(isDaemon = true, name = "sync-peer") { try { serve(s) } catch (_: Exception) { } finally { runCatching { s.close() }; slots.release() } }
            }
        }
        if (udp != null) thread(isDaemon = true, name = "sync-find") {
            val ask = hello(key)
            while (open) runCatching {
                val p = DatagramPacket(ByteArray(64), 64)
                udp!!.receive(p)
                if (p.data.copyOf(p.length).contentEquals(ask)) here(key).let { udp!!.send(DatagramPacket(it, it.size, p.address, p.port)) }
            }.onFailure { if (open) Thread.sleep(200) }
        }
    }

    private fun serve(s: Socket) {
        s.soTimeout = 10_000
        s.tcpNoDelay = true
        // Someone who only holds the line open must not take the place of the phone.
        val late = thread(isDaemon = true, name = "sync-late") { try { Thread.sleep(15_000); s.close() } catch (_: InterruptedException) { } }
        val channel = try { Channel(s, rawKey(key), server = true) } finally { late.interrupt() }
        channel.use { ch ->
            s.soTimeout = 60_000
            peer = s.inetAddress.hostAddress
            while (open) {
                val req = syncJson.decodeFromString<SyncRequest>(ch.read())
                ch.send(syncJson.encodeToString(synchronized(this) { handle(req) }))
            }
        }
    }

    override fun close() { open = false; tcp.close(); udp?.close() }

    companion object {
        /** Addresses of this computer in the home network. */
        fun addresses(): List<String> = runCatching {
            NetworkInterface.getNetworkInterfaces().asSequence()
                .filter { it.isUp && !it.isLoopback && !it.isPointToPoint && !Regex("docker|veth|br-|virbr|vmnet|vbox|virtual|hyper-v|wsl|tailscale|zerotier", RegexOption.IGNORE_CASE).containsMatchIn(it.name + " " + it.displayName) }
                .flatMap { it.inetAddresses.asSequence() }
                .filter { it is Inet4Address && it.isSiteLocalAddress }
                .mapNotNull { it.hostAddress }.distinct()
                .sortedBy { if (it.startsWith("192.168.")) 0 else 1 }.take(4).toList()
        }.getOrDefault(emptyList())
    }
}

/** The phone side. */
class LinkClient private constructor(private val ch: Channel, val host: String) : Closeable {
    fun ask(req: SyncRequest): SyncReply {
        ch.send(syncJson.encodeToString(req))
        return syncJson.decodeFromString(ch.read())
    }

    override fun close() = ch.close()

    companion object {
        /** Tries the known addresses, then looks for the PC in the network: the router may have given it a new one. */
        fun connect(p: Pairing, connectMs: Int = 2_500): LinkClient {
            var wrong: WrongKey? = null
            fun open(host: String): LinkClient? {
                val s = Socket()
                return try {
                    s.connect(InetSocketAddress(host, p.port), connectMs)
                    s.soTimeout = 10_000
                    s.tcpNoDelay = true
                    Channel(s, rawKey(p.key), server = false).let { s.soTimeout = 60_000; LinkClient(it, host) }
                } catch (e: WrongKey) { wrong = e; s.close(); null } catch (_: IOException) { s.close(); null }
            }
            p.hosts.forEach { h -> open(h)?.let { return it } }
            find(p)?.takeIf { it !in p.hosts }?.let { h -> open(h)?.let { return it } }
            throw wrong ?: IOException("PC not found")
        }

        private fun find(p: Pairing): String? = runCatching {
            DatagramSocket().use { s ->
                s.broadcast = true
                s.soTimeout = 700
                val ask = hello(p.key)
                val want = here(p.key)
                val to = NetworkInterface.getNetworkInterfaces().asSequence().filter { it.isUp && !it.isLoopback }
                    .flatMap { it.interfaceAddresses.asSequence() }.mapNotNull { it.broadcast }.toList() + InetAddress.getByName("255.255.255.255")
                repeat(2) {
                    to.forEach { runCatching { s.send(DatagramPacket(ask, ask.size, it, p.port)) } }
                    val r = DatagramPacket(ByteArray(64), 64)
                    val until = System.nanoTime() + 700_000_000
                    while (System.nanoTime() < until && runCatching { s.receive(r) }.isSuccess) {
                        if (r.data.copyOf(r.length).contentEquals(want)) return@use r.address.hostAddress
                    }
                }
                null
            }
        }.getOrNull()
    }
}
