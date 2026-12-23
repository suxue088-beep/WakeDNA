package com.wakedna.alarm.domain

import com.wakedna.alarm.data.model.VocabWord
import kotlin.random.Random

data class VocabQuestion(
    val word: VocabWord,
    val options: List<String>,
    val correctIndex: Int
)

data class VocabQuizState(
    val currentQuestion: VocabQuestion,
    val correctCount: Int,
    val requiredCount: Int,
    val wrongCount: Int = 0,
    val lastFeedback: String? = null,
    val lastAnswerWasWrong: Boolean = false
) {
    val isCompleted: Boolean
        get() = correctCount >= requiredCount
}

class VocabQuizEngine(
    private val wordBank: List<VocabWord>,
    private val requiredCount: Int,
    private val redrawOnWrong: Boolean = true,
    private val random: Random = Random.Default
) {
    private val safeRequired = requiredCount.coerceAtLeast(1)
    private val usedWords = mutableSetOf<String>()

    var state: VocabQuizState = VocabQuizState(
        currentQuestion = drawNextQuestion(),
        correctCount = 0,
        requiredCount = safeRequired
    )
        private set

    fun submitAnswer(optionIndex: Int): VocabQuizState {
        if (state.isCompleted) return state
        val isCorrect = optionIndex == state.currentQuestion.correctIndex
        state = if (isCorrect) {
            val nextCorrect = state.correctCount + 1
            val completed = nextCorrect >= safeRequired
            state.copy(
                currentQuestion = if (completed) state.currentQuestion else drawNextQuestion(),
                correctCount = nextCorrect,
                lastFeedback = if (completed) "答对了！已完成单词挑战" else "答对了！继续下一题",
                lastAnswerWasWrong = false
            )
        } else {
            val nextWrong = state.wrongCount + 1
            if (redrawOnWrong) {
                state.copy(
                    currentQuestion = drawNextQuestion(excludeWord = state.currentQuestion.word.word),
                    wrongCount = nextWrong,
                    lastFeedback = "答错了（正确：${state.currentQuestion.word.meaning}），已为你换一道新题",
                    lastAnswerWasWrong = true
                )
            } else {
                state.copy(
                    wrongCount = nextWrong,
                    lastFeedback = "不对哦，再想想，闹钟还在响！",
                    lastAnswerWasWrong = true
                )
            }
        }
        return state
    }

    private fun drawNextQuestion(excludeWord: String? = null): VocabQuestion {
        require(wordBank.size >= 4) { "Word bank must contain at least 4 words" }

        var candidates = wordBank.filter { it.word !in usedWords && it.word != excludeWord }
        if (candidates.isEmpty()) {
            usedWords.clear()
            candidates = wordBank.filter { it.word != excludeWord }.ifEmpty { wordBank }
        }

        val target = candidates[random.nextInt(candidates.size)]
        usedWords.add(target.word)

        val distractors = wordBank
            .asSequence()
            .filter { it.word != target.word && it.meaning != target.meaning }
            .map { it.meaning }
            .distinct()
            .toMutableList()
            .apply { shuffle(random) }
            .take(3)

        val options = (distractors + target.meaning).toMutableList().apply { shuffle(random) }
        val correctIndex = options.indexOf(target.meaning)

        return VocabQuestion(
            word = target,
            options = options,
            correctIndex = correctIndex
        )
    }
}
