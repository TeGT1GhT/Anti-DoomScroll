package com.antidoom.app.domain

import com.antidoom.app.data.AdaptiveProfile
import com.antidoom.app.data.AppSettings
import com.antidoom.app.data.TaskCategory
import com.antidoom.app.data.TaskResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class AdaptiveEngineTest {

    @Test
    fun `strong performance raises level`() {
        val result = TaskResult(TaskCategory.MATH, 2f, 5, 5, List(5) { 1500L }, "")
        val update = AdaptiveEngine.update(AdaptiveProfile(), result, adaptive = true)
        assertEquals(2.5f, update.levelAfter, 0.001f)
    }

    @Test
    fun `poor performance lowers level`() {
        val result = TaskResult(TaskCategory.LOGIC, 2f, 3, 0, List(3) { 20_000L }, "")
        val update = AdaptiveEngine.update(AdaptiveProfile(), result, adaptive = true)
        assertTrue(update.levelAfter < update.levelBefore)
    }

    @Test
    fun `fixed difficulty keeps level`() {
        val result = TaskResult(TaskCategory.TRIVIA, 3f, 4, 4, List(4) { 1000L }, "")
        val update = AdaptiveEngine.update(AdaptiveProfile(), result, adaptive = false)
        assertEquals(update.levelBefore, update.levelAfter, 0.0001f)
    }

    @Test
    fun `probabilities sum to one and respect enabled categories`() {
        val settings = AppSettings(enabledCategories = setOf(TaskCategory.MATH, TaskCategory.PHYSICAL))
        val rec = AdaptiveEngine.recommend(settings, AdaptiveProfile(), emptyList(), 200, Random(1))
        assertEquals(1f, rec.probabilities.values.sum(), 0.001f)
        assertTrue(rec.category in settings.enabledCategories)
        assertTrue(rec.probabilities.getValue(TaskCategory.PHYSICAL) > rec.probabilities.getValue(TaskCategory.MATH))
    }

    @Test
    fun `generated puzzles are well formed`() {
        val rnd = Random(7)
        repeat(200) {
            val level = 1f + rnd.nextFloat() * 4f
            val p = TaskGenerator.pattern(level, rnd)
            assertEquals(4, p.options.size)
            assertEquals(4, p.options.distinct().size)
            assertTrue(p.correctIndex in 0..3)
            val s = TaskGenerator.sequence(level, rnd)
            assertEquals(4, s.options.distinct().size)
            assertTrue(s.correctIndex in 0..3)
            val m = TaskGenerator.math(level.toInt(), rnd)
            assertTrue(m.answer >= 0)
        }
    }

    private fun TaskGenerator.math(level: Int, rnd: Random) = mathProblem(level, rnd)
}

