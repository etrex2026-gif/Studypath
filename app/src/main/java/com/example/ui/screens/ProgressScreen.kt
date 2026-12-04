package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.*
import com.example.media.OfflineTtsController
import com.example.ui.StudyPathUiState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.LearningModeBadge
import com.example.ui.theme.Emerald600

@Composable
fun ProgressScreen(
    state: StudyPathUiState,
    ttsController: OfflineTtsController,
    onMarkIncorrectResolved: (String) -> Unit,
    onRemoveDifficultWord: (String) -> Unit,
    onRemoveBookmark: (String) -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0=Overview/History, 1=Wrong Answers, 2=Difficult Words, 3=Bookmarks
    var filterSubjectId by remember { mutableStateOf<String?>(null) }
    var filterMode by remember { mutableStateOf<LearningMode?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        Text(
            text = "Progress & Revision",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(10.dp))

        ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 0.dp) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("History") })
            val openWrongCount = state.progress.incorrectQuestions.count { !it.resolved }
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Wrong ($openWrongCount)") })
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text("Difficult Words (${state.progress.difficultWords.size})") },
            )
            Tab(
                selected = selectedTab == 3,
                onClick = { selectedTab = 3 },
                text = { Text("Bookmarks (${state.bookmarks.size})") },
            )
        }

        // Shared filters for revision tabs
        if (selectedTab in 1..3) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = filterSubjectId == null && filterMode == null,
                    onClick = { filterSubjectId = null; filterMode = null },
                    label = { Text("All") },
                )
                state.subjects.filter { !it.archived }.forEach { sub ->
                    FilterChip(
                        selected = filterSubjectId == sub.subjectId,
                        onClick = { filterSubjectId = if (filterSubjectId == sub.subjectId) null else sub.subjectId },
                        label = { Text(sub.name) },
                    )
                }
                if (selectedTab == 1) {
                    LearningMode.entries.forEach { mode ->
                        FilterChip(
                            selected = filterMode == mode,
                            onClick = { filterMode = if (filterMode == mode) null else mode },
                            label = { Text(mode.shortLabel) },
                        )
                    }
                }
            }
        }

        when (selectedTab) {
            0 -> HistoryAndStatsTab(state)
            1 -> WrongAnswersTab(
                items = state.progress.incorrectQuestions.filter { rec ->
                    (filterSubjectId == null || rec.subjectId == filterSubjectId) &&
                        (filterMode == null || rec.learningMode == filterMode)
                }.sortedBy { it.resolved },
                onMarkResolved = onMarkIncorrectResolved,
            )
            2 -> DifficultWordsTab(
                words = state.progress.difficultWords.filter { w ->
                    filterSubjectId == null || w.subjectId == filterSubjectId
                },
                onPronounce = { ttsController.speakWord(it) },
                onRemove = onRemoveDifficultWord,
            )
            3 -> BookmarksTab(
                bookmarks = state.bookmarks.filter { bm ->
                    filterSubjectId == null || bm.subjectId == filterSubjectId
                },
                onRemove = onRemoveBookmark,
            )
        }
    }
}

