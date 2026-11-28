package com.fiha.record.model

enum class AspectRatioOption(val label: String, val ratio: Float?) {
    FREE("Free", null),
    RATIO_9_16("9:16", 9f / 16f),
    RATIO_16_9("16:9", 16f / 9f),
    RATIO_1_1("1:1", 1f / 1f),
    RATIO_4_3("4:3", 4f / 3f)
}

data class RecordingArea(
    val x: Int = 100,
    val y: Int = 200,
    val width: Int = 600,
    val height: Int = 800,
    val ratio: AspectRatioOption = AspectRatioOption.RATIO_9_16
)
