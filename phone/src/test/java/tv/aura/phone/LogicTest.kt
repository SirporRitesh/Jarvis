package tv.aura.phone

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.aura.link.Link
import tv.aura.link.hideCodes
import java.math.BigInteger
import java.security.MessageDigest

class LogicTest {
    private fun bytes(hex: String) = hex.split(" ").map { it.toInt(16).toByte() }.toByteArray()

    @Test fun remoteMessagesMatchTheWireFormat() {
        assertArrayEquals(bytes("52 04 08 03 10 03"), keyMessage(3))
        assertArrayEquals(bytes("d2 05 03 0a 01 78"), appLinkMessage("x"))
    }

    @Test fun messagesCanBeReadBack() {
        val read = Proto.read(Proto().int(1, 300).bytes(2, byteArrayOf(9)).done())
        assertEquals(300L, read.int(1))
        assertArrayEquals(byteArrayOf(9), read.bytes(2))
        assertNull(read.bytes(7))
    }

    @Test fun thePairingCodeIsCheckedAgainstBothCertificates() {
        val n = BigInteger("c0ffee1234567890abcdef", 16)
        val e = BigInteger.valueOf(65537)
        // Leading zero bytes of the signed form must not be hashed.
        val part = n.toByteArray().dropWhile { it == 0.toByte() }.toByteArray()
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(part + e.toByteArray() + part + e.toByteArray() + bytes("ab cd"))
        val code = "%02X".format(hash[0]) + "ABCD"
        assertArrayEquals(hash, pairingSecret(n, e, n, e, code))
        val wrong = "%02X".format(hash[0] + 1 and 0xff) + "ABCD"
        assertNull(pairingSecret(n, e, n, e, wrong))
        assertNull(pairingSecret(n, e, n, e, "nothex"))
    }

    @Test fun onlyTheSharedKeyOpensAMessage() {
        val key = Link.newKey()
        val sealed = Link.seal(key, Link.REQUEST, "ring", now = 1_000_000)
        assertEquals("ring", Link.open(key, Link.REQUEST, sealed, now = 1_000_500))
        assertNull(Link.open(Link.newKey(), Link.REQUEST, sealed, now = 1_000_500))
        assertNull("a request sent back is not a reply", Link.open(key, Link.REPLY, sealed, now = 1_000_500))
        assertNull("too old", Link.open(key, Link.REQUEST, sealed, now = 2_000_000))
        assertNull(Link.open(key, Link.REQUEST, byteArrayOf(1, 2), now = 1_000_000))
        assertArrayEquals(key, Link.unhex(Link.hex(key)))
    }

    @Test fun oneTimeCodesAreNotShownOnTheTv() {
        assertEquals("(a code, hidden)", hideCodes("Your OTP is 482913. Do not share."))
        assertEquals("(a code, hidden)", hideCodes("123456 is your verification code"))
        assertEquals("(a code, hidden)", hideCodes("G-55821 is your Google code"))
        assertEquals("Dinner at 8?", hideCodes("Dinner at 8?"))
        assertEquals("Room 1204 is ready", hideCodes("Room 1204 is ready"))
    }
}
