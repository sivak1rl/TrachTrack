package com.trachtrack.app.sync

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import androidx.glance.appwidget.updateAll
import com.trachtrack.app.data.AppDatabase
import com.trachtrack.app.data.CareEvent
import com.trachtrack.app.data.CareEventDao
import com.trachtrack.app.data.EventType
import com.trachtrack.app.wear.pushStatusToWatch
import com.trachtrack.app.widget.SuctionWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.math.BigInteger
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Two-device sync over the local network only — no internet, no cloud, no
 * accounts. Mirrors ios/TrachTrack/DeviceSync.swift; the wire format below is
 * a cross-platform contract like the CSV — change both or neither.
 *
 * Discovery: mDNS service "_trachtrack._tcp" (plus a manual ip:port fallback).
 * Session:   ephemeral ECDH P-256 -> HKDF-SHA256 -> AES-256-GCM frames; a
 *            6-digit PIN shown on the host is confirmed by HMAC before any
 *            care data flows, so a LAN eavesdropper or silent MITM gets nothing.
 * Frames:    [4-byte big-endian length][payload]; the two public-key frames are
 *            plaintext (65-byte X9.63 uncompressed points), everything after is
 *            AES-GCM combined format (12-byte nonce || ciphertext || 16-byte tag)
 *            sealing UTF-8 JSON.
 * Messages:  joiner -> {"kind":"confirm","mac":hex}      host -> same back
 *            joiner -> {"kind":"events","events":[...]}
 *            host   -> {"kind":"events","events":[...all, merged],"applied":n}
 *            joiner -> {"kind":"done","applied":n}
 * Events:    syncId, type (EventType name), timestamp/modifiedAt (epoch ms),
 *            deleted, and the nullable detail fields named as in CareEvent.
 * Merge:     by syncId; last-write-wins on modifiedAt, tombstone wins ties.
 */

const val SERVICE_TYPE = "_trachtrack._tcp."
private const val HKDF_SALT = "TrachTrackSync1"
private const val IO_TIMEOUT_MS = 30_000

data class SyncResult(val sent: Int, val received: Int)

data class DiscoveredDevice(val name: String, val host: String, val port: Int)

// ---------- JSON codec (wire contract) ----------

private fun JSONObject.optStringOrNull(key: String): String? =
    if (isNull(key)) null else optString(key)

private fun JSONObject.optIntOrNull(key: String): Int? =
    if (isNull(key)) null else optInt(key)

fun eventToJson(e: CareEvent): JSONObject = JSONObject().apply {
    put("syncId", e.syncId)
    put("type", e.type.name)
    put("timestamp", e.timestamp)
    put("modifiedAt", e.modifiedAt)
    put("deleted", e.deleted)
    put("secretionColor", e.secretionColor ?: JSONObject.NULL)
    put("secretionConsistency", e.secretionConsistency ?: JSONObject.NULL)
    put("secretionAmount", e.secretionAmount ?: JSONObject.NULL)
    put("feedAmountMl", e.feedAmountMl ?: JSONObject.NULL)
    put("feedMethod", e.feedMethod ?: JSONObject.NULL)
    put("o2Sat", e.o2Sat ?: JSONObject.NULL)
    put("heartRate", e.heartRate ?: JSONObject.NULL)
    put("medName", e.medName ?: JSONObject.NULL)
    put("medDose", e.medDose ?: JSONObject.NULL)
    put("note", e.note ?: JSONObject.NULL)
}

fun eventFromJson(o: JSONObject): CareEvent? {
    val type = runCatching { EventType.valueOf(o.getString("type")) }.getOrNull() ?: return null
    val syncId = o.optString("syncId")
    if (syncId.isEmpty()) return null
    return CareEvent(
        type = type,
        timestamp = o.getLong("timestamp"),
        syncId = syncId,
        modifiedAt = o.getLong("modifiedAt"),
        deleted = o.getBoolean("deleted"),
        secretionColor = o.optStringOrNull("secretionColor"),
        secretionConsistency = o.optStringOrNull("secretionConsistency"),
        secretionAmount = o.optStringOrNull("secretionAmount"),
        feedAmountMl = o.optIntOrNull("feedAmountMl"),
        feedMethod = o.optStringOrNull("feedMethod"),
        o2Sat = o.optIntOrNull("o2Sat"),
        heartRate = o.optIntOrNull("heartRate"),
        medName = o.optStringOrNull("medName"),
        medDose = o.optStringOrNull("medDose"),
        note = o.optStringOrNull("note")
    )
}

