package fr.luba.poc.camera

import fr.luba.poc.vision.PhoneCameraSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraSourceTest {
    @Test fun switchingKeepsTheLayout() {
        val s = PhoneCameraSettings(usePhone = true, quarterTurns = 1, cropLeft = 0.1, cropTop = 0.2)
        val mower = CameraSource.settingsFor(s, gateway = false)
        assertFalse(mower.usePhone)
        assertTrue("layout kept, so no calibration reset", mower.sameLayout(s))
        assertEquals(s.geometry, mower.geometry)
        assertTrue(CameraSource.settingsFor(mower, gateway = true).usePhone)
    }

    @Test fun photoCameraFollowsTheSource() {
        assertEquals(ObstaclePhotoUi.CAMERA_GATEWAY, CameraSource.photoCamera(true, ObstaclePhotoUi.CAMERA_RIGHT))
        assertEquals(ObstaclePhotoUi.CAMERA_RIGHT, CameraSource.photoCamera(false, ObstaclePhotoUi.CAMERA_RIGHT))
        assertEquals(ObstaclePhotoUi.CAMERA_FRONT, CameraSource.photoCamera(false, ObstaclePhotoUi.CAMERA_GATEWAY))
    }
}
