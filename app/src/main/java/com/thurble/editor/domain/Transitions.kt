package com.thurble.editor.domain

enum class TransitionKind(val label: String) {
    CROSS_DISSOLVE("Cross Dissolve"),
    SLIDE_LEFT("Slide Kiri"),
    SLIDE_RIGHT("Slide Kanan"),
    SLIDE_UP("Slide Atas"),
    SLIDE_DOWN("Slide Bawah"),
    ZOOM_IN("Zoom In"),
    ZOOM_OUT("Zoom Out"),
    SPIN("Spin"),
    POP("Pop"),
    WHIP_PAN("Whip Pan")
}

/** Transisi masuk dibangun dari keyframe, sehingga identik di preview GL dan ekspor FFmpeg. */
object Transitions {
    private data class Step(val prop: AnimProp, val from: Float, val easing: Easing)

    fun apply(layer: Layer, kind: TransitionKind, durationMs: Long = 600L): Layer {
        val d = durationMs.coerceIn(100L, (layer.durationMs / 2).coerceAtLeast(100L))
        val ease = Easing.EaseOut
        val steps: List<Step> = when (kind) {
            TransitionKind.CROSS_DISSOLVE -> listOf(Step(AnimProp.OPACITY, 0f, Easing.Linear))
            TransitionKind.SLIDE_LEFT -> listOf(Step(AnimProp.POSITION_X, 1f, ease))
            TransitionKind.SLIDE_RIGHT -> listOf(Step(AnimProp.POSITION_X, -1f, ease))
            TransitionKind.SLIDE_UP -> listOf(Step(AnimProp.POSITION_Y, 1f, ease))
            TransitionKind.SLIDE_DOWN -> listOf(Step(AnimProp.POSITION_Y, -1f, ease))
            TransitionKind.ZOOM_IN -> listOf(
                Step(AnimProp.SCALE_X, 0.3f, ease), Step(AnimProp.SCALE_Y, 0.3f, ease), Step(AnimProp.OPACITY, 0f, Easing.Linear)
            )
            TransitionKind.ZOOM_OUT -> listOf(
                Step(AnimProp.SCALE_X, 1.8f, ease), Step(AnimProp.SCALE_Y, 1.8f, ease), Step(AnimProp.OPACITY, 0f, Easing.Linear)
            )
            TransitionKind.SPIN -> listOf(
                Step(AnimProp.ROTATION, -180f, ease), Step(AnimProp.SCALE_X, 0.2f, ease),
                Step(AnimProp.SCALE_Y, 0.2f, ease), Step(AnimProp.OPACITY, 0f, Easing.Linear)
            )
            TransitionKind.POP -> listOf(
                Step(AnimProp.SCALE_X, 0f, Easing.Overshoot), Step(AnimProp.SCALE_Y, 0f, Easing.Overshoot)
            )
            TransitionKind.WHIP_PAN -> listOf(
                Step(AnimProp.POSITION_X, 1.4f, Easing.cubic(0.2f, 0.9f, 0.3f, 1f)),
                Step(AnimProp.BLUR, 0.6f, Easing.EaseOut)
            )
        }
        var tracks = layer.tracks
        for (s in steps) {
            val end = layer.baseValue(s.prop)
            val kept = tracks[s.prop].orEmpty().filter { it.timeMs > d }
            tracks = tracks + (s.prop to (listOf(Keyframe(0L, s.from, s.easing), Keyframe(d, end)) + kept))
        }
        return layer.copy(tracks = tracks)
    }
}
