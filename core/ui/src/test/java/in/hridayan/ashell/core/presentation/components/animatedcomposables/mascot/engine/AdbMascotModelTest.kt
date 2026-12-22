package `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.engine

import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.AdbMascotClip
import `in`.hridayan.ashell.core.presentation.components.animatedcomposables.mascot.shapes.AdbMascotShapes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdbMascotModelTest {

    @Test
    fun sampleInto_interpolatesContinuouslyBetweenKeyframes() {
        val track = MascotTrack(
            times = floatArrayOf(0f, 10f),
            px = floatArrayOf(100f, 200f),
            py = floatArrayOf(50f),
            sx = floatArrayOf(1f, 2f),
            sy = floatArrayOf(1f),
            rot = floatArrayOf(350f, 10f),
            skew = floatArrayOf(0f),
            alpha = floatArrayOf(0f, 1f),
        )
        val out = MascotTransform()

        track.sampleInto(frame = 5f, out = out)

        assertEquals(150f, out.px, 0.001f)
        assertEquals(50f, out.py, 0.001f)
        assertEquals(1.5f, out.sx, 0.001f)
        assertEquals(1f, out.sy, 0.001f)
        assertEquals(360f, out.rot, 0.001f)
        assertEquals(0.5f, out.alpha, 0.001f)
    }

    @Test
    fun allClips_haveValidIndicesTracksAndHeadBodyLayers() {
        val maxShape = AdbMascotShapes.all.size
        assertTrue(maxShape > 0)

        for (clip in AdbMascotClip.entries) {
            val scene = clip.scene
            assertTrue("${clip.name} frameCount", scene.frameCount > 0)
            assertTrue("${clip.name} durationMs", scene.durationMs > 0L)
            assertTrue("${clip.name} tracks", scene.tracks.isNotEmpty())
            assertTrue("${clip.name} layers", scene.layers.isNotEmpty())
            assertTrue("${clip.name} has Head", scene.layers.any { it.bone == MascotBone.Head })
            assertTrue("${clip.name} has Body", scene.layers.any { it.bone == MascotBone.Body })

            for (layer in scene.layers) {
                assertTrue(
                    "${clip.name} shapeIndex=${layer.shapeIndex}",
                    layer.shapeIndex in 0 until maxShape,
                )
                assertTrue(
                    "${clip.name} trackIndex=${layer.trackIndex}",
                    layer.trackIndex in scene.tracks.indices,
                )
            }
        }
    }

    @Test
    fun lerpToward_blendsShortestAnglePath() {
        val current = MascotTransform(px = 10f, rot = 355f, alpha = 0.2f)
        val target = MascotTransform(px = 30f, rot = 5f, alpha = 1f)

        current.lerpToward(target, fraction = 0.5f)

        assertEquals(20f, current.px, 0.001f)
        assertEquals(360f, current.rot, 0.001f)
        assertEquals(0.6f, current.alpha, 0.001f)
    }

    @Test
    fun sampleInto_clampedCatmullRom_neverOvershootsFlatHold() {
        val track = MascotTrack(
            times = floatArrayOf(0f, 10f, 20f, 30f),
            px = floatArrayOf(0f, 100f, 100f, 0f),
            py = floatArrayOf(0f),
            sx = floatArrayOf(1f),
            sy = floatArrayOf(1f),
            rot = floatArrayOf(0f),
            skew = floatArrayOf(0f),
            alpha = floatArrayOf(1f),
        )
        val out = MascotTransform()

        track.sampleInto(frame = 15f, out = out)
        assertEquals(100f, out.px, 0.001f)

        track.sampleInto(frame = 5f, out = out)
        assertTrue(out.px in 0f..100f)
    }
}
