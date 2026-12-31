package com.alsayed.gatekeeper

import android.graphics.Path

object ShieldPaths {
    fun createLeftBlade(): Path = Path().apply {
        moveTo(42.0f, 76.5f)
        cubicTo(16.5f, 62.0f, 16.5f, 30.0f, 42.0f, 15.5f)
        cubicTo(26.5f, 31.5f, 26.5f, 60.5f, 42.0f, 76.5f)
        close()
    }

    fun createRightBlade(): Path = Path().apply {
        moveTo(58.0f, 76.5f)
        cubicTo(83.5f, 62.0f, 83.5f, 30.0f, 58.0f, 15.5f)
        cubicTo(73.5f, 31.5f, 73.5f, 60.5f, 58.0f, 76.5f)
        close()
    }

    fun createTorso(): Path = Path().apply {
        moveTo(50f, 43.0f)
        cubicTo(57.4f, 46.2f, 56.6f, 61.0f, 50f, 77.0f)
        cubicTo(43.4f, 61.0f, 42.6f, 46.2f, 50f, 43.0f)
        close()
    }
}
