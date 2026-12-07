package app.openchinacam.protocol.ziot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ZiotSetupFrameTest {
    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
    private fun String.hexToBytes() = ByteArray(length / 2) { substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    @Test fun encodesAscii() = assertEquals(
        "8686002d000100280001074f43432d6c6162096861736c6f31323334113139322e3136382e302e35303a38383832003c780d",
        ZiotSetupFrame.encode("OCC-lab", "haslo1234", "192.168.0.50:8882", 60).toHex())

    @Test fun encodesVendorServer() = assertEquals(
        "86860036000100310001094d79486f6d654e65740e74616a6e652d6861736c6f2d3939137369672e6770733535352e6e65743a38383832003c050d",
        ZiotSetupFrame.encode("MyHomeNet", "tajne-haslo-99", "sig.gps555.net:8882", 60).toHex())

    @Test fun encodesUtf8ByteLengths() = assertEquals(
        "868600300001002b000107c5bbc3b3c582770f7a61c5bcc3b3c582c48767c499c59b0e31302e34322e302e313a38383832003c750d",
        ZiotSetupFrame.encode("Żółw", "zażółćgęś", "10.42.0.1:8882", 60).toHex())

    @Test fun decodesUid() = assertEquals("880012345678",
        ZiotSetupFrame.decodeUid("86860015000000108001000c383830303132333435363738800d".hexToBytes()))

    @Test fun rejectsBadXor() { assertThrows(ZiotProtocolException::class.java) {
        ZiotSetupFrame.decodeUid("86860015000000108001000c383830303132333435363738810d".hexToBytes()) } }

    @Test fun rejectsWrongMagic() { assertThrows(ZiotProtocolException::class.java) {
        ZiotSetupFrame.decodeUid("87860015000000108001000c383830303132333435363738800d".hexToBytes()) } }

    @Test fun rejectsTruncated() { assertThrows(ZiotProtocolException::class.java) {
        ZiotSetupFrame.decodeUid("8686001500000010800100".hexToBytes()) } }
}
