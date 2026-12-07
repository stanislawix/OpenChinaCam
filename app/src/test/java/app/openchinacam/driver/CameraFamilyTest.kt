package app.openchinacam.driver

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull

class CameraFamilyTest {
    @Test fun detectsKnownPrefixes() {
        assertEquals(CameraFamily.ZIOT, detectFamily("ZIOTA_880012345678"))
        assertEquals(CameraFamily.V380, detectFamily("MV10000001"))
        assertEquals(CameraFamily.ICSEE, detectFamily("robot_A1B2C3"))
        assertEquals(CameraFamily.ICSEE, detectFamily("beward_12ab"))
        assertEquals(CameraFamily.YOOSEE, detectFamily("GW_AP_5532"))
        assertEquals(CameraFamily.CAMHI, detectFamily("IPCAM-7781"))
    }

    @Test fun rejectsUnknownAndWrongCase() {
        for (s in listOf("MyHomeNet", "ZIOT", "ziota_1", "MVNO-Home", "")) assertNull(s, detectFamily(s))
    }

    @Test fun metadata() {
        assertEquals("Z-IOT i klony", CameraFamily.ZIOT.displayName)
        assertEquals(true, CameraFamily.ZIOT.supported)
        assertEquals(CameraShape.BULB, CameraFamily.ZIOT.defaultShape)
        assertEquals(CameraShape.CUBE, CameraFamily.V380.defaultShape)
    }
}