// ---------- Merge ----------

/** Applies remote events by syncId (LWW on modifiedAt, tombstone wins ties). Returns changes applied. */
suspend fun mergeRemoteEvents(dao: CareEventDao, remote: List<CareEvent>): Int {
    var applied = 0
    for (r in remote) {
        val local = dao.bySyncId(r.syncId)
        if (local == null) {
            dao.insert(r)
            applied++
        } else if (
            r.modifiedAt > local.modifiedAt ||
            (r.modifiedAt == local.modifiedAt && r.deleted && !local.deleted)
        ) {
            dao.update(r.copy(id = local.id))
            applied++
        }
    }
    return applied
}

private suspend fun afterMerge(context: Context, applied: Int) {
    if (applied > 0) {
        SuctionWidget().updateAll(context)
        pushStatusToWatch(context)
    }
}

// ---------- Crypto ----------

private class SyncCrypto(clientPub: ByteArray, hostPub: ByteArray, keyPair: KeyPair, peerPub: ByteArray) {
    private val aesKey: SecretKeySpec
    private val confirmKey: ByteArray
    private val random = SecureRandom()

    init {
        val params = (keyPair.public as ECPublicKey).params
        val agreement = KeyAgreement.getInstance("ECDH").apply {
            init(keyPair.private)
            doPhase(decodePublicKey(peerPub, params), true)
        }
        val okm = hkdf(
            ikm = agreement.generateSecret(),
            salt = HKDF_SALT.toByteArray(),
            info = clientPub + hostPub,
            length = 64
        )
        aesKey = SecretKeySpec(okm.copyOfRange(0, 32), "AES")
        confirmKey = okm.copyOfRange(32, 64)
    }

    fun seal(plaintext: ByteArray): ByteArray {
        val nonce = ByteArray(12).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, aesKey, GCMParameterSpec(128, nonce))
        return nonce + cipher.doFinal(plaintext)
    }

    fun open(sealed: ByteArray): ByteArray {
        require(sealed.size > 28) { "frame too short" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, aesKey, GCMParameterSpec(128, sealed.copyOfRange(0, 12)))
        return cipher.doFinal(sealed, 12, sealed.size - 12)
    }

    fun confirmMac(label: String, pin: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(confirmKey, "HmacSHA256"))
        return mac.doFinal("$label:$pin".toByteArray()).joinToString("") { "%02x".format(it) }
    }
}

private fun hkdf(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(salt, "HmacSHA256"))
    val prk = mac.doFinal(ikm)
    val out = ByteArray(length)
    var block = ByteArray(0)
    var pos = 0
    var counter = 1
    while (pos < length) {
        mac.init(SecretKeySpec(prk, "HmacSHA256"))
        mac.update(block)
        mac.update(info)
        mac.update(counter.toByte())
        block = mac.doFinal()
        val n = minOf(block.size, length - pos)
        System.arraycopy(block, 0, out, pos, n)
        pos += n
        counter++
    }
    return out
}

private fun generateKeyPair(): KeyPair =
    KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }
        .generateKeyPair()

/** X9.63 uncompressed point (0x04 || X || Y), CryptoKit's x963Representation. */
private fun encodePublicKey(key: java.security.PublicKey): ByteArray {
    val point = (key as ECPublicKey).w
    fun coord(v: BigInteger): ByteArray {
        val raw = v.toByteArray()
        val src = if (raw.size > 32) raw.copyOfRange(raw.size - 32, raw.size) else raw
        return ByteArray(32).also { System.arraycopy(src, 0, it, 32 - src.size, src.size) }
    }
    return byteArrayOf(4) + coord(point.affineX) + coord(point.affineY)
}

private fun decodePublicKey(bytes: ByteArray, params: ECParameterSpec): java.security.PublicKey {
    require(bytes.size == 65 && bytes[0].toInt() == 4) { "bad public key" }
    val point = ECPoint(
        BigInteger(1, bytes.copyOfRange(1, 33)),
        BigInteger(1, bytes.copyOfRange(33, 65))
    )
    return KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(point, params))
}

