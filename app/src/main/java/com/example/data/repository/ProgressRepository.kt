package com.example.data.repository

import com.example.domain.engine.ScheduleRecurrenceEngine
import com.example.domain.model.*
import com.example.util.*
import java.util.UUID

class ProgressRepository(private val store: AtomicFileStore) {

    fun loadProgress(profileId: String): ProgressFile {
        val obj = store.readJsonObjectOrNull(store.progressFile(profileId)) ?: return ProgressFile()
        val version = obj.intOrNull("formatVersion") ?: 1

        val attempts = obj.arrOrNull("attempts")?.items?.mapNotNull { parseAttempt(it as? JsonValue.Obj) }
            ?: emptyList()
        val incorrect = obj.arrOrNull("incorrectQuestions")?.items?.mapNotNull { parseIncorrect(it as? JsonValue.Obj) }
            ?: emptyList()
        val difficult = obj.arrOrNull("difficultWords")?.items?.mapNotNull { parseDifficultWord(it as? JsonValue.Obj) }
            ?: emptyList()
        val active = parseActiveSnapshot(obj.objOrNull("activeInProgress"))

        return ProgressFile(
            formatVersion = version,
            attempts = attempts,
            incorrectQuestions = incorrect,
            difficultWords = difficult,
            activeInProgress = active,
        )
    }

    fun saveProgress(profileId: String, progress: ProgressFile) {
        store.ensureProfileStructure(profileId)
        store.writeJsonAtomically(store.progressFile(profileId), toJson(progress))
    }

    fun setActiveSession(profileId: String, snapshot: ActiveSessionSnapshot?) {
        val current = loadProgress(profileId)
        saveProgress(profileId, current.copy(activeInProgress = snapshot))
    }

    fun recordAttempt(
        profileId: String,
        attempt: SessionAttempt,
    ): ProgressFile {
        val current = loadProgress(profileId)
        val newIncorrect = attempt.answers
            .filter { it.isCorrect == false }
            .map { ans ->
                IncorrectQuestionRecord(
                    recordId = "inc_${UUID.randomUUID().toString().replace("-", "").take(10)}",
                    subjectId = attempt.subjectId,
                    subjectNameSnapshot = attempt.subjectNameSnapshot,
                    learningMode = attempt.learningMode,
                    packageId = attempt.packageId,
                    dayId = attempt.dayId,
                    questionId = ans.questionId,
                    questionType = ans.questionType,
                    promptSnapshot = ans.promptSnapshot,
                    userAnswerSnapshot = ans.userAnswer,
                    correctAnswerSnapshot = ans.correctAnswerSnapshot,
                    explanationSnapshot = ans.explanationSnapshot,
                    recordedAt = attempt.finishedAt,
                    resolved = false,
                )
            }

        // Deduplicate by (packageId, dayId, questionId) keeping latest snapshot
        val updatedIncorrectMap = linkedMapOf<String, IncorrectQuestionRecord>()
        for (item in current.incorrectQuestions) {
            updatedIncorrectMap["${item.packageId}|${item.dayId}|${item.questionId}"] = item
        }
        // Mark any previously incorrect question that was answered correctly in this attempt as resolved
        for (ans in attempt.answers) {
            if (ans.isCorrect == true) {
                val key = "${attempt.packageId}|${attempt.dayId}|${ans.questionId}"
                val prev = updatedIncorrectMap[key]
                if (prev != null) {
                    updatedIncorrectMap[key] = prev.copy(resolved = true)
                }
            }
        }
        for (item in newIncorrect) {
            updatedIncorrectMap["${item.packageId}|${item.dayId}|${item.questionId}"] = item
        }

        val updatedActive = if (current.activeInProgress?.occurrenceId == attempt.occurrenceId) {
            null
        } else {
            current.activeInProgress
        }

        val updated = current.copy(
            attempts = (current.attempts + attempt).takeLast(500),
            incorrectQuestions = updatedIncorrectMap.values.toList(),
            activeInProgress = updatedActive,
        )
        saveProgress(profileId, updated)
        return updated
    }