@Composable
private fun HistoryAndStatsTab(state: StudyPathUiState) {
    val sum = state.progressSummary
    val attempts = state.progress.attempts.reversed()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Real Study Analytics", style = MaterialTheme.typography.titleMedium)
                    if (!sum.hasHistory && sum.plannedThisWeek == 0) {
                        Text(
                            "No completed study history yet. Complete scheduled sessions to track your daily rate, weekly rate, and streak.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            StatBox(
                                title = "Today",
                                main = if (sum.plannedToday == 0) "—" else "${sum.completedToday}/${sum.plannedToday}",
                                sub = sum.dailyCompletionPercent?.let { "$it%" } ?: "None planned",
                                modifier = Modifier.weight(1f),
                            )
                            StatBox(
                                title = "This Week",
                                main = if (sum.plannedThisWeek == 0) "—" else "${sum.completedThisWeek}/${sum.plannedThisWeek}",
                                sub = sum.weeklyCompletionPercent?.let { "$it%" } ?: "None planned",
                                modifier = Modifier.weight(1f),
                            )
                            StatBox(
                                title = "Streak",
                                main = sum.currentStreakDays?.let { "$it days" } ?: "—",
                                sub = if (sum.hasHistory) "Real days" else "No history",
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        if (attempts.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.Timeline,
                    title = "No completed lessons yet",
                    subtitle = "Your completed quizzes, reading passages, spelling sessions, and video lessons will appear here.",
                )
            }
        } else {
            items(attempts, key = { it.attemptId }) { att ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                                text = "${att.subjectNameSnapshot} • ${att.sectionNameSnapshot}",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                            )
                            LearningModeBadge(att.learningMode)
                        }
                        if (att.dayTopicSnapshot.isNotBlank()) {
                            Text(att.dayTopicSnapshot, style = MaterialTheme.typography.bodyMedium)
                        }
                        val scoreLine = when {
                            att.questionsAttempted > 0 ->
                                "Score: ${att.earnedPoints}/${att.totalPoints} pts (${att.correctAnswers}/${att.questionsAttempted} correct)"
                            att.spellingAttempts > 0 ->
                                "Spelling: ${att.spellingCorrect}/${att.spellingAttempts} correct"
                            else -> "Session completed"
                        }
                        Text(
                            text = "$scoreLine • ${att.occurrenceDate} • ${att.durationSeconds}s",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatBox(title: String, main: String, sub: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        shape = MaterialTheme.shapes.small,
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(main, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
        }
    }
}

@Composable
private fun WrongAnswersTab(
    items: List<IncorrectQuestionRecord>,
    onMarkResolved: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (items.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.CheckCircleOutline,
                    title = "Wrong-Answer Notebook is clear",
                    subtitle = "Any questions missed in Notes, Reading, or Video lessons are saved here for targeted revision.",
                )
            }
        } else {
            items(items, key = { it.recordId }) { rec ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(
                        1.dp,
                        if (rec.resolved) Emerald600.copy(alpha = 0.4f) else MaterialTheme.colorScheme.error.copy(alpha = 0.4f),
                    ),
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
                                text = rec.subjectNameSnapshot,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            LearningModeBadge(rec.learningMode)
                        }
                        Text(rec.promptSnapshot, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Your answer: ${rec.userAnswerSnapshot.ifBlank { "(blank)" }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        Text(
                            text = "Correct answer: ${rec.correctAnswerSnapshot}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Emerald600,
                        )
                        if (!rec.explanationSnapshot.isNullOrBlank()) {
                            Text(
                                text = rec.explanationSnapshot,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (!rec.resolved) {
                            OutlinedButton(onClick = { onMarkResolved(rec.recordId) }) {
                                Icon(Icons.Default.Done, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Mark Reviewed")
                            }
                        } else {
                            Text("Reviewed", style = MaterialTheme.typography.labelSmall, color = Emerald600)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DifficultWordsTab(
    words: List<DifficultWordRecord>,
    onPronounce: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (words.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.Spellcheck,
                    title = "No difficult words saved",
                    subtitle = "Star challenging words during Spelling Training to review them here offline.",
                )
            }
        } else {
            items(words, key = { it.recordId }) { w ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text(w.word, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    text = w.amharicMeaning,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Row {
                                IconButton(onClick = { onPronounce(w.word) }) {
                                    Icon(Icons.Default.VolumeUp, contentDescription = "Pronounce ${w.word}")
                                }
                                IconButton(onClick = { onRemove(w.recordId) }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Remove ${w.word}")
                                }
                            }
                        }
                        if (!w.pronunciation.isNullOrBlank()) {
                            Text(w.pronunciation, style = MaterialTheme.typography.bodySmall)
                        }
                        Text(
                            text = "Example: ${w.exampleSentence}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BookmarksTab(
    bookmarks: List<BookmarkItem>,
    onRemove: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (bookmarks.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.BookmarkBorder,
                    title = "No bookmarks yet",
                    subtitle = "Tap the bookmark icon on any note block or reading passage to save it for quick revision.",
                )
            }
        } else {
            items(bookmarks, key = { it.bookmarkId }) { bm ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                LearningModeBadge(bm.learningMode)
                                Text(
                                    text = bm.subjectNameSnapshot,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                            IconButton(onClick = { onRemove(bm.bookmarkId) }) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Remove bookmark")
                            }
                        }
                        Text(bm.title.ifBlank { bm.packageTitleSnapshot }, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = bm.excerpt,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
