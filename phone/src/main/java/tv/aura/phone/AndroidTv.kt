package tv.aura.phone

import android.annotation.SuppressLint
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager
import javax.security.auth.x500.X500Principal
import kotlin.concurrent.thread
import tv.aura.link.Link

private const val ALIAS = "remote"
private const val PAIR_PORT = 6467
private const val REMOTE_PORT = 6466
// ping, key, power, volume, app link
private const val FEATURES = 1 or 2 or 32 or 64 or 512

/** This phone's identity to the TV. Made once and never leaves the Android keystore. */
private fun identity(): KeyStore {
    val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    if (!store.containsAlias(ALIAS)) {
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore").apply {
            initialize(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN or
                KeyProperties.PURPOSE_VERIFY or KeyProperties.PURPOSE_DECRYPT or KeyProperties.PURPOSE_ENCRYPT)
                .setCertificateSubject(X500Principal("CN=atvremote"))
                .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA1, KeyProperties.DIGEST_SHA256,
                    KeyProperties.DIGEST_SHA384, KeyProperties.DIGEST_SHA512)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1, KeyProperties.SIGNATURE_PADDING_RSA_PSS)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE, KeyProperties.ENCRYPTION_PADDING_RSA_PKCS1)
                .setRandomizedEncryptionRequired(false)
                .build())
            generateKeyPair()
        }
    }
    return store
}

/** The TV signs its own certificate, so it is remembered at pairing and compared ever after. */
@SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager")
private object AnyCertificate : X509TrustManager {
    override fun checkClientTrusted(chain: Array<X509Certificate>, type: String) = Unit
    override fun checkServerTrusted(chain: Array<X509Certificate>, type: String) = Unit
    override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
}

private fun connect(host: String, port: Int): SSLSocket {
    val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(identity(), null) }
    val tls = SSLContext.getInstance("TLS").apply { init(keys.keyManagers, arrayOf(AnyCertificate), null) }
    val socket = tls.socketFactory.createSocket() as SSLSocket
    socket.connect(java.net.InetSocketAddress(host, port), 4000)
    socket.soTimeout = 20_000 // the TV pings every few seconds
    socket.startHandshake()
    return socket
}

private fun SSLSocket.certificate() = session.peerCertificates[0] as X509Certificate
private fun fingerprint(certificate: X509Certificate) =
    Link.hex(MessageDigest.getInstance("SHA-256").digest(certificate.encoded))

/** Pairing, in two steps: [start] makes the TV show a code, [finish] sends it back. Call off the main thread. */
class Pairing(private val host: String) {
    private var socket: SSLSocket? = null

    private fun message() = Proto().int(1, 2).int(2, 200)

    private fun exchange(message: Proto, expect: Int) {
        val socket = socket!!
        Proto.send(socket.outputStream, message.done())
        val reply = Proto.read(Proto.receive(socket.inputStream))
        check(reply.int(2) == 200L && reply.has(expect)) { "The TV refused to pair" }
    }

    fun start() {
        socket = connect(host, PAIR_PORT)
        val hexadecimal = Proto().int(1, 3).int(2, 6)
        exchange(message().message(10, Proto().text(1, "atvremote").text(2, "Jarvis phone")), 11)
        exchange(message().message(20, Proto().message(1, hexadecimal).int(3, 1)), 20)
        exchange(message().message(30, Proto().message(1, hexadecimal).int(2, 1)), 31)
    }

    /** The TV's fingerprint, or null if the code was wrong. */
    fun finish(code: String): String? {
        val socket = socket ?: return null
        val mine = (identity().getCertificate(ALIAS) as X509Certificate).publicKey as RSAPublicKey
        val theirs = socket.certificate().publicKey as RSAPublicKey
        val secret = pairingSecret(mine.modulus, mine.publicExponent, theirs.modulus, theirs.publicExponent, code)
            ?: return null
        exchange(message().message(40, Proto().bytes(1, secret)), 41)
        return fingerprint(socket.certificate()).also { close() }
    }

    fun close() {
        runCatching { socket?.close() }
        socket = null
    }
}

/** A remote-control session with one paired TV. Sends are queued on their own thread. */
class Remote(private val host: String, private val pinned: String, private val status: (String) -> Unit) {
    private val queue = java.util.concurrent.Executors.newSingleThreadExecutor()
    @Volatile private var socket: SSLSocket? = null
    @Volatile private var screenOn = false
    @Volatile private var ready = java.util.concurrent.CountDownLatch(1)

    fun key(code: Int) = send(keyMessage(code))
    fun open(link: String) = send(appLinkMessage(link))
    /** Opens [link] once, and only if the TV is on. */
    fun openIfOn(link: String) {
        queue.execute {
            runCatching {
                val open = ensure()
                if (screenOn) synchronized(this) { Proto.send(open.outputStream, appLinkMessage(link)) }
                Thread.sleep(1000) // let the TV take it before the line closes
            }.onFailure(::failed)
        }
        close()
    }
    fun start() = queue.execute { runCatching { ensure() }.onFailure(::failed) }

    private fun send(message: ByteArray) = queue.execute {
        try {
            val open = ensure()
            synchronized(this) { Proto.send(open.outputStream, message) }
        } catch (e: Exception) {
            failed(e)
        }
    }

    private fun failed(e: Throwable) {
        Log.w("jarvis", "remote: $e")
        drop()
        status("Can’t reach it. Is it on, and on this Wi-Fi?")
    }

    private fun ensure(): SSLSocket {
        socket?.takeIf { !it.isClosed }?.let { return it }
        val open = connect(host, REMOTE_PORT)
        check(fingerprint(open.certificate()) == pinned) { "This is not the TV that was paired" }
        val started = java.util.concurrent.CountDownLatch(1)
        ready = started
        socket = open
        thread { listen(open) }
        check(started.await(5, java.util.concurrent.TimeUnit.SECONDS)) { "The TV did not start the session" }
        status("Connected")
        return open
    }

    private fun listen(open: SSLSocket) {
        var features = FEATURES
        fun reply(message: Proto) = synchronized(this) { Proto.send(open.outputStream, message.done()) }
        try {
            while (true) {
                val message = Proto.read(Proto.receive(open.inputStream))
                message.message(1)?.let { configure ->
                    features = features and (configure.int(1)?.toInt() ?: FEATURES)
                    val device = Proto().int(3, 1).text(4, "1").text(5, "atvremote").text(6, "1.0.0")
                    reply(Proto().message(1, Proto().int(1, features).message(2, device)))
                }
                if (message.has(2)) reply(Proto().message(2, Proto().int(1, features)))
                message.message(8)?.let { reply(Proto().message(9, Proto().int(1, it.int(1)?.toInt() ?: 0))) }
                message.message(40)?.let { screenOn = it.int(1) == 1L; ready.countDown() }
            }
        } catch (e: Exception) {
            if (socket === open) drop() // the next button press connects again
        }
    }

    private fun drop() {
        runCatching { socket?.close() }
        socket = null
    }

    fun close() {
        queue.execute { drop() }
        queue.shutdown()
    }
}