// ---------- Framing ----------

private fun DataOutputStream.writeFrame(payload: ByteArray) {
    writeInt(payload.size)
    write(payload)
    flush()
}

private fun DataInputStream.readFrame(): ByteArray {
    val length = readInt()
    require(length in 1..16_000_000) { "bad frame length" }
    return ByteArray(length).also(::readFully)
}

// ---------- Sessions ----------

private class SessionIo(socket: Socket) {
    val input = DataInputStream(socket.getInputStream().buffered())
    val output = DataOutputStream(socket.getOutputStream().buffered())
    lateinit var crypto: SyncCrypto

    fun sendJson(obj: JSONObject) = output.writeFrame(crypto.seal(obj.toString().toByteArray()))
    fun receiveJson(): JSONObject = JSONObject(String(crypto.open(input.readFrame())))
}

data class HostState(
    val status: String = "Starting…",
    val pin: String? = null,
    val address: String? = null,
    val result: SyncResult? = null,
    val error: String? = null
)

/**
 * Host side: advertise, accept one joiner, run the responder protocol.
 * Create per sheet-opening; call stop() when the sheet closes.
 */
class SyncHost(private val context: Context) {
    private val _state = MutableStateFlow(HostState())
    val state: StateFlow<HostState> = _state

    private var serverSocket: ServerSocket? = null
    private var registrationListener: NsdManager.RegistrationListener? = null

    suspend fun run() = withContext(Dispatchers.IO) {
        val pin = "%06d".format(SecureRandom().nextInt(1_000_000))
        try {
            val server = ServerSocket(0).also { serverSocket = it }
            advertise(server.localPort)
            _state.value = HostState(
                status = "Waiting for the other device…",
                pin = pin,
                address = localIpAddress()?.let { "$it:${server.localPort}" }
            )
            while (true) {
                val socket = server.accept()
                try {
                    socket.soTimeout = IO_TIMEOUT_MS
                    _state.value = _state.value.copy(status = "Connected — confirming PIN…")
                    val result = respond(socket, pin)
                    _state.value = _state.value.copy(
                        status = "Done", result = result, error = null
                    )
                    break
                } catch (e: Exception) {
                    // Wrong PIN or a dropped joiner: keep hosting for a retry.
                    _state.value = _state.value.copy(
                        status = "Waiting for the other device…",
                        error = e.message ?: "Connection failed — try again."
                    )
                } finally {
                    runCatching { socket.close() }
                }
            }
        } catch (e: Exception) {
            if (serverSocket?.isClosed != true) {
                _state.value = _state.value.copy(status = "Failed", error = e.message)
            }
        } finally {
            stop()
        }
    }

    private suspend fun respond(socket: Socket, pin: String): SyncResult {
        val io = SessionIo(socket)
        val keyPair = generateKeyPair()
        val hostPub = encodePublicKey(keyPair.public)
        val clientPub = io.input.readFrame()
        io.output.writeFrame(hostPub)
        io.crypto = SyncCrypto(clientPub, hostPub, keyPair, clientPub)

        val confirm = io.receiveJson()
        if (confirm.optString("kind") != "confirm" ||
            confirm.optString("mac") != io.crypto.confirmMac("joiner", pin)
        ) throw IllegalStateException("PIN did not match")
        io.sendJson(JSONObject().put("kind", "confirm").put("mac", io.crypto.confirmMac("host", pin)))

        val dao = AppDatabase.get(context).careEventDao()
        val request = io.receiveJson()
        require(request.optString("kind") == "events") { "unexpected message" }
        val remote = jsonToEvents(request.getJSONArray("events"))
        val applied = mergeRemoteEvents(dao, remote)

        val all = dao.allIncludingDeleted()
        io.sendJson(JSONObject().apply {
            put("kind", "events")
            put("applied", applied)
            put("events", JSONArray().also { arr -> all.forEach { arr.put(eventToJson(it)) } })
        })

        val done = io.receiveJson()
        require(done.optString("kind") == "done") { "unexpected message" }
        afterMerge(context, applied)
        return SyncResult(sent = done.optInt("applied"), received = applied)
    }

