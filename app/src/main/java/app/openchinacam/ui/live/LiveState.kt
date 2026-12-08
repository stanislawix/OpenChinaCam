package app.openchinacam.ui.live

import androidx.compose.ui.graphics.ImageBitmap

enum class LivePhase { WAITING, LIVE, NOT_REPORTING }

enum class Dir { UP, DOWN, LEFT, RIGHT }

data class LiveState(
    val phase: LivePhase = LivePhase.WAITING,
    val frame: ImageBitmap? = null,
    val night: Boolean = false,
    val light: Boolean = false,
    val sound: Boolean = true,
    val talking: Boolean = false,
    val talkLevel: Float = 0f,
    val fps: Int = 0,
    val cameraServer: String = "",
    val phoneIp: String? = null,
)
