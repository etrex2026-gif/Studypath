package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.engine.QuestionGrader
import com.example.domain.model.Question
import com.example.domain.model.QuestionAnswerSnapshot
import com.example.ui.theme.Emerald600

/**
 * Shared question assessment component used across Notes & Questions, Reading, and Video modes.
 * Supports one-at-a-time or full-list layout, automatic grading, "needs review" short answers,
 * detailed results with explanations, and "Retry Incorrect Questions".
 */
@Composable
fun QuestionFlowSection(
    questions: List<Question>,
    onSubmitAttempt: (List<QuestionAnswerSnapshot>) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (questions.isEmpty()) return

    var activeQuestions by remember(questions) { mutableStateOf(questions) }
    val userAnswers = remember(activeQuestions) { mutableStateMapOf<String, String>() }
    var oneAtATime by remember { mutableStateOf(true) }
    var currentIndex by remember(activeQuestions) { mutableIntStateOf(0) }
    var submittedResults by remember(activeQuestions) { mutableStateOf<List<QuestionAnswerSnapshot>?>(null) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Questions (${activeQuestions.size})",
                style = MaterialTheme.typography.titleLarge,
            )
            if (submittedResults == null && activeQuestions.size > 1) {
                TextButton(onClick = { oneAtATime = !oneAtATime }) {
                    Text(if (oneAtATime) "View All" else "One at a Time")
                }
            }
        }

        val results = submittedResults
        if (results == null) {
            if (oneAtATime) {
                val safeIndex = currentIndex.coerceIn(0, activeQuestions.lastIndex)
                val q = activeQuestions[safeIndex]
                Text(
                    text = "Question ${safeIndex + 1} of ${activeQuestions.size}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary,
                )
                LinearProgressIndicator(
                    progress = { (safeIndex + 1).toFloat() / activeQuestions.size.toFloat() },
                    modifier = Modifier.fillMaxWidth(),
                )
                QuestionInputCard(
                    question = q,
                    currentAnswer = userAnswers[q.questionId] ?: "",
                    onAnswerChange = { userAnswers[q.questionId] = it },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (safeIndex > 0) {
                        OutlinedButton(
                            onClick = { currentIndex = safeIndex - 1 },
                            modifier = Modifier.weight(1f),
                        ) { Text("Previous") }
                    }
                    if (safeIndex < activeQuestions.lastIndex) {
                        Button(
                            onClick = { currentIndex = safeIndex + 1 },
                            modifier = Modifier.weight(1f),
                        ) { Text("Next") }
                    } else {
                        Button(
                            onClick = {
                                val graded = activeQuestions.map { item ->
                                    QuestionGrader.gradeQuestion(item, userAnswers[item.questionId] ?: "")
                                }
                                submittedResults = graded
                                onSubmitAttempt(graded)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("submit_quiz_button"),
                        ) { Text("Submit Answers") }
                    }
                }
            } else {
                activeQuestions.forEachIndexed { idx, q ->
                    Text(
                        text = "Question ${idx + 1} of ${activeQuestions.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    QuestionInputCard(
                        question = q,
                        currentAnswer = userAnswers[q.questionId] ?: "",
                        onAnswerChange = { userAnswers[q.questionId] = it },
                    )
                }
                Button(
                    onClick = {
                        val graded = activeQuestions.map { item ->
                            QuestionGrader.gradeQuestion(item, userAnswers[item.questionId] ?: "")
                        }
                        submittedResults = graded
                        onSubmitAttempt(graded)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("submit_quiz_button"),
                ) { Text("Submit All Answers") }
            }
        } else {
            // Results Summary
            val earnedPts = results.sumOf { it.pointsEarned }
            val totalPts = results.sumOf { it.pointsPossible }
            val correctCount = results.count { it.isCorrect == true }
            val needsReview = results.count { it.needsReview }
            val incorrectIds = results.filter { it.isCorrect == false }.map { it.questionId }.toSet()

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                ),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Score: $earnedPts / $totalPts points ($correctCount/${results.size} correct)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    if (needsReview > 0) {
                        Text(
                            text = "$needsReview short-answer question(s) marked as 'Needs Review' — compare your answer with the model answer below.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Text(
                        text = "Results saved to your offline progress history.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            results.forEach { snap ->
                val borderColor = when {
                    snap.isCorrect == true -> Emerald600
                    snap.needsReview -> Color(0xFFD97706)
                    else -> MaterialTheme.colorScheme.error
                }
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, borderColor),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = when {
                                    snap.isCorrect == true -> "Correct (+${snap.pointsEarned} pt)"
                                    snap.needsReview -> "Needs Review"
                                    else -> "Incorrect (0/${snap.pointsPossible} pt)"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = borderColor,
                                fontWeight = FontWeight.Bold,
                            )
                            Icon(
                                imageVector = when {
                                    snap.isCorrect == true -> Icons.Default.CheckCircle
                                    snap.needsReview -> Icons.Default.RateReview
                                    else -> Icons.Default.Cancel
                                },
                                contentDescription = null,
                                tint = borderColor,
                            )
                        }
                        Text(snap.promptSnapshot, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Your answer: ${snap.userAnswer.ifBlank { "(blank)" }}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (snap.isCorrect != true) {
                            Text(
                                text = if (snap.needsReview) "Model answer: ${snap.correctAnswerSnapshot}"
                                else "Correct answer: ${snap.correctAnswerSnapshot}",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        if (!snap.explanationSnapshot.isNullOrBlank()) {
                            Text(
                                text = "Explanation: ${snap.explanationSnapshot}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (incorrectIds.isNotEmpty()) {
                    Button(
                        onClick = {
                            activeQuestions = questions.filter { it.questionId in incorrectIds }
                            userAnswers.clear()
                            currentIndex = 0
                            submittedResults = null
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("retry_incorrect_button"),
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Retry Incorrect (${incorrectIds.size})")
                    }
                }
                OutlinedButton(
                    onClick = {
                        activeQuestions = questions
                        userAnswers.clear()
                        currentIndex = 0
                        submittedResults = null
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Retake All")
                }
            }
        }
    }
}

@Composable
private fun QuestionInputCard(
    question: Question,
    currentAnswer: String,
    onAnswerChange: (String) -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = question.prompt,
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = "${question.points} point(s)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            when (question) {
                is Question.MultipleChoice -> {
                    question.options.forEach { opt ->
                        val selected = currentAnswer == opt.optionId
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onAnswerChange(opt.optionId) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                RadioButton(selected = selected, onClick = { onAnswerChange(opt.optionId) })
                                Text(opt.text, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                is Question.TrueFalse -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        listOf("true" to "True", "false" to "False").forEach { (value, label) ->
                            val selected = currentAnswer.equals(value, ignoreCase = true)
                            FilterChip(
                                selected = selected,
                                onClick = { onAnswerChange(value) },
                                label = { Text(label) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                is Question.FillInTheBlank -> {
                    OutlinedTextField(
                        value = currentAnswer,
                        onValueChange = onAnswerChange,
                        label = { Text("Fill in the blank") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                is Question.ShortAnswer -> {
                    OutlinedTextField(
                        value = currentAnswer,
                        onValueChange = onAnswerChange,
                        label = { Text("Write your answer") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
