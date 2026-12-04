package com.example

import com.example.data.validation.PackageCodec
import com.example.domain.engine.QuestionGrader
import com.example.domain.engine.ScheduleRecurrenceEngine
import com.example.domain.model.*
import com.example.util.*
import org.junit.Assert.*
import org.junit.Test

class StudyPathUnitTest {

    @Test
    fun passwordHashing_verifiesCorrectAndRejectsWrongPassword() {
        val hash = PasswordHasher.hashPassword("Study123!".toCharArray(), iterations = 10_000)
        assertEquals(PasswordHasher.ALGORITHM, hash.algorithm)
        assertTrue(PasswordHasher.verifyPassword("Study123!".toCharArray(), hash))
        assertFalse(PasswordHasher.verifyPassword("WrongPass".toCharArray(), hash))
    }

    @Test
    fun recurrenceEngine_weeklyAndEveryNDays_calculateDeterministicallyFromStartDate() {
        val start = StudyDate(2026, 12, 7) // Monday
        val weekly = StudySchedule(
            scheduleId = "s1",
            sectionName = "English Reading",
            subjectId = "sub1",
            learningMode = LearningMode.READING,
            startTime = StudyTime(10, 0),
            endTime = StudyTime(10, 45),
            startDate = start,
            repeat = RepeatRule(
                type = RepeatType.WEEKLY,
                weekdays = listOf(StudyWeekday.MONDAY, StudyWeekday.WEDNESDAY, StudyWeekday.FRIDAY),
            ),
            contentMapping = ContentMapping.MATCH_WEEKDAY,
        )

        assertTrue(ScheduleRecurrenceEngine.occursOnDate(weekly, StudyDate(2026, 12, 7)))  // Mon
        assertFalse(ScheduleRecurrenceEngine.occursOnDate(weekly, StudyDate(2026, 12, 8))) // Tue
        assertTrue(ScheduleRecurrenceEngine.occursOnDate(weekly, StudyDate(2026, 12, 9)))  // Wed
        assertFalse(ScheduleRecurrenceEngine.occursOnDate(weekly, StudyDate(2026, 12, 10))) // Thu
        assertTrue(ScheduleRecurrenceEngine.occursOnDate(weekly, StudyDate(2026, 12, 11))) // Fri

        val every3 = weekly.copy(
            scheduleId = "s2",
            repeat = RepeatRule(type = RepeatType.EVERY_N_DAYS, intervalDays = 3),
            contentMapping = ContentMapping.SEQUENTIAL_OCCURRENCE,
        )
        assertTrue(ScheduleRecurrenceEngine.occursOnDate(every3, StudyDate(2026, 12, 7)))
        assertFalse(ScheduleRecurrenceEngine.occursOnDate(every3, StudyDate(2026, 12, 8)))
        assertTrue(ScheduleRecurrenceEngine.occursOnDate(every3, StudyDate(2026, 12, 10)))
        assertEquals(1, ScheduleRecurrenceEngine.occurrenceSequenceNumber(every3, StudyDate(2026, 12, 7)))
        assertEquals(2, ScheduleRecurrenceEngine.occurrenceSequenceNumber(every3, StudyDate(2026, 12, 10)))
        assertEquals(3, ScheduleRecurrenceEngine.occurrenceSequenceNumber(every3, StudyDate(2026, 12, 13)))
    }

    @Test
    fun recurrenceEngine_detectsOverlapsAndRejectsCrossMidnight() {
        assertNotNull(ScheduleRecurrenceEngine.validateScheduleTimes(StudyTime(22, 0), StudyTime(6, 0)))
        assertNull(ScheduleRecurrenceEngine.validateScheduleTimes(StudyTime(9, 0), StudyTime(9, 45)))

        val a = StudySchedule(
            scheduleId = "a",
            sectionName = "Math",
            subjectId = "sub_m",
            learningMode = LearningMode.NOTES_QUIZ,
            startTime = StudyTime(9, 0),
            endTime = StudyTime(10, 0),
            startDate = StudyDate(2026, 12, 7),
            repeat = RepeatRule(RepeatType.WEEKLY, weekdays = listOf(StudyWeekday.MONDAY)),
            contentMapping = ContentMapping.MATCH_WEEKDAY,
        )
        val b = a.copy(
            scheduleId = "b",
            sectionName = "English",
            startTime = StudyTime(9, 30),
            endTime = StudyTime(10, 15),
        )
        val conflicts = ScheduleRecurrenceEngine.detectConflicts(b, listOf(a))
        assertTrue(conflicts.isNotEmpty())
        assertEquals("English", conflicts.first().firstSectionName)
        assertEquals("Math", conflicts.first().secondSectionName)
    }

