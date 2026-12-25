package fr.luba.poc.camera

import fr.luba.poc.ble.RobotBle
import fr.luba.poc.vision.PhoneCamera
import fr.luba.poc.vision.PhoneCameraSettings

/**
 * One choice of camera for both ends: the picture the pilot shows (photo camera, [ObstaclePhotoUi.camera]) and the
 * picture the gateway watches for obstacles ([PhoneCameraSettings.usePhone]). The gateway phone's own camera, or the
 * mower's camera through the Mammotion stream. The two settings used to be set apart (Camera page and camera setup),
 * so the pilot could show one picture while the gateway watched the other.
 */
object CameraSource {
    /** [current] switched to the gateway phone's camera or to the mower's: only the source changes, never the layout. */
    fun settingsFor(current: PhoneCameraSettings, gateway: Boolean): PhoneCameraSettings = current.copy(usePhone = gateway)

    /** Photo camera for [gateway], keeping [mowerCamera] (front or right) when going to the mower's camera. */
    fun photoCamera(gateway: Boolean, mowerCamera: Int): Int =
        if (gateway) ObstaclePhotoUi.CAMERA_GATEWAY else if (mowerCamera == ObstaclePhotoUi.CAMERA_RIGHT) ObstaclePhotoUi.CAMERA_RIGHT else ObstaclePhotoUi.CAMERA_FRONT

    /** Applies the choice on this phone and sends the gateway's part to it (no effect while it is not connected). */
    fun choose(robot: RobotBle, gateway: Boolean, mowerCamera: Int = ObstaclePhotoUi.CAMERA_FRONT) {
        robot.setObstaclePhotoCamera(photoCamera(gateway, mowerCamera))
        val s = PhoneCamera.settings.value
        if (s.usePhone != gateway) PhoneCamera.update(settingsFor(s, gateway))
        robot.pushPhoneCamera()
    }
}
