package com.example.domain.engine

import com.example.domain.model.Question
import com.example.domain.model.QuestionAnswerSnapshot

object QuestionGrader {

    fun gradeQuestion(question: Question, rawAnswer: String): QuestionAnswerSnapshot {
        val trimmed = rawAnswer.trim()
        return when (question) {
            is Question.MultipleChoice -> {
                val chosenOpt = question.options.firstOrNull { it.optionId == trimmed }
                val correctOpt = question.options.firstOrNull { it.optionId == question.correctOptionId }
                val isCorrect = trimmed == question.correctOptionId
                QuestionAnswerSnapshot(
                    questionId = question.questionId,
                    questionType = "MULTIPLE_CHOICE",
                    promptSnapshot = question.prompt,
                    userAnswer = chosenOpt?.text ?: trimmed,
                    correctAnswerSnapshot = correctOpt?.text ?: question.correctOptionId,
                    isCorrect = isCorrect,
                    needsReview = false,
                    pointsEarned = if (isCorrect) question.points else 0,
                    pointsPossible = question.points,
                    explanationSnapshot = question.explanation,
                )
            }
            is Question.TrueFalse -> {
                val parsed = when {
                    trimmed.equals("true", ignoreCase = true) -> true
                    trimmed.equals("false", ignoreCase = true) -> false
                    else -> null
                }
                val isCorrect = parsed != null && parsed == question.correctAnswer
                QuestionAnswerSnapshot(
                    questionId = question.questionId,
                    questionType = "TRUE_FALSE",
                    promptSnapshot = question.prompt,
                    userAnswer = parsed?.let { if (it) "True" else "False" } ?: trimmed,
                    correctAnswerSnapshot = if (question.correctAnswer) "True" else "False",
                    isCorrect = isCorrect,
                    needsReview = false,
                    pointsEarned = if (isCorrect) question.points else 0,
                    pointsPossible = question.points,
                    explanationSnapshot = question.explanation,
                )
            }
            is Question.FillInTheBlank -> {
                val isCorrect = question.acceptedAnswers.any { accepted ->
                    val target = accepted.trim()
                    if (question.caseInsensitive) trimmed.equals(target, ignoreCase = true)
                    else trimmed == target
                }
                QuestionAnswerSnapshot(
                    questionId = question.questionId,
                    questionType = "FILL_IN_THE_BLANK",
                    promptSnapshot = question.prompt,
                    userAnswer = trimmed,
                    correctAnswerSnapshot = question.acceptedAnswers.firstOrNull().orEmpty(),
                    isCorrect = isCorrect,
                    needsReview = false,
                    pointsEarned = if (isCorrect) question.points else 0,
                    pointsPossible = question.points,
                    explanationSnapshot = question.explanation,
                )
            }
            is Question.ShortAnswer -> {
                val matchedAccepted = question.acceptedAnswers.isNotEmpty() &&
                    question.acceptedAnswers.any { trimmed.equals(it.trim(), ignoreCase = true) }

                val autoAssessable = !question.requiresManualReview && question.acceptedAnswers.isNotEmpty()
                val isCorrect: Boolean?
                val needsReview: Boolean
                val earned: Int

                if (matchedAccepted) {
                    isCorrect = true
                    needsReview = false
                    earned = question.points
                } else if (autoAssessable) {
                    isCorrect = false
                    needsReview = false
                    earned = 0
                } else {
                    isCorrect = null
                    needsReview = true
                    earned = 0
                }

                QuestionAnswerSnapshot(
                    questionId = question.questionId,
                    questionType = "SHORT_ANSWER",
                    promptSnapshot = question.prompt,
                    userAnswer = trimmed,
                    correctAnswerSnapshot = question.modelAnswer.ifBlank {
                        question.acceptedAnswers.joinToString(" / ")
                    },
                    isCorrect = isCorrect,
                    needsReview = needsReview,
                    pointsEarned = earned,
                    pointsPossible = question.points,
                    explanationSnapshot = question.explanation,
                )
            }
        }
    }

    fun compareSpelling(input: String, expected: String, caseInsensitive: Boolean): Boolean {
        val trimmedInput = input.trim()
        val trimmedExpected = expected.trim()
        return if (caseInsensitive) {
            trimmedInput.equals(trimmedExpected, ignoreCase = true)
        } else {
            trimmedInput == trimmedExpected
        }
    }
}