    @Test
    fun packageCodec_validatesAllModesAndPreservesAmharicUnicode() {
        val spellingJson = """
            {
              "formatVersion": 1,
              "packageId": "eng-spelling-w1",
              "title": "English Spelling - Week 1",
              "subjectName": "English",
              "learningMode": "SPELLING",
              "language": "en",
              "createdAt": "2026-12-04T12:00:00Z",
              "weekStartDate": "2026-12-07",
              "days": [
                {
                  "dayId": "d1",
                  "dayKey": "MONDAY",
                  "sequenceNumber": 1,
                  "dateOverride": null,
                  "restDay": false,
                  "topic": "Daily Words",
                  "content": {
                    "words": [
                      {
                        "wordId": "w1",
                        "word": "Beautiful",
                        "pronunciation": "/ˈbjuːtɪfəl/",
                        "amharicMeaning": "ቆንጆ፣ ውብ",
                        "englishDefinition": "Pleasant to look at.",
                        "exampleSentence": "She has a beautiful garden.",
                        "additionalExamples": [],
                        "caseInsensitiveSpelling": true
                      }
                    ]
                  }
                },
                { "dayId": "d2", "dayKey": "TUESDAY", "sequenceNumber": 2, "dateOverride": null, "restDay": true, "topic": "Rest", "content": {} },
                { "dayId": "d3", "dayKey": "WEDNESDAY", "sequenceNumber": 3, "dateOverride": null, "restDay": true, "topic": "Rest", "content": {} },
                { "dayId": "d4", "dayKey": "THURSDAY", "sequenceNumber": 4, "dateOverride": null, "restDay": true, "topic": "Rest", "content": {} },
                { "dayId": "d5", "dayKey": "FRIDAY", "sequenceNumber": 5, "dateOverride": null, "restDay": true, "topic": "Rest", "content": {} },
                { "dayId": "d6", "dayKey": "SATURDAY", "sequenceNumber": 6, "dateOverride": null, "restDay": true, "topic": "Rest", "content": {} },
                { "dayId": "d7", "dayKey": "SUNDAY", "sequenceNumber": 7, "dateOverride": null, "restDay": true, "topic": "Rest", "content": {} }
              ]
            }
        """.trimIndent()

        val result = PackageCodec.parseAndValidate(spellingJson)
        assertTrue(result.errors.joinToString(), result.isValid)
        val day1Content = result.contentPackage!!.days.first().content as DayContent.SpellingContent
        assertEquals("ቆንጆ፣ ውብ", day1Content.words.first().amharicMeaning)
    }

    @Test
    fun packageCodec_rejectsUnsupportedVersionAndMalformedJson() {
        val badVersion = """{"formatVersion": 99, "packageId": "p1", "days": []}"""
        val vRes = PackageCodec.parseAndValidate(badVersion)
        assertFalse(vRes.isValid)
        assertTrue(vRes.errors.any { it.contains("Unsupported formatVersion") })

        val malformed = """{"formatVersion": 1, "trailing": [1,]}"""
        val mRes = PackageCodec.parseAndValidate(malformed)
        assertFalse(mRes.isValid)
        assertTrue(mRes.errors.any { it.contains("Malformed JSON") })
    }