    fun markIncorrectResolved(profileId: String, recordId: String): ProgressFile {
        val current = loadProgress(profileId)
        val updated = current.copy(
            incorrectQuestions = current.incorrectQuestions.map {
                if (it.recordId == recordId) it.copy(resolved = true) else it
            }
        )
        saveProgress(profileId, updated)
        return updated
    }

    fun toggleDifficultWord(
        profileId: String,
        subjectId: String,
        subjectName: String,
        packageId: String,
        dayId: String,
        word: SpellingWord,
        attempts: Int,
        correctCount: Int,
    ): ProgressFile {
        val current = loadProgress(profileId)
        val exists = current.difficultWords.any {
            it.packageId == packageId && it.dayId == dayId && it.wordId == word.wordId
        }
        val updatedList = if (exists) {
            current.difficultWords.filterNot {
                it.packageId == packageId && it.dayId == dayId && it.wordId == word.wordId
            }
        } else {
            current.difficultWords + DifficultWordRecord(
                recordId = "dw_${UUID.randomUUID().toString().replace("-", "").take(10)}",
                subjectId = subjectId,
                subjectNameSnapshot = subjectName,
                packageId = packageId,
                dayId = dayId,
                wordId = word.wordId,
                word = word.word,
                pronunciation = word.pronunciation,
                amharicMeaning = word.amharicMeaning,
                englishDefinition = word.englishDefinition,
                exampleSentence = word.exampleSentence,
                attempts = attempts,
                correctCount = correctCount,
                markedDifficultAt = StudyClock.nowIsoUtc(),
            )
        }
        val updated = current.copy(difficultWords = updatedList)
        saveProgress(profileId, updated)
        return updated
    }

    fun removeDifficultWord(profileId: String, recordId: String): ProgressFile {
        val current = loadProgress(profileId)
        val updated = current.copy(
            difficultWords = current.difficultWords.filterNot { it.recordId == recordId }
        )
        saveProgress(profileId, updated)
        return updated
    }

    fun deleteSubjectProgress(profileId: String, subjectId: String) {
        val current = loadProgress(profileId)
        val updated = current.copy(
            attempts = current.attempts.filterNot { it.subjectId == subjectId },
            incorrectQuestions = current.incorrectQuestions.filterNot { it.subjectId == subjectId },
            difficultWords = current.difficultWords.filterNot { it.subjectId == subjectId },
        )
        saveProgress(profileId, updated)
    }

    // Bookmarks
    fun loadBookmarks(profileId: String): List<BookmarkItem> {
        val obj = store.readJsonObjectOrNull(store.bookmarksFile(profileId)) ?: return emptyList()
        val arr = obj.arrOrNull("bookmarks") ?: return emptyList()
        return arr.items.mapNotNull { item ->
            val b = item as? JsonValue.Obj ?: return@mapNotNull null
            BookmarkItem(
                bookmarkId = b.stringOrNull("bookmarkId") ?: return@mapNotNull null,
                subjectId = b.stringOrNull("subjectId") ?: "",
                subjectNameSnapshot = b.stringOrNull("subjectNameSnapshot") ?: "",
                learningMode = LearningMode.fromString(b.stringOrNull("learningMode")) ?: LearningMode.NOTES_QUIZ,
                packageId = b.stringOrNull("packageId") ?: return@mapNotNull null,
                packageTitleSnapshot = b.stringOrNull("packageTitleSnapshot") ?: "",
                dayId = b.stringOrNull("dayId") ?: return@mapNotNull null,
                topicSnapshot = b.stringOrNull("topicSnapshot") ?: "",
                blockOrPassageRef = b.stringOrNull("blockOrPassageRef") ?: "",
                title = b.stringOrNull("title") ?: "",
                excerpt = b.stringOrNull("excerpt") ?: "",
                createdAt = b.stringOrNull("createdAt") ?: "",
            )
        }.sortedByDescending { it.createdAt }
    }

    fun toggleBookmark(profileId: String, candidate: BookmarkItem): List<BookmarkItem> {
        val current = loadBookmarks(profileId)
        val exists = current.any {
            it.packageId == candidate.packageId &&
                it.dayId == candidate.dayId &&
                it.blockOrPassageRef == candidate.blockOrPassageRef
        }
        val updated = if (exists) {
            current.filterNot {
                it.packageId == candidate.packageId &&
                    it.dayId == candidate.dayId &&
                    it.blockOrPassageRef == candidate.blockOrPassageRef
            }
        } else {
            listOf(candidate) + current
        }
        saveBookmarks(profileId, updated)
        return updated
    }

