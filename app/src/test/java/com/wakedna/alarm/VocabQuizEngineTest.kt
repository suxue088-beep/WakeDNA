package com.wakedna.alarm

import com.wakedna.alarm.data.model.VocabWord
import com.wakedna.alarm.domain.VocabQuizEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class VocabQuizEngineTest {

    private val sampleWords = listOf(
        VocabWord("abandon", "/əˈbændən/", "v. 放弃；抛弃"),
        VocabWord("accurate", "/ˈækjərət/", "adj. 准确的"),
        VocabWord("crucial", "/ˈkruːʃl/", "adj. 至关重要的"),
        VocabWord("persist", "/pəˈsɪst/", "v. 坚持；持续"),
        VocabWord("enhance", "/ɪnˈhɑːns/", "v. 提高；增强"),
        VocabWord("feasible", "/ˈfiːzəbl/", "adj. 可行的")
    )

    @Test
    fun questionContainsFourDistinctOptionsAndCorrectMeaning() {
        val engine = VocabQuizEngine(sampleWords, requiredCount = 2, random = Random(5))
        val q = engine.state.currentQuestion
        assertEquals(4, q.options.size)
        assertEquals(4, q.options.toSet().size)
        assertEquals(q.word.meaning, q.options[q.correctIndex])
    }

    @Test
    fun answeringRequiredCorrectlyCompletesQuiz() {
        val engine = VocabQuizEngine(sampleWords, requiredCount = 2, random = Random(12))
        assertFalse(engine.state.isCompleted)

        engine.submitAnswer(engine.state.currentQuestion.correctIndex)
        assertEquals(1, engine.state.correctCount)
        assertFalse(engine.state.isCompleted)

        engine.submitAnswer(engine.state.currentQuestion.correctIndex)
        assertEquals(2, engine.state.correctCount)
        assertTrue(engine.state.isCompleted)
    }

    @Test
    fun wrongAnswerRedrawsWhenEnabledAndKeepsCorrectCount() {
        val engine = VocabQuizEngine(
            wordBank = sampleWords,
            requiredCount = 2,
            redrawOnWrong = true,
            random = Random(99)
        )
        val firstWord = engine.state.currentQuestion.word.word
        val wrongIndex = (engine.state.currentQuestion.correctIndex + 1) % 4

        engine.submitAnswer(wrongIndex)
        assertEquals(0, engine.state.correctCount)
        assertEquals(1, engine.state.wrongCount)
        assertTrue(engine.state.lastAnswerWasWrong)
        assertNotEquals(firstWord, engine.state.currentQuestion.word.word)
    }

    @Test
    fun wrongAnswerKeepsSameWordWhenRedrawDisabled() {
        val engine = VocabQuizEngine(
            wordBank = sampleWords,
            requiredCount = 2,
            redrawOnWrong = false,
            random = Random(99)
        )
        val firstWord = engine.state.currentQuestion.word.word
        val wrongIndex = (engine.state.currentQuestion.correctIndex + 1) % 4

        engine.submitAnswer(wrongIndex)
        assertEquals(firstWord, engine.state.currentQuestion.word.word)
    }
}