    private fun advertise(port: Int) {
        val info = NsdServiceInfo().apply {
            serviceName = "TrachTrack on ${Build.MODEL}"
            serviceType = SERVICE_TYPE
            setPort(port)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(i: NsdServiceInfo) {}
            override fun onRegistrationFailed(i: NsdServiceInfo, err: Int) {}
            override fun onServiceUnregistered(i: NsdServiceInfo) {}
            override fun onUnregistrationFailed(i: NsdServiceInfo, err: Int) {}
        }
        registrationListener = listener
        nsdManager().registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
    }

    fun stop() {
        registrationListener?.let { runCatching { nsdManager().unregisterService(it) } }
        registrationListener = null
        runCatching { serverSocket?.close() }
    }

    private fun nsdManager() = context.getSystemService(Context.NSD_SERVICE) as NsdManager
}

/** Joiner side: connect to a discovered or manually entered host and sync. */
suspend fun joinAndSync(context: Context, host: String, port: Int, pin: String): SyncResult =
    withContext(Dispatchers.IO) {
        Socket(host, port).use { socket ->
            socket.soTimeout = IO_TIMEOUT_MS
            val io = SessionIo(socket)
            val keyPair = generateKeyPair()
            val clientPub = encodePublicKey(keyPair.public)
            io.output.writeFrame(clientPub)
            val hostPub = io.input.readFrame()
            io.crypto = SyncCrypto(clientPub, hostPub, keyPair, hostPub)

            io.sendJson(JSONObject().put("kind", "confirm").put("mac", io.crypto.confirmMac("joiner", pin)))
            val confirm = io.receiveJson()
            if (confirm.optString("kind") != "confirm" ||
                confirm.optString("mac") != io.crypto.confirmMac("host", pin)
            ) throw IllegalStateException("PIN did not match")

            val dao = AppDatabase.get(context).careEventDao()
            val mine = dao.allIncludingDeleted()
            io.sendJson(JSONObject().apply {
                put("kind", "events")
                put("events", JSONArray().also { arr -> mine.forEach { arr.put(eventToJson(it)) } })
            })

            val reply = io.receiveJson()
            require(reply.optString("kind") == "events") { "unexpected message" }
            val applied = mergeRemoteEvents(dao, jsonToEvents(reply.getJSONArray("events")))
            io.sendJson(JSONObject().put("kind", "done").put("applied", applied))

            afterMerge(context, applied)
            SyncResult(sent = reply.optInt("applied"), received = applied)
        }
    }

private fun jsonToEvents(arr: JSONArray): List<CareEvent> =
    (0 until arr.length()).mapNotNull { eventFromJson(arr.getJSONObject(it)) }

// ---------- Discovery ----------

/** Emits hosts advertising on the LAN while collected; stops discovery on cancel. */
fun discoverHosts(context: Context): Flow<DiscoveredDevice> = callbackFlow {
    val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    val listener = object : NsdManager.DiscoveryListener {
        override fun onServiceFound(info: NsdServiceInfo) {
            @Suppress("DEPRECATION")
            nsd.resolveService(info, object : NsdManager.ResolveListener {
                override fun onServiceResolved(resolved: NsdServiceInfo) {
                    val host = resolved.host?.hostAddress ?: return
                    trySend(DiscoveredDevice(resolved.serviceName, host, resolved.port))
                }
                override fun onResolveFailed(i: NsdServiceInfo, err: Int) {}
            })
        }
        override fun onServiceLost(info: NsdServiceInfo) {}
        override fun onDiscoveryStarted(type: String) {}
        override fun onDiscoveryStopped(type: String) {}
        override fun onStartDiscoveryFailed(type: String, err: Int) { close() }
        override fun onStopDiscoveryFailed(type: String, err: Int) {}
    }
    nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
    awaitClose { runCatching { nsd.stopServiceDiscovery(listener) } }
}

/** Best-guess LAN IPv4, for the manual-connect fallback shown on the host screen. */
fun localIpAddress(): String? =
    NetworkInterface.getNetworkInterfaces().asSequence()
        .filter { it.isUp && !it.isLoopback }
        .flatMap { it.inetAddresses.asSequence() }
        .firstOrNull { it.isSiteLocalAddress && it.address.size == 4 }
        ?.hostAddress