    fun removeBookmark(profileId: String, bookmarkId: String): List<BookmarkItem> {
        val updated = loadBookmarks(profileId).filterNot { it.bookmarkId == bookmarkId }
        saveBookmarks(profileId, updated)
        return updated
    }

    fun saveBookmarks(profileId: String, bookmarks: List<BookmarkItem>) {
        store.ensureProfileStructure(profileId)
        val json = StudyJson.objOf(
            "formatVersion" to StudyJson.num(BookmarksFile.CURRENT_FORMAT_VERSION),
            "bookmarks" to StudyJson.arr(bookmarks.map { b ->
                StudyJson.objOf(
                    "bookmarkId" to StudyJson.str(b.bookmarkId),
                    "subjectId" to StudyJson.str(b.subjectId),
                    "subjectNameSnapshot" to StudyJson.str(b.subjectNameSnapshot),
                    "learningMode" to StudyJson.str(b.learningMode.name),
                    "packageId" to StudyJson.str(b.packageId),
                    "packageTitleSnapshot" to StudyJson.str(b.packageTitleSnapshot),
                    "dayId" to StudyJson.str(b.dayId),
                    "topicSnapshot" to StudyJson.str(b.topicSnapshot),
                    "blockOrPassageRef" to StudyJson.str(b.blockOrPassageRef),
                    "title" to StudyJson.str(b.title),
                    "excerpt" to StudyJson.str(b.excerpt),
                    "createdAt" to StudyJson.str(b.createdAt),
                )
            }),
        )
        store.writeJsonAtomically(store.bookmarksFile(profileId), json)
    }

    fun computeSummary(
        today: StudyDate,
        schedules: List<StudySchedule>,
        progress: ProgressFile,
    ): ProgressSummary {
        val completedOccIds = progress.attempts.filter { it.completed }.map { it.occurrenceId }.toSet()
        val hasHistory = progress.attempts.any { it.completed }

        // Today
        val todayActive = schedules.filter { ScheduleRecurrenceEngine.occursOnDate(it, today) }
        val todayCompleted = todayActive.count {
            ScheduleRecurrenceEngine.occurrenceId(it.scheduleId, today) in completedOccIds
        }
        val dailyPct = if (todayActive.isNotEmpty()) (todayCompleted * 100) / todayActive.size else null

        // This week (Monday to Sunday)
        val weekDates = today.weekDatesMondayToSunday()
        var plannedWeek = 0
        var completedWeek = 0
        for (d in weekDates) {
            val dayScheds = schedules.filter { ScheduleRecurrenceEngine.occursOnDate(it, d) }
            plannedWeek += dayScheds.size
            completedWeek += dayScheds.count {
                ScheduleRecurrenceEngine.occurrenceId(it.scheduleId, d) in completedOccIds
            }
        }
        val weeklyPct = if (plannedWeek > 0) (completedWeek * 100) / plannedWeek else null

        // Study streak (only when genuine history exists)
        val streak = if (!hasHistory) {
            null
        } else {
            val completedDates = progress.attempts
                .filter { it.completed }
                .mapNotNull { StudyDate.parseOrNull(it.occurrenceDate) }
                .toSet()
            var count = 0
            var cursor = if (today in completedDates) today else today.plusDays(-1)
            for (i in 0 until 60) {
                val activeOnDay = schedules.filter { ScheduleRecurrenceEngine.occursOnDate(it, cursor) }
                if (activeOnDay.isEmpty()) {
                    // Rest / unscheduled day: don't break streak, just look back if we have earlier history
                    cursor = cursor.plusDays(-1)
                    continue
                }
                val allDone = activeOnDay.all {
                    ScheduleRecurrenceEngine.occurrenceId(it.scheduleId, cursor) in completedOccIds
                }
                if (allDone || cursor in completedDates) {
                    count++
                    cursor = cursor.plusDays(-1)
                } else {
                    break
                }
            }
            if (count > 0) count else null
        }

        return ProgressSummary(
            completedToday = todayCompleted,
            plannedToday = todayActive.size,
            dailyCompletionPercent = dailyPct,
            completedThisWeek = completedWeek,
            plannedThisWeek = plannedWeek,
            weeklyCompletionPercent = weeklyPct,
            currentStreakDays = streak,
            hasHistory = hasHistory,
        )
    }

