package tv.aura.phone

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.math.BigInteger
import java.security.MessageDigest

/** Just enough protocol buffers for Google's TV remote and pairing messages: numbers and byte strings. */
class Proto {
    private val out = ByteArrayOutputStream()

    fun int(field: Int, value: Int) = apply { varint(field shl 3); varint(value) }
    fun bytes(field: Int, value: ByteArray) = apply { varint(field shl 3 or 2); varint(value.size); out.write(value) }
    fun text(field: Int, value: String) = bytes(field, value.toByteArray())
    fun message(field: Int, value: Proto) = bytes(field, value.done())
    fun done(): ByteArray = out.toByteArray()

    private fun varint(value: Int) {
        var rest = value
        while (rest and 0x7f.inv() != 0) {
            out.write(rest and 0x7f or 0x80)
            rest = rest ushr 7
        }
        out.write(rest)
    }

    class Fields(private val values: Map<Int, Any>) {
        fun int(field: Int) = values[field] as? Long
        fun bytes(field: Int) = values[field] as? ByteArray
        fun message(field: Int) = bytes(field)?.let(::read)
        fun has(field: Int) = field in values
    }

    companion object {
        fun read(data: ByteArray): Fields {
            val values = mutableMapOf<Int, Any>()
            var at = 0
            fun varint(): Long {
                var value = 0L
                var shift = 0
                while (at < data.size) {
                    val b = data[at++].toInt()
                    value = value or ((b and 0x7f).toLong() shl shift)
                    if (b and 0x80 == 0) break
                    shift += 7
                }
                return value
            }
            while (at < data.size) {
                val tag = varint().toInt()
                when (tag and 7) {
                    0 -> values[tag ushr 3] = varint()
                    2 -> {
                        val size = varint().toInt().coerceIn(0, data.size - at)
                        values[tag ushr 3] = data.copyOfRange(at, at + size)
                        at += size
                    }
                    1 -> at += 8
                    5 -> at += 4
                    else -> break
                }
            }
            return Fields(values)
        }

        /** Each message on the wire is preceded by its length. */
        fun send(out: OutputStream, message: ByteArray) {
            val framed = ByteArrayOutputStream()
            var size = message.size
            while (size >= 0x80) {
                framed.write(size and 0x7f or 0x80)
                size = size ushr 7
            }
            framed.write(size)
            framed.write(message)
            out.write(framed.toByteArray())
            out.flush()
        }

        fun receive(input: InputStream): ByteArray {
            var size = 0
            var shift = 0
            while (true) {
                val b = input.read()
                if (b < 0) throw EOFException()
                size = size or (b and 0x7f shl shift)
                if (b and 0x80 == 0) break
                shift += 7
                if (shift > 21) throw EOFException("bad length")
            }
            val data = ByteArray(size)
            var read = 0
            while (read < size) {
                val n = input.read(data, read, size - read)
                if (n < 0) throw EOFException()
                read += n
            }
            return data
        }
    }
}

private const val SHORT_PRESS = 3

fun keyMessage(code: Int) = Proto().message(10, Proto().int(1, code).int(2, SHORT_PRESS)).done()
fun appLinkMessage(link: String) = Proto().message(90, Proto().text(1, link)).done()

private fun unsigned(n: BigInteger): ByteArray = n.toByteArray().let { if (it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it }

/** The secret that proves we saw the code on the TV, or null if the code was typed wrong. */
fun pairingSecret(
    clientModulus: BigInteger, clientExponent: BigInteger,
    serverModulus: BigInteger, serverExponent: BigInteger, code: String,
): ByteArray? {
    if (!code.matches(Regex("[0-9a-fA-F]{6}"))) return null
    val digest = MessageDigest.getInstance("SHA-256")
    listOf(clientModulus, clientExponent, serverModulus, serverExponent).forEach { digest.update(unsigned(it)) }
    digest.update(byteArrayOf(code.substring(2, 4).toInt(16).toByte(), code.substring(4, 6).toInt(16).toByte()))
    val hash = digest.digest()
    return hash.takeIf { it[0] == code.substring(0, 2).toInt(16).toByte() }
}