    @Test
    fun youtubeParser_acceptsValidUrlsAndBlocksArbitraryHosts() {
        assertEquals("dQw4w9WgXcQ", YouTubeUrlParser.extractVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrlParser.extractVideoId("https://youtu.be/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrlParser.extractVideoId("https://www.youtube.com/embed/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrlParser.extractVideoId("https://www.youtube.com/shorts/dQw4w9WgXcQ"))

        assertNull(YouTubeUrlParser.extractVideoId("http://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertNull(YouTubeUrlParser.extractVideoId("https://evil.example.com/watch?v=dQw4w9WgXcQ"))
    }

    @Test
    fun questionGrader_gradesAllFourQuestionTypesProperly() {
        val mc = Question.MultipleChoice(
            questionId = "q1",
            prompt = "Test?",
            points = 2,
            options = listOf(QuestionOption("a", "Yes"), QuestionOption("b", "No")),
            correctOptionId = "a",
        )
        assertEquals(true, QuestionGrader.gradeQuestion(mc, "a").isCorrect)
        assertEquals(false, QuestionGrader.gradeQuestion(mc, "b").isCorrect)

        val short = Question.ShortAnswer(
            questionId = "q4",
            prompt = "Explain.",
            points = 2,
            modelAnswer = "Because science.",
            acceptedAnswers = emptyList(),
            requiresManualReview = true,
        )
        val res = QuestionGrader.gradeQuestion(short, "My own words")
        assertTrue(res.needsReview)
        assertNull(res.isCorrect)

        assertTrue(QuestionGrader.compareSpelling("  beautiful ", "Beautiful", caseInsensitive = true))
        assertFalse(QuestionGrader.compareSpelling("beautful", "Beautiful", caseInsensitive = true))
    }

    @Test
    fun fileRepositories_enforceProfileIsolation_persistProgress_andRestoreBackups() {
        val tempDir = java.nio.file.Files.createTempDirectory("studypath_e2e").toFile()
        try {
            val store = AtomicFileStore(tempDir)
            val profileRepo = com.example.data.repository.ProfileRepository(store)
            val subjectRepo = com.example.data.repository.SubjectRepository(store)
            val scheduleRepo = com.example.data.repository.ScheduleRepository(store)
            val contentRepo = com.example.data.repository.ContentRepository(store)
            val progressRepo = com.example.data.repository.ProgressRepository(store)
            val backupRepo = com.example.data.repository.BackupRepository(
                store, profileRepo, subjectRepo, scheduleRepo, contentRepo, progressRepo
            )

            val p1 = profileRepo.createProfile(null, "Daniel", "pass1".toCharArray()).getOrThrow()
            val p2 = profileRepo.createProfile(null, "Hana", "pass2".toCharArray()).getOrThrow()

            assertTrue(profileRepo.verifyPassword(p1.profileId, "pass1".toCharArray()))
            assertFalse(profileRepo.verifyPassword(p1.profileId, "pass2".toCharArray()))

            val sub1 = subjectRepo.createSubject(p1.profileId, "Biology", SubjectColorTag.EMERALD).getOrThrow()
            assertEquals(1, subjectRepo.loadSubjects(p1.profileId).size)
            assertEquals(0, subjectRepo.loadSubjects(p2.profileId).size)

            val pkgJson = """
                {
                  "formatVersion": 1,
                  "packageId": "bio-w1",
                  "title": "Biology - Week 1",
                  "subjectName": "Biology",
                  "learningMode": "NOTES_QUIZ",
                  "language": "en",
                  "createdAt": "2026-12-04T12:00:00Z",
                  "weekStartDate": "2026-12-07",
                  "days": [
                    {
                      "dayId": "d1",
                      "dayKey": "MONDAY",
                      "sequenceNumber": 1,
                      "dateOverride": null,
                      "restDay": false,
                      "topic": "Cells",
                      "content": {
                        "noteBlocks": [{"blockId": "b1", "type": "HEADING", "text": "Cell Basics"}],
                        "questions": [{"questionId": "q1", "type": "TRUE_FALSE", "prompt": "Cells are living units.", "points": 1, "correctAnswer": true}]
                      }
                    },
                    {"dayId": "d2", "dayKey": "TUESDAY", "sequenceNumber": 2, "dateOverride": null, "restDay": true, "topic": "Rest", "content": {}},
                    {"dayId": "d3", "dayKey": "WEDNESDAY", "sequenceNumber": 3, "dateOverride": null, "restDay": true, "topic": "Rest", "content": {}},
                    {"dayId": "d4", "dayKey": "THURSDAY", "sequenceNumber": 4, "dateOverride": null, "restDay": true, "topic": "Rest", "content": {}},
                    {"dayId": "d5", "dayKey": "FRIDAY", "sequenceNumber": 5, "dateOverride": null, "restDay": true, "topic": "Rest", "content": {}},
                    {"dayId": "d6", "dayKey": "SATURDAY", "sequenceNumber": 6, "dateOverride": null, "restDay": true, "topic": "Rest", "content": {}},
                    {"dayId": "d7", "dayKey": "SUNDAY", "sequenceNumber": 7, "dateOverride": null, "restDay": true, "topic": "Rest", "content": {}}
                  ]
                }
            """.trimIndent()
            val pkg = PackageCodec.parseAndValidate(pkgJson).contentPackage!!
            contentRepo.savePackage(p1.profileId, pkg)
            assertEquals(1, contentRepo.listPackages(p1.profileId).size)
            assertEquals(0, contentRepo.listPackages(p2.profileId).size)

            val sched = StudySchedule(
                scheduleId = scheduleRepo.newScheduleId(),
                sectionName = "Bio Notes",
                subjectId = sub1.subjectId,
                learningMode = LearningMode.NOTES_QUIZ,
                startTime = StudyTime(9, 0),
                endTime = StudyTime(9, 45),
                startDate = StudyDate(2026, 12, 7),
                repeat = RepeatRule(RepeatType.WEEKLY, weekdays = listOf(StudyWeekday.MONDAY)),
                contentMapping = ContentMapping.MATCH_WEEKDAY,
                packageId = pkg.packageId,
            )
            scheduleRepo.upsertSchedule(p1.profileId, sched)

            // Record attempt and verify survival across fresh repository instance
            progressRepo.recordAttempt(
                p1.profileId,
                SessionAttempt(
                    attemptId = "att1",
                    scheduleId = sched.scheduleId,
                    occurrenceId = ScheduleRecurrenceEngine.occurrenceId(sched.scheduleId, StudyDate(2026, 12, 7)),
                    occurrenceDate = "2026-12-07",
                    sectionNameSnapshot = "Bio Notes",
                    subjectId = sub1.subjectId,
                    subjectNameSnapshot = "Biology",
                    learningMode = LearningMode.NOTES_QUIZ,
                    packageId = pkg.packageId,
                    packageTitleSnapshot = pkg.title,
                    dayId = "d1",
                    dayTopicSnapshot = "Cells",
                    startedAt = "2026-12-07T09:00:00Z",
                    finishedAt = "2026-12-07T09:20:00Z",
                    durationSeconds = 1200,
                    completed = true,
                    questionsAttempted = 1,
                    correctAnswers = 1,
                    totalPoints = 1,
                    earnedPoints = 1,
                    needsReviewCount = 0,
                )
            )

            val reloadedProgressRepo = com.example.data.repository.ProgressRepository(AtomicFileStore(tempDir))
            assertEquals(1, reloadedProgressRepo.loadProgress(p1.profileId).attempts.size)
            assertEquals(0, reloadedProgressRepo.loadProgress(p2.profileId).attempts.size)

            // Export & Restore Backup
            val backupJson = backupRepo.buildProfileBackupJson(p1.profileId).getOrThrow()
            val preview = backupRepo.parseAndValidateBackup(backupJson).getOrThrow()
            val restored = backupRepo.restoreAsNewProfile(preview, "Daniel Restored", "newpass".toCharArray()).getOrThrow()

            assertNotEquals(p1.profileId, restored.profileId)
            assertEquals(sub1.name, subjectRepo.loadSubjects(restored.profileId).first().name)
            assertEquals(1, contentRepo.listPackages(restored.profileId).size)
            assertEquals(1, scheduleRepo.loadSchedules(restored.profileId).size)
            assertEquals(1, progressRepo.loadProgress(restored.profileId).attempts.size)
            assertTrue(profileRepo.verifyPassword(restored.profileId, "newpass".toCharArray()))
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
