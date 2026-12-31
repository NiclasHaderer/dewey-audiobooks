package io.dewey.app

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MotionTest {
    @Test
    fun `a phone that lies still or only trembles has not moved`() {
        val motion = Motion(MotionSensitivity.MEDIUM)
        assertFalse(motion.moved(0f, 0f, 9.8f))
        assertFalse(motion.moved(0.3f, -0.4f, 10.5f))
        assertFalse(motion.moved(0f, 0f, 9.8f))
    }

    @Test
    fun `a phone turned slowly has moved once it is far enough from where it lay`() {
        val motion = Motion(MotionSensitivity.MEDIUM)
        assertFalse(motion.moved(0f, 0f, 9.8f))
        assertFalse(motion.moved(1f, 0f, 9.75f))
        assertTrue(motion.moved(2.1f, 0f, 9.57f))
    }

    @Test
    fun `a phone put down in another position lies still there`() {
        val motion = Motion(MotionSensitivity.MEDIUM)
        assertFalse(motion.moved(0f, 0f, 9.8f))
        assertTrue(motion.moved(0f, 9.8f, 0f))
        assertFalse(motion.moved(0f, 9.7f, 0.1f))
    }

    @Test
    fun `the lower the sensitivity, the further the phone has to move`() {
        fun moves(
            sensitivity: MotionSensitivity,
            x: Float,
        ) = Motion(sensitivity).run { moved(0f, 0f, 9.8f) || moved(x, 0f, 9.8f) }

        assertTrue(moves(MotionSensitivity.HIGH, 1.5f))
        assertFalse(moves(MotionSensitivity.MEDIUM, 1.5f))
        assertTrue(moves(MotionSensitivity.MEDIUM, 3f))
        assertFalse(moves(MotionSensitivity.LOW, 3f))
        assertTrue(moves(MotionSensitivity.LOW, 6f))
    }
}
