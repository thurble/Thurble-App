package com.thurble.editor.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyframeInterpolatorTest {

    private fun two(easing: Easing = Easing.Linear, from: Float = 0f, to: Float = 100f) =
        listOf(Keyframe(0L, from, easing), Keyframe(1000L, to))

    @Test
    fun linearMidpointIsHalfway() {
        assertEquals(50f, KeyframeInterpolator.valueAt(two(), 500L, 0f), 0.001f)
    }

    @Test
    fun valueBeforeFirstKeyframeClampsToFirst() {
        val kfs = listOf(Keyframe(200L, 10f), Keyframe(800L, 20f))
        assertEquals(10f, KeyframeInterpolator.valueAt(kfs, 0L, 99f), 0.001f)
    }

    @Test
    fun valueAfterLastKeyframeClampsToLast() {
        assertEquals(100f, KeyframeInterpolator.valueAt(two(), 5000L, 0f), 0.001f)
    }

    @Test
    fun emptyKeyframesReturnDefault() {
        assertEquals(7.5f, KeyframeInterpolator.valueAt(emptyList(), 123L, 7.5f), 0.001f)
    }

    @Test
    fun singleKeyframeAlwaysReturnsItsValue() {
        val kfs = listOf(Keyframe(500L, 42f))
        assertEquals(42f, KeyframeInterpolator.valueAt(kfs, 0L, 0f), 0.001f)
        assertEquals(42f, KeyframeInterpolator.valueAt(kfs, 900L, 0f), 0.001f)
    }

    @Test
    fun easeInStartsSlowerThanLinear() {
        val v = KeyframeInterpolator.valueAt(two(Easing.EaseIn), 250L, 0f)
        assertTrue("ease-in pada 25% harus < 25 tetapi $v", v < 25f)
    }

    @Test
    fun easeOutStartsFasterThanLinear() {
        val v = KeyframeInterpolator.valueAt(two(Easing.EaseOut), 250L, 0f)
        assertTrue("ease-out pada 25% harus > 25 tetapi $v", v > 25f)
    }

    @Test
    fun easeInOutIsSymmetricAtMidpoint() {
        assertEquals(50f, KeyframeInterpolator.valueAt(two(Easing.EaseInOut), 500L, 0f), 0.5f)
    }

    @Test
    fun overshootExceedsTargetBeforeSettling() {
        var max = 0f
        for (t in 0..1000 step 10) {
            max = maxOf(max, KeyframeInterpolator.valueAt(two(Easing.Overshoot), t.toLong(), 0f))
        }
        assertTrue("overshoot harus melewati 100 tetapi maks $max", max > 100f)
        assertEquals(100f, KeyframeInterpolator.valueAt(two(Easing.Overshoot), 1000L, 0f), 0.001f)
    }

    @Test
    fun cubicBezierHitsEndpoints() {
        val e = Easing.cubic(0.1f, 0.8f, 0.9f, 0.2f)
        assertEquals(0f, e.apply(0f), 0.0001f)
        assertEquals(1f, e.apply(1f), 0.0001f)
    }

    @Test
    fun lowDampingSpringOvershoots() {
        val e = Easing.springOf(0.15f, 300f)
        var max = 0f
        for (i in 0..200) max = maxOf(max, e.apply(i / 200f))
        assertTrue("spring redaman rendah harus overshoot, maks $max", max > 1.05f)
    }

    @Test
    fun springSettlesExactlyAtEnd() {
        for (d in listOf(0.15f, 0.5f, 1f)) {
            for (s in listOf(80f, 200f, 400f)) {
                assertEquals(1f, Easing.springOf(d, s).apply(1f), 0.0001f)
                assertEquals(0f, Easing.springOf(d, s).apply(0f), 0.0001f)
            }
        }
    }

    @Test
    fun upsertReplacesSameTimeAndKeepsOrder() {
        val list = listOf(Keyframe(0L, 1f), Keyframe(500L, 2f), Keyframe(1000L, 3f))
        val out = KeyframeInterpolator.upsert(list, Keyframe(500L, 9f))
        assertEquals(3, out.size)
        assertEquals(9f, out[1].value, 0.001f)
        val inserted = KeyframeInterpolator.upsert(out, Keyframe(250L, 5f))
        assertEquals(listOf(0L, 250L, 500L, 1000L), inserted.map { it.timeMs })
    }

    @Test
    fun removeDeletesOnlyMatchingKeyframe() {
        val list = listOf(Keyframe(0L, 1f), Keyframe(500L, 2f))
        val out = KeyframeInterpolator.remove(list, 500L)
        assertEquals(1, out.size)
        assertNull(KeyframeInterpolator.findNear(out, 900L, 50L))
        assertNotNull(KeyframeInterpolator.findNear(out, 20L, 50L))
    }

    @Test
    fun multiSegmentPicksCorrectSegmentAndEasing() {
        val kfs = listOf(
            Keyframe(0L, 0f, Easing.Linear),
            Keyframe(1000L, 100f, Easing.EaseIn),
            Keyframe(2000L, 0f)
        )
        assertEquals(50f, KeyframeInterpolator.valueAt(kfs, 500L, 0f), 0.001f)
        val v = KeyframeInterpolator.valueAt(kfs, 1500L, 0f)
        assertTrue("segmen kedua ease-in harus > 50 tetapi $v", v > 50f && v < 100f)
        assertEquals(KeyframeInterpolator.valueAt(kfs, 1000L, 0f), 100f, 0.001f)
    }
}
