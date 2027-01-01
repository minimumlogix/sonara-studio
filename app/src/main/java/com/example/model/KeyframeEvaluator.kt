package com.example.model

import kotlin.math.sin

data class EvaluatedKeyframes(
    val scale: Float = 1.0f,
    val opacity: Float = 1.0f,
    val blurAdd: Float = 0.0f,
    val rotationDeg: Float = 0.0f,
    val offsetX: Float = 0.0f,
    val offsetY: Float = 0.0f,
) {
    val isNeutral: Boolean
        get() = scale == 1f && opacity == 1f && blurAdd == 0f &&
            rotationDeg == 0f && offsetX == 0f && offsetY == 0f
}

data class KeyframePropertySpec(
    val name: String,
    val shortLabel: String,
    val defaultValue: Float,
    val minValue: Float,
    val maxValue: Float,
    val unit: String,
    val decimals: Int,
    val colorHex: Long,
)

object KeyframeEvaluator {
    const val PROP_SCALE = "Scale"
    const val PROP_OPACITY = "Opacity"
    const val PROP_BLUR = "Blur"
    const val PROP_ROTATION = "Rotation"
    const val PROP_POS_X = "Position X"
    const val PROP_POS_Y = "Position Y"

    val properties: List<KeyframePropertySpec> = listOf(
        KeyframePropertySpec(PROP_SCALE, "SCL", 1.0f, 0.5f, 1.8f, "x", 2, 0xFF00E5C3),
        KeyframePropertySpec(PROP_OPACITY, "OPA", 1.0f, 0.05f, 1.0f, "", 2, 0xFF7C5CFF),
        KeyframePropertySpec(PROP_BLUR, "BLR", 0.0f, 0.0f, 1.0f, "", 2, 0xFF38BDF8),
        KeyframePropertySpec(PROP_ROTATION, "ROT", 0.0f, -45f, 45f, "°", 1, 0xFFF5A623),
        KeyframePropertySpec(PROP_POS_X, "X", 0.0f, -0.35f, 0.35f, "", 2, 0xFFFF4D6A),
        KeyframePropertySpec(PROP_POS_Y, "Y", 0.0f, -0.35f, 0.35f, "", 2, 0xFFA3E635),
    )

    fun specFor(property: String): KeyframePropertySpec =
        properties.firstOrNull { it.name.equals(property, ignoreCase = true) } ?: properties.first()

    fun evaluate(keyframes: List<Keyframe>, timeMs: Long): EvaluatedKeyframes {
        if (keyframes.isEmpty()) return EvaluatedKeyframes()
        return EvaluatedKeyframes(
            scale = evaluateProperty(keyframes, PROP_SCALE, timeMs, 1.0f).coerceIn(0.4f, 2.2f),
            opacity = evaluateProperty(keyframes, PROP_OPACITY, timeMs, 1.0f).coerceIn(0.05f, 1.0f),
            blurAdd = evaluateProperty(keyframes, PROP_BLUR, timeMs, 0.0f).coerceIn(0f, 1.0f),
            rotationDeg = evaluateProperty(keyframes, PROP_ROTATION, timeMs, 0.0f).coerceIn(-180f, 180f),
            offsetX = evaluateProperty(keyframes, PROP_POS_X, timeMs, 0.0f).coerceIn(-0.45f, 0.45f),
            offsetY = evaluateProperty(keyframes, PROP_POS_Y, timeMs, 0.0f).coerceIn(-0.45f, 0.45f),
        )
    }

    fun evaluateProperty(
        keyframes: List<Keyframe>,
        property: String,
        timeMs: Long,
        defaultValue: Float,
    ): Float {
        val matching = keyframes
            .filter { it.property.equals(property, ignoreCase = true) }
            .sortedBy { it.timeMs }
        if (matching.isEmpty()) return defaultValue
        if (matching.size == 1) return matching[0].value
        if (timeMs <= matching.first().timeMs) return matching.first().value
        if (timeMs >= matching.last().timeMs) return matching.last().value

        for (i in 0 until matching.size - 1) {
            val a = matching[i]
            val b = matching[i + 1]
            if (timeMs in a.timeMs..b.timeMs) {
                val span = (b.timeMs - a.timeMs).coerceAtLeast(1L).toFloat()
                val rawT = ((timeMs - a.timeMs).toFloat() / span).coerceIn(0f, 1f)
                val eased = applyEasing(rawT, a.easing)
                return a.value + (b.value - a.value) * eased
            }
        }
        return matching.last().value
    }

    fun applyEasing(t: Float, easing: KeyframeEasing): Float {
        val x = t.coerceIn(0f, 1f)
        return when (easing) {
            KeyframeEasing.LINEAR -> x
            KeyframeEasing.EASE_IN_OUT -> x * x * (3f - 2f * x)
            KeyframeEasing.CUBIC_BEZIER -> {
                // Smooth cubic ease-in-out approximating CSS (0.42, 0, 0.58, 1)
                if (x < 0.5f) 4f * x * x * x else 1f - ((-2f * x + 2f) * (-2f * x + 2f) * (-2f * x + 2f)) / 2f
            }
            KeyframeEasing.BOUNCE -> {
                // Subtle musical bounce overshoot at end
                if (x >= 1f) 1f else {
                    val inv = 1f - x
                    1f - inv * inv * kotlin.math.abs(sin(x * Math.PI * 2.5).toFloat() * 0.35f + (1f - x * 0.6f))
                }.coerceIn(0f, 1.08f)
            }
        }
    }
}