    private fun parseAttempt(obj: JsonValue.Obj?): SessionAttempt? {
        if (obj == null) return null
        val attemptId = obj.stringOrNull("attemptId") ?: return null
        val scheduleId = obj.stringOrNull("scheduleId") ?: return null
        val occurrenceId = obj.stringOrNull("occurrenceId") ?: return null
        val mode = LearningMode.fromString(obj.stringOrNull("learningMode")) ?: LearningMode.NOTES_QUIZ
        val answers = obj.arrOrNull("answers")?.items?.mapNotNull { a ->
            val ao = a as? JsonValue.Obj ?: return@mapNotNull null
            QuestionAnswerSnapshot(
                questionId = ao.stringOrNull("questionId") ?: return@mapNotNull null,
                questionType = ao.stringOrNull("questionType") ?: "",
                promptSnapshot = ao.stringOrNull("promptSnapshot") ?: "",
                userAnswer = ao.stringOrNull("userAnswer") ?: "",
                correctAnswerSnapshot = ao.stringOrNull("correctAnswerSnapshot") ?: "",
                isCorrect = ao.boolOrNull("isCorrect"),
                needsReview = ao.boolOrNull("needsReview") ?: false,
                pointsEarned = ao.intOrNull("pointsEarned") ?: 0,
                pointsPossible = ao.intOrNull("pointsPossible") ?: 0,
                explanationSnapshot = ao.stringOrNull("explanationSnapshot"),
            )
        } ?: emptyList()

        return SessionAttempt(
            attemptId = attemptId,
            scheduleId = scheduleId,
            occurrenceId = occurrenceId,
            occurrenceDate = obj.stringOrNull("occurrenceDate") ?: "",
            sectionNameSnapshot = obj.stringOrNull("sectionNameSnapshot") ?: "",
            subjectId = obj.stringOrNull("subjectId") ?: "",
            subjectNameSnapshot = obj.stringOrNull("subjectNameSnapshot") ?: "",
            learningMode = mode,
            packageId = obj.stringOrNull("packageId") ?: "",
            packageTitleSnapshot = obj.stringOrNull("packageTitleSnapshot") ?: "",
            dayId = obj.stringOrNull("dayId") ?: "",
            dayTopicSnapshot = obj.stringOrNull("dayTopicSnapshot") ?: "",
            startedAt = obj.stringOrNull("startedAt") ?: "",
            finishedAt = obj.stringOrNull("finishedAt") ?: "",
            durationSeconds = obj.longOrNull("durationSeconds") ?: 0L,
            completed = obj.boolOrNull("completed") ?: true,
            questionsAttempted = obj.intOrNull("questionsAttempted") ?: 0,
            correctAnswers = obj.intOrNull("correctAnswers") ?: 0,
            totalPoints = obj.intOrNull("totalPoints") ?: 0,
            earnedPoints = obj.intOrNull("earnedPoints") ?: 0,
            needsReviewCount = obj.intOrNull("needsReviewCount") ?: 0,
            spellingAttempts = obj.intOrNull("spellingAttempts") ?: 0,
            spellingCorrect = obj.intOrNull("spellingCorrect") ?: 0,
            answers = answers,
        )
    }

    private fun parseIncorrect(obj: JsonValue.Obj?): IncorrectQuestionRecord? {
        if (obj == null) return null
        return IncorrectQuestionRecord(
            recordId = obj.stringOrNull("recordId") ?: return null,
            subjectId = obj.stringOrNull("subjectId") ?: "",
            subjectNameSnapshot = obj.stringOrNull("subjectNameSnapshot") ?: "",
            learningMode = LearningMode.fromString(obj.stringOrNull("learningMode")) ?: LearningMode.NOTES_QUIZ,
            packageId = obj.stringOrNull("packageId") ?: "",
            dayId = obj.stringOrNull("dayId") ?: "",
            questionId = obj.stringOrNull("questionId") ?: "",
            questionType = obj.stringOrNull("questionType") ?: "",
            promptSnapshot = obj.stringOrNull("promptSnapshot") ?: "",
            userAnswerSnapshot = obj.stringOrNull("userAnswerSnapshot") ?: "",
            correctAnswerSnapshot = obj.stringOrNull("correctAnswerSnapshot") ?: "",
            explanationSnapshot = obj.stringOrNull("explanationSnapshot"),
            recordedAt = obj.stringOrNull("recordedAt") ?: "",
            resolved = obj.boolOrNull("resolved") ?: false,
        )
    }

