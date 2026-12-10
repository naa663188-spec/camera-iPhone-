package com.tonecam.app

const val LIVE_W = 540
const val LIVE_H = 720
const val LIVE_FPS = 15
const val PRE_FRAMES = 22
const val POST_FRAMES = 22

enum class Ratio(val label: String, val w: Int, val h: Int) {
    R34("3:4", 3, 4),
    R916("9:16", 9, 16),
    R11("1:1", 1, 1)
}

enum class Look(
    val label: String,
    val warmR: Float, val warmB: Float,
    val sat: Float, val vib: Float,
    val gamma: Float, val contrast: Float, val lift: Float,
    val detail: Float, val clarity: Float
) {
    STANDARD("Standard", 1.040f, 0.955f, 1.04f, 0.22f, 0.95f, 0.50f, 0.010f, 0.35f, 0.38f),
    RICH("Rich Contrast", 1.035f, 0.960f, 1.06f, 0.20f, 0.96f, 0.75f, 0.006f, 0.40f, 0.42f),
    VIBRANT("Vibrant", 1.030f, 0.965f, 1.10f, 0.45f, 0.95f, 0.55f, 0.010f, 0.35f, 0.38f),
    WARM("Warm", 1.080f, 0.905f, 1.05f, 0.22f, 0.95f, 0.50f, 0.010f, 0.35f, 0.38f),
    COOL("Cool", 0.965f, 1.040f, 1.03f, 0.20f, 0.95f, 0.50f, 0.010f, 0.35f, 0.38f)
}
