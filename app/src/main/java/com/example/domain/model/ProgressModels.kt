package com.example.domain.model

data class QuestionAnswerSnapshot(
    val questionId: String,
    val questionType: String,
    val promptSnapshot: String,
    val userAnswer: String,
    val correctAnswerSnapshot: String,
    val isCorrect: Boolean?,
    val needsReview: Boolean,
    val pointsEarned: Int,
    val pointsPossible: Int,
    val explanationSnapshot: String? = null,
)

data class SessionAttempt(
    val attemptId: String,
    val scheduleId: String,
    val occurrenceId: String,
    val occurrenceDate: String,
    val sectionNameSnapshot: String,
    val subjectId: String,
    val subjectNameSnapshot: String,
    val learningMode: LearningMode,
    val packageId: String,
    val packageTitleSnapshot: String,
    val dayId: String,
    val dayTopicSnapshot: String,
    val startedAt: String,
    val finishedAt: String,
    val durationSeconds: Long,
    val completed: Boolean,
    val questionsAttempted: Int,
    val correctAnswers: Int,
    val totalPoints: Int,
    val earnedPoints: Int,
    val needsReviewCount: Int,
    val spellingAttempts: Int = 0,
    val spellingCorrect: Int = 0,
    val answers: List<QuestionAnswerSnapshot> = emptyList(),
)

data class IncorrectQuestionRecord(
    val recordId: String,
    val subjectId: String,
    val subjectNameSnapshot: String,
    val learningMode: LearningMode,
    val packageId: String,
    val dayId: String,
    val questionId: String,
    val questionType: String,
    val promptSnapshot: String,
    val userAnswerSnapshot: String,
    val correctAnswerSnapshot: String,
    val explanationSnapshot: String? = null,
    val recordedAt: String,
    val resolved: Boolean = false,
)

data class DifficultWordRecord(
    val recordId: String,
    val subjectId: String,
    val subjectNameSnapshot: String,
    val packageId: String,
    val dayId: String,
    val wordId: String,
    val word: String,
    val pronunciation: String? = null,
    val amharicMeaning: String,
    val englishDefinition: String? = null,
    val exampleSentence: String,
    val attempts: Int = 0,
    val correctCount: Int = 0,
    val markedDifficultAt: String,
)

data class ActiveSessionSnapshot(
    val scheduleId: String,
    val occurrenceId: String,
    val occurrenceDate: String,
    val sectionName: String,
    val subjectName: String,
    val learningMode: LearningMode,
    val packageId: String,
    val dayId: String,
    val topic: String,
    val openedAt: String,
)

data class ProgressFile(
    val formatVersion: Int = CURRENT_FORMAT_VERSION,
    val attempts: List<SessionAttempt> = emptyList(),
    val incorrectQuestions: List<IncorrectQuestionRecord> = emptyList(),
    val difficultWords: List<DifficultWordRecord> = emptyList(),
    val activeInProgress: ActiveSessionSnapshot? = null,
) {
    companion object {
        const val CURRENT_FORMAT_VERSION = 1
    }
}

data class BookmarkItem(
    val bookmarkId: String,
    val subjectId: String,
    val subjectNameSnapshot: String,
    val learningMode: LearningMode,
    val packageId: String,
    val packageTitleSnapshot: String,
    val dayId: String,
    val topicSnapshot: String,
    val blockOrPassageRef: String,
    val title: String,
    val excerpt: String,
    val createdAt: String,
)

data class BookmarksFile(
    val formatVersion: Int = CURRENT_FORMAT_VERSION,
    val bookmarks: List<BookmarkItem> = emptyList(),
) {
    companion object {
        const val CURRENT_FORMAT_VERSION = 1
    }
}

data class ProgressSummary(
    val completedToday: Int,
    val plannedToday: Int,
    val dailyCompletionPercent: Int?,
    val completedThisWeek: Int,
    val plannedThisWeek: Int,
    val weeklyCompletionPercent: Int?,
    val currentStreakDays: Int?,
    val hasHistory: Boolean,
)