    private fun parseDifficultWord(obj: JsonValue.Obj?): DifficultWordRecord? {
        if (obj == null) return null
        return DifficultWordRecord(
            recordId = obj.stringOrNull("recordId") ?: return null,
            subjectId = obj.stringOrNull("subjectId") ?: "",
            subjectNameSnapshot = obj.stringOrNull("subjectNameSnapshot") ?: "",
            packageId = obj.stringOrNull("packageId") ?: "",
            dayId = obj.stringOrNull("dayId") ?: "",
            wordId = obj.stringOrNull("wordId") ?: "",
            word = obj.stringOrNull("word") ?: "",
            pronunciation = obj.stringOrNull("pronunciation"),
            amharicMeaning = obj.stringOrNull("amharicMeaning") ?: "",
            englishDefinition = obj.stringOrNull("englishDefinition"),
            exampleSentence = obj.stringOrNull("exampleSentence") ?: "",
            attempts = obj.intOrNull("attempts") ?: 0,
            correctCount = obj.intOrNull("correctCount") ?: 0,
            markedDifficultAt = obj.stringOrNull("markedDifficultAt") ?: "",
        )
    }

    private fun parseActiveSnapshot(obj: JsonValue.Obj?): ActiveSessionSnapshot? {
        if (obj == null) return null
        return ActiveSessionSnapshot(
            scheduleId = obj.stringOrNull("scheduleId") ?: return null,
            occurrenceId = obj.stringOrNull("occurrenceId") ?: return null,
            occurrenceDate = obj.stringOrNull("occurrenceDate") ?: "",
            sectionName = obj.stringOrNull("sectionName") ?: "",
            subjectName = obj.stringOrNull("subjectName") ?: "",
            learningMode = LearningMode.fromString(obj.stringOrNull("learningMode")) ?: LearningMode.NOTES_QUIZ,
            packageId = obj.stringOrNull("packageId") ?: "",
            dayId = obj.stringOrNull("dayId") ?: "",
            topic = obj.stringOrNull("topic") ?: "",
            openedAt = obj.stringOrNull("openedAt") ?: "",
        )
    }

