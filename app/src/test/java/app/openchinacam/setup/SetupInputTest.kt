package app.openchinacam.setup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupInputTest {
    private fun err(t: String) = (parseServer(t) as Parsed.Invalid).reason

    @Test fun serverOk() {
        assertEquals(Parsed.Ok(ServerAddress("192.168.0.50", 8882)), parseServer("192.168.0.50:8882"))
        assertEquals(Parsed.Ok(ServerAddress("192.168.0.50", 8882)), parseServer("  192.168.0.50:8882 "))
        assertEquals(Parsed.Ok(ServerAddress("cam.local", 9000)), parseServer("cam.local:9000"))
        assertEquals("cam.local:9000", ServerAddress("cam.local", 9000).toString())
    }

    @Test fun serverErrors() {
        assertEquals(InputError.SERVER_NO_PORT, err("192.168.0.50"))
        assertEquals(InputError.SERVER_EMPTY, err(":8882"))
        assertEquals(InputError.SERVER_BAD_PORT, err("a:0"))
        assertEquals(InputError.SERVER_BAD_PORT, err("a:70000"))
        assertEquals(InputError.SERVER_BAD_PORT, err("a:x"))
        assertEquals(InputError.SERVER_HAS_SPACES, err("my server:8882"))
        assertEquals(InputError.SERVER_TOO_LONG, err("a".repeat(256) + ":8882"))
        assertTrue(parseServer("[fe80::1]:8882") is Parsed.Invalid)
    }

    @Test fun password() {
        assertEquals(InputError.PASSWORD_TOO_SHORT, checkPassword("1234567"))
        assertEquals(InputError.PASSWORD_TOO_LONG, checkPassword("a".repeat(64)))
        assertNull(checkPassword("zażółćgęś"))
    }

    @Test fun ssid() {
        assertEquals(InputError.SSID_TOO_LONG, checkSsid("a".repeat(33)))
        assertEquals(InputError.SSID_EMPTY, checkSsid(""))
        assertNull(checkSsid("Żółw"))
    }
}