    fun toJson(progress: ProgressFile): JsonValue.Obj = StudyJson.objOf(
        "formatVersion" to StudyJson.num(progress.formatVersion),
        "attempts" to StudyJson.arr(progress.attempts.map { a ->
            StudyJson.objOf(
                "attemptId" to StudyJson.str(a.attemptId),
                "scheduleId" to StudyJson.str(a.scheduleId),
                "occurrenceId" to StudyJson.str(a.occurrenceId),
                "occurrenceDate" to StudyJson.str(a.occurrenceDate),
                "sectionNameSnapshot" to StudyJson.str(a.sectionNameSnapshot),
                "subjectId" to StudyJson.str(a.subjectId),
                "subjectNameSnapshot" to StudyJson.str(a.subjectNameSnapshot),
                "learningMode" to StudyJson.str(a.learningMode.name),
                "packageId" to StudyJson.str(a.packageId),
                "packageTitleSnapshot" to StudyJson.str(a.packageTitleSnapshot),
                "dayId" to StudyJson.str(a.dayId),
                "dayTopicSnapshot" to StudyJson.str(a.dayTopicSnapshot),
                "startedAt" to StudyJson.str(a.startedAt),
                "finishedAt" to StudyJson.str(a.finishedAt),
                "durationSeconds" to StudyJson.num(a.durationSeconds),
                "completed" to StudyJson.bool(a.completed),
                "questionsAttempted" to StudyJson.num(a.questionsAttempted),
                "correctAnswers" to StudyJson.num(a.correctAnswers),
                "totalPoints" to StudyJson.num(a.totalPoints),
                "earnedPoints" to StudyJson.num(a.earnedPoints),
                "needsReviewCount" to StudyJson.num(a.needsReviewCount),
                "spellingAttempts" to StudyJson.num(a.spellingAttempts),
                "spellingCorrect" to StudyJson.num(a.spellingCorrect),
                "answers" to StudyJson.arr(a.answers.map { ans ->
                    StudyJson.objOf(
                        "questionId" to StudyJson.str(ans.questionId),
                        "questionType" to StudyJson.str(ans.questionType),
                        "promptSnapshot" to StudyJson.str(ans.promptSnapshot),
                        "userAnswer" to StudyJson.str(ans.userAnswer),
                        "correctAnswerSnapshot" to StudyJson.str(ans.correctAnswerSnapshot),
                        "isCorrect" to StudyJson.bool(ans.isCorrect),
                        "needsReview" to StudyJson.bool(ans.needsReview),
                        "pointsEarned" to StudyJson.num(ans.pointsEarned),
                        "pointsPossible" to StudyJson.num(ans.pointsPossible),
                        "explanationSnapshot" to StudyJson.str(ans.explanationSnapshot),
                    )
                }),
            )
        }),
        "incorrectQuestions" to StudyJson.arr(progress.incorrectQuestions.map { inc ->
            StudyJson.objOf(
                "recordId" to StudyJson.str(inc.recordId),
                "subjectId" to StudyJson.str(inc.subjectId),
                "subjectNameSnapshot" to StudyJson.str(inc.subjectNameSnapshot),
                "learningMode" to StudyJson.str(inc.learningMode.name),
                "packageId" to StudyJson.str(inc.packageId),
                "dayId" to StudyJson.str(inc.dayId),
                "questionId" to StudyJson.str(inc.questionId),
                "questionType" to StudyJson.str(inc.questionType),
                "promptSnapshot" to StudyJson.str(inc.promptSnapshot),
                "userAnswerSnapshot" to StudyJson.str(inc.userAnswerSnapshot),
                "correctAnswerSnapshot" to StudyJson.str(inc.correctAnswerSnapshot),
                "explanationSnapshot" to StudyJson.str(inc.explanationSnapshot),
                "recordedAt" to StudyJson.str(inc.recordedAt),
                "resolved" to StudyJson.bool(inc.resolved),
            )
        }),
        "difficultWords" to StudyJson.arr(progress.difficultWords.map { dw ->
            StudyJson.objOf(
                "recordId" to StudyJson.str(dw.recordId),
                "subjectId" to StudyJson.str(dw.subjectId),
                "subjectNameSnapshot" to StudyJson.str(dw.subjectNameSnapshot),
                "packageId" to StudyJson.str(dw.packageId),
                "dayId" to StudyJson.str(dw.dayId),
                "wordId" to StudyJson.str(dw.wordId),
                "word" to StudyJson.str(dw.word),
                "pronunciation" to StudyJson.str(dw.pronunciation),
                "amharicMeaning" to StudyJson.str(dw.amharicMeaning),
                "englishDefinition" to StudyJson.str(dw.englishDefinition),
                "exampleSentence" to StudyJson.str(dw.exampleSentence),
                "attempts" to StudyJson.num(dw.attempts),
                "correctCount" to StudyJson.num(dw.correctCount),
                "markedDifficultAt" to StudyJson.str(dw.markedDifficultAt),
            )
        }),
        "activeInProgress" to progress.activeInProgress?.let { act ->
            StudyJson.objOf(
                "scheduleId" to StudyJson.str(act.scheduleId),
                "occurrenceId" to StudyJson.str(act.occurrenceId),
                "occurrenceDate" to StudyJson.str(act.occurrenceDate),
                "sectionName" to StudyJson.str(act.sectionName),
                "subjectName" to StudyJson.str(act.subjectName),
                "learningMode" to StudyJson.str(act.learningMode.name),
                "packageId" to StudyJson.str(act.packageId),
                "dayId" to StudyJson.str(act.dayId),
                "topic" to StudyJson.str(act.topic),
                "openedAt" to StudyJson.str(act.openedAt),
            )
        },
    )
}
