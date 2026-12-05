package com.example.data.validation

import com.example.domain.model.*
import com.example.util.*

data class PackageValidationResult(
    val contentPackage: ContentPackage?,
    val errors: List<String>,
    val warnings: List<String>,
) {
    val isValid: Boolean get() = contentPackage != null && errors.isEmpty()
}

object PackageCodec {

    fun parseAndValidate(rawJson: String): PackageValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        val root = try {
            StudyJson.parseObject(rawJson)
        } catch (e: JsonSyntaxException) {
            return PackageValidationResult(
                contentPackage = null,
                errors = listOf("Malformed JSON: ${e.message}"),
                warnings = emptyList(),
            )
        }

        // formatVersion
        val formatVersion = root.intOrNull("formatVersion")
        if (formatVersion == null) {
            errors.add("formatVersion is missing or must be an integer.")
        } else if (formatVersion != ContentPackage.CURRENT_FORMAT_VERSION) {
            errors.add(
                "Unsupported formatVersion ($formatVersion). This file was created for a newer or unsupported app version."
            )
            return PackageValidationResult(null, errors, warnings)
        }

        val packageId = root.stringOrNull("packageId")?.trim().orEmpty()
        if (packageId.isEmpty()) {
            errors.add("packageId is missing or empty.")
        } else if (packageId.contains("..") || packageId.contains('/') || packageId.contains('\\')) {
            errors.add("packageId contains invalid path characters.")
        }

        val title = root.stringOrNull("title")?.trim().orEmpty()
        if (title.isEmpty()) errors.add("title is missing or empty.")

        val subjectName = root.stringOrNull("subjectName")?.trim().orEmpty()
        if (subjectName.isEmpty()) errors.add("subjectName is missing or empty.")

        val learningModeStr = root.stringOrNull("learningMode")
        val learningMode = LearningMode.fromString(learningModeStr)
        if (learningMode == null) {
            errors.add("learningMode is missing or invalid (expected NOTES_QUIZ, READING, SPELLING, or VIDEO).")
        }

        val language = root.stringOrNull("language")?.trim().orEmpty()
        if (language.isEmpty()) errors.add("language is missing or empty.")

        val createdAt = root.stringOrNull("createdAt")?.trim().orEmpty()
        if (createdAt.isEmpty()) errors.add("createdAt is missing or empty.")

        var weekStartDate: StudyDate? = null
        if (root.hasKey("weekStartDate") && !root.isNull("weekStartDate")) {
            val rawWeek = root.stringOrNull("weekStartDate")
            val parsed = StudyDate.parseOrNull(rawWeek)
            if (parsed == null) {
                errors.add("weekStartDate must be YYYY-MM-DD or null.")
            } else {
                weekStartDate = parsed
            }
        }

        val daysArr = root.arrOrNull("days")
        if (daysArr == null) {
            errors.add("days array is missing.")
            return PackageValidationResult(null, errors, warnings)
        }

        val seenDayIds = mutableSetOf<String>()
        val seenDayKeys = mutableSetOf<StudyWeekday>()
        val seenSequences = mutableSetOf<Int>()
        val parsedDays = mutableListOf<PackageDay>()

        daysArr.items.forEachIndexed { dayIdx, dayVal ->
            val dayPath = "days[$dayIdx]"
            val dayObj = dayVal as? JsonValue.Obj
            if (dayObj == null) {
                errors.add("$dayPath must be an object.")
                return@forEachIndexed
            }

            val dayId = dayObj.stringOrNull("dayId")?.trim().orEmpty()
            if (dayId.isEmpty()) {
                errors.add("$dayPath.dayId is missing or empty.")
            } else if (!seenDayIds.add(dayId)) {
                errors.add("$dayPath.dayId '$dayId' is duplicated.")
            }

            val dayKeyStr = dayObj.stringOrNull("dayKey")
            val dayKey = StudyWeekday.fromString(dayKeyStr)
            if (dayKey == null) {
                errors.add("$dayPath.dayKey is missing or invalid (expected MONDAY..SUNDAY).")
            } else if (!seenDayKeys.add(dayKey)) {
                errors.add("$dayPath.dayKey '${dayKey.name}' is duplicated.")
            }

            val seqNum = dayObj.intOrNull("sequenceNumber")
            if (seqNum == null || seqNum <= 0) {
                errors.add("$dayPath.sequenceNumber must be a positive integer.")
            } else if (!seenSequences.add(seqNum)) {
                errors.add("$dayPath.sequenceNumber ($seqNum) is duplicated.")
            }

            var dateOverride: StudyDate? = null
            if (dayObj.hasKey("dateOverride") && !dayObj.isNull("dateOverride")) {
                val rawDate = dayObj.stringOrNull("dateOverride")
                val parsed = StudyDate.parseOrNull(rawDate)
                if (parsed == null) {
                    errors.add("$dayPath.dateOverride must be YYYY-MM-DD or null.")
                } else {
                    dateOverride = parsed
                }
            }

            val restDay = dayObj.boolOrNull("restDay")
            if (restDay == null) {
                errors.add("$dayPath.restDay is missing or not a boolean.")
            }

            val topic = dayObj.stringOrNull("topic")?.trim().orEmpty()
            if (restDay == false && topic.isEmpty()) {
                warnings.add("$dayPath.topic is empty.")
            }

            val contentObj = dayObj.objOrNull("content")
            val dayContent = if (restDay == true) {
                DayContent.EmptyRestContent
            } else if (contentObj == null) {
                errors.add("$dayPath.content object is missing.")
                DayContent.EmptyRestContent
            } else if (learningMode != null) {
                parseDayContent(dayPath, learningMode, contentObj, errors, warnings)
            } else {
                DayContent.EmptyRestContent
            }

            var startTime: StudyTime? = null
            if (dayObj.hasKey("startTime") && !dayObj.isNull("startTime")) {
                startTime = StudyTime.parseOrNull(dayObj.stringOrNull("startTime"))
            }
            var endTime: StudyTime? = null
            if (dayObj.hasKey("endTime") && !dayObj.isNull("endTime")) {
                endTime = StudyTime.parseOrNull(dayObj.stringOrNull("endTime"))
            }
            val durationMinutes = dayObj.intOrNull("durationMinutes")

            if (dayKey != null && seqNum != null && restDay != null) {
                parsedDays.add(
                    PackageDay(
                        dayId = dayId,
                        dayKey = dayKey,
                        sequenceNumber = seqNum,
                        dateOverride = dateOverride,
                        restDay = restDay,
                        topic = topic,
                        startTime = startTime,
                        endTime = endTime,
                        durationMinutes = durationMinutes,
                        content = dayContent,
                    )
                )
            }
        }

        // Verify all 7 weekdays are explicitly accounted for (active or restDay=true)
        val missingDays = StudyWeekday.entries.filter { it !in seenDayKeys }
        if (missingDays.isNotEmpty()) {
            errors.add(
                "Weekly package must contain an entry (or restDay=true) for all 7 weekdays. Missing: ${
                    missingDays.joinToString(", ") { it.name }
                }"
            )
        }

        if (errors.isNotEmpty() || learningMode == null || formatVersion == null) {
            return PackageValidationResult(null, errors, warnings)
        }

        val pkg = ContentPackage(
            formatVersion = formatVersion,
            packageId = packageId,
            title = title,
            subjectName = subjectName,
            learningMode = learningMode,
            language = language,
            createdAt = createdAt,
            weekStartDate = weekStartDate,
            days = parsedDays.sortedBy { it.sequenceNumber },
        )
        return PackageValidationResult(pkg, emptyList(), warnings)
    }

    private fun parseDayContent(
        dayPath: String,
        mode: LearningMode,
        contentObj: JsonValue.Obj,
        errors: MutableList<String>,
        warnings: MutableList<String>,
    ): DayContent {
        return when (mode) {
            LearningMode.NOTES_QUIZ -> {
                val blocksArr = contentObj.arrOrNull("noteBlocks")
                if (blocksArr == null) errors.add("$dayPath.content.noteBlocks array is missing.")
                val questionsArr = contentObj.arrOrNull("questions")
                if (questionsArr == null) errors.add("$dayPath.content.questions array is missing.")

                val noteBlocks = mutableListOf<NoteBlock>()
                val seenBlockIds = mutableSetOf<String>()
                blocksArr?.items?.forEachIndexed { idx, v ->
                    val bPath = "$dayPath.content.noteBlocks[$idx]"
                    val obj = v as? JsonValue.Obj
                    if (obj == null) {
                        errors.add("$bPath must be an object.")
                        return@forEachIndexed
                    }
                    val blockId = obj.stringOrNull("blockId")?.trim().orEmpty()
                    if (blockId.isEmpty()) {
                        errors.add("$bPath.blockId is missing.")
                    } else if (!seenBlockIds.add(blockId)) {
                        errors.add("$bPath.blockId '$blockId' is duplicated.")
                    }
                    when (val type = obj.stringOrNull("type")?.uppercase()) {
                        "HEADING" -> {
                            val text = obj.stringOrNull("text")
                            if (text.isNullOrBlank()) errors.add("$bPath.text is missing.")
                            else noteBlocks.add(NoteBlock.Heading(blockId, text))
                        }
                        "SUBHEADING" -> {
                            val text = obj.stringOrNull("text")
                            if (text.isNullOrBlank()) errors.add("$bPath.text is missing.")
                            else noteBlocks.add(NoteBlock.Subheading(blockId, text))
                        }
                        "PARAGRAPH" -> {
                            val text = obj.stringOrNull("text")
                            if (text.isNullOrBlank()) {
                                errors.add("$bPath.text is missing.")
                            } else {
                                val trimmed = text.trim()
                                when {
                                    trimmed.startsWith("Definition:", true) || trimmed.startsWith("ልዩ ፍቺ:", true) -> {
                                        val parts = trimmed.substringAfter(":").split("—", limit = 2)
                                        val term = parts.getOrNull(0)?.trim().orEmpty()
                                        val def = parts.getOrNull(1)?.trim() ?: parts.getOrNull(0)?.trim().orEmpty()
                                        noteBlocks.add(NoteBlock.Definition(blockId, term, def))
                                    }
                                    trimmed.startsWith("Formula:", true) || trimmed.startsWith("ቀመር:", true) -> {
                                        val parts = trimmed.substringAfter(":").split("—", limit = 2)
                                        val title = parts.getOrNull(0)?.trim().orEmpty()
                                        val expr = parts.getOrNull(1)?.trim() ?: parts.getOrNull(0)?.trim().orEmpty()
                                        noteBlocks.add(NoteBlock.Formula(blockId, title, expr))
                                    }
                                    trimmed.startsWith("Example:", true) || trimmed.startsWith("ምሳሌ:", true) -> {
                                        val parts = trimmed.substringAfter(":").split("—", limit = 2)
                                        val title = parts.getOrNull(0)?.trim().orEmpty()
                                        val probSol = parts.getOrNull(1)?.trim() ?: ""
                                        noteBlocks.add(NoteBlock.Example(blockId, title, probSol, ""))
                                    }
                                    trimmed.startsWith("Important:", true) || trimmed.startsWith("አስፈላጊ:", true) -> {
                                        val impText = trimmed.substringAfter(":").trim()
                                        noteBlocks.add(NoteBlock.ImportantPoint(blockId, impText))
                                    }
                                    else -> noteBlocks.add(NoteBlock.Paragraph(blockId, text))
                                }
                            }
                        }
                        "BULLET_LIST" -> {
                            val items = obj.arrOrNull("items")?.items?.mapNotNull { (it as? JsonValue.Str)?.value }
                            if (items.isNullOrEmpty()) errors.add("$bPath.items array is missing or empty.")
                            else noteBlocks.add(NoteBlock.BulletList(blockId, items))
                        }
                        "NUMBERED_LIST" -> {
                            val items = obj.arrOrNull("items")?.items?.mapNotNull { (it as? JsonValue.Str)?.value }
                            if (items.isNullOrEmpty()) errors.add("$bPath.items array is missing or empty.")
                            else noteBlocks.add(NoteBlock.NumberedList(blockId, items))
                        }
                        "DEFINITION" -> {
                            val term = obj.stringOrNull("term").orEmpty()
                            val def = obj.stringOrNull("definition").orEmpty()
                            if (term.isBlank() || def.isBlank()) errors.add("$bPath requires term and definition.")
                            else noteBlocks.add(NoteBlock.Definition(blockId, term, def))
                        }
                        "FORMULA" -> {
                            val title = obj.stringOrNull("title").orEmpty()
                            val expr = obj.stringOrNull("expression").orEmpty()
                            val expl = obj.stringOrNull("explanation")
                            if (expr.isBlank()) errors.add("$bPath expression is missing.")
                            else noteBlocks.add(NoteBlock.Formula(blockId, title, expr, expl))
                        }
                        "EXAMPLE" -> {
                            val title = obj.stringOrNull("title").orEmpty()
                            val prob = obj.stringOrNull("problem").orEmpty()
                            val sol = obj.stringOrNull("solution").orEmpty()
                            if (prob.isBlank()) errors.add("$bPath problem is missing.")
                            else noteBlocks.add(NoteBlock.Example(blockId, title, prob, sol))
                        }
                        "IMPORTANT" -> {
                            val text = obj.stringOrNull("text")
                            if (text.isNullOrBlank()) errors.add("$bPath.text is missing.")
                            else noteBlocks.add(NoteBlock.ImportantPoint(blockId, text))
                        }
                        else -> errors.add("$bPath.type '${type ?: "null"}' is unsupported.")
                    }
                }

                val questions = parseQuestions("$dayPath.questions", questionsArr, null, errors)
                if (noteBlocks.isEmpty() && questions.isEmpty()) {
                    warnings.add("$dayPath has no note blocks or questions.")
                }
                DayContent.NotesQuizContent(noteBlocks, questions)
            }

            LearningMode.READING -> {
                val passagesArr = contentObj.arrOrNull("passages")
                if (passagesArr == null || passagesArr.items.isEmpty()) {
                    errors.add("$dayPath.content.passages array is missing or empty.")
                }
                val passages = mutableListOf<ReadingPassage>()
                val seenPassageIds = mutableSetOf<String>()
                passagesArr?.items?.forEachIndexed { idx, v ->
                    val pPath = "$dayPath.content.passages[$idx]"
                    val obj = v as? JsonValue.Obj
                    if (obj == null) {
                        errors.add("$pPath must be an object.")
                        return@forEachIndexed
                    }
                    val passageId = obj.stringOrNull("passageId")?.trim().orEmpty()
                    if (passageId.isEmpty()) errors.add("$pPath.passageId is missing.")
                    else if (!seenPassageIds.add(passageId)) errors.add("$pPath.passageId '$passageId' is duplicated.")

                    val title = obj.stringOrNull("title")?.trim().orEmpty()
                    if (title.isEmpty()) errors.add("$pPath.title is missing.")

                    val body = obj.stringOrNull("body")?.trim().orEmpty()
                    if (body.isEmpty()) errors.add("$pPath.body is missing.")

                    val level = obj.stringOrNull("level")?.trim()?.takeIf { it.isNotEmpty() }
                    val minutes = obj.intOrNull("estimatedReadingMinutes")
                    if (passageId.isNotEmpty() && title.isNotEmpty() && body.isNotEmpty()) {
                        passages.add(ReadingPassage(passageId, title, level, body, minutes))
                    }
                }

                val questionsArr = contentObj.arrOrNull("questions")
                val questions = if (questionsArr != null) {
                    parseQuestions("$dayPath.questions", questionsArr, seenPassageIds, errors)
                } else {
                    emptyList()
                }
                DayContent.ReadingContent(passages, questions)
            }

            LearningMode.SPELLING -> {
                val wordsArr = contentObj.arrOrNull("words")
                if (wordsArr == null || wordsArr.items.isEmpty()) {
                    errors.add("$dayPath.content.words array is missing or empty.")
                }
                val words = mutableListOf<SpellingWord>()
                val seenWordIds = mutableSetOf<String>()
                wordsArr?.items?.forEachIndexed { idx, v ->
                    val wPath = "$dayPath.content.words[$idx]"
                    val obj = v as? JsonValue.Obj
                    if (obj == null) {
                        errors.add("$wPath must be an object.")
                        return@forEachIndexed
                    }
                    val wordId = obj.stringOrNull("wordId")?.trim().orEmpty()
                    if (wordId.isEmpty()) errors.add("$wPath.wordId is missing.")
                    else if (!seenWordIds.add(wordId)) errors.add("$wPath.wordId '$wordId' is duplicated.")

                    val word = obj.stringOrNull("word")?.trim().orEmpty()
                    if (word.isEmpty()) errors.add("$wPath.word is missing.")

                    val amharic = obj.stringOrNull("amharicMeaning")?.trim().orEmpty()
                    if (amharic.isEmpty()) errors.add("$wPath.amharicMeaning is missing.")

                    val example = obj.stringOrNull("exampleSentence")?.trim().orEmpty()
                    if (example.isEmpty()) errors.add("$wPath.exampleSentence is missing.")

                    val pronunciation = obj.stringOrNull("pronunciation")?.trim()?.takeIf { it.isNotEmpty() }
                    val englishDef = obj.stringOrNull("englishDefinition")?.trim()?.takeIf { it.isNotEmpty() }
                    val exampleAmharic = obj.stringOrNull("exampleSentenceAmharic")?.trim()?.takeIf { it.isNotEmpty() }
                    val additional = obj.arrOrNull("additionalExamples")?.items
                        ?.mapNotNull { (it as? JsonValue.Str)?.value?.trim() }
                        ?.filter { it.isNotEmpty() }
                        ?: emptyList()
                    val caseInsensitive = obj.boolOrNull("caseInsensitiveSpelling") ?: true

                    if (wordId.isNotEmpty() && word.isNotEmpty() && amharic.isNotEmpty() && example.isNotEmpty()) {
                        words.add(
                            SpellingWord(
                                wordId = wordId,
                                word = word,
                                pronunciation = pronunciation,
                                amharicMeaning = amharic,
                                englishDefinition = englishDef,
                                exampleSentence = example,
                                exampleSentenceAmharic = exampleAmharic,
                                additionalExamples = additional,
                                caseInsensitiveSpelling = caseInsensitive,
                            )
                        )
                    }
                }
                DayContent.SpellingContent(words)
            }

            LearningMode.VIDEO -> {
                val videosArr = contentObj.arrOrNull("videos")
                if (videosArr == null || videosArr.items.isEmpty()) {
                    errors.add("$dayPath.content.videos array is missing or empty.")
                }
                val videos = mutableListOf<VideoItem>()
                val seenVideoIds = mutableSetOf<String>()
                videosArr?.items?.forEachIndexed { idx, v ->
                    val vPath = "$dayPath.content.videos[$idx]"
                    val obj = v as? JsonValue.Obj
                    if (obj == null) {
                        errors.add("$vPath must be an object.")
                        return@forEachIndexed
                    }
                    val videoId = obj.stringOrNull("videoId")?.trim().orEmpty()
                    if (videoId.isEmpty()) errors.add("$vPath.videoId is missing.")
                    else if (!seenVideoIds.add(videoId)) errors.add("$vPath.videoId '$videoId' is duplicated.")

                    val title = obj.stringOrNull("title")?.trim().orEmpty()
                    if (title.isEmpty()) errors.add("$vPath.title is missing.")

                    val youtubeUrl = obj.stringOrNull("youtubeUrl")?.trim().orEmpty()
                    val extractedId = YouTubeUrlParser.extractVideoId(youtubeUrl)
                    if (youtubeUrl.isEmpty()) {
                        errors.add("$vPath.youtubeUrl is missing.")
                    } else if (extractedId == null) {
                        errors.add("$vPath.youtubeUrl must be a valid HTTPS YouTube URL with a valid video ID.")
                    }

                    val desc = obj.stringOrNull("description")?.trim().orEmpty()
                    val questionsArr = obj.arrOrNull("questions")
                    val questions = if (questionsArr != null) {
                        parseQuestions("$vPath.questions", questionsArr, null, errors)
                    } else {
                        emptyList()
                    }

                    if (videoId.isNotEmpty() && title.isNotEmpty() && extractedId != null) {
                        videos.add(
                            VideoItem(
                                videoId = videoId,
                                title = title,
                                youtubeUrl = youtubeUrl,
                                extractedYoutubeId = extractedId,
                                description = desc,
                                questions = questions,
                            )
                        )
                    }
                }
                DayContent.VideoContent(videos)
            }
        }
    }

    private fun parseQuestions(
        questionsPath: String,
        arr: JsonValue.Arr?,
        validPassageIds: Set<String>?,
        errors: MutableList<String>,
    ): List<Question> {
        if (arr == null) return emptyList()
        val questions = mutableListOf<Question>()
        val seenIds = mutableSetOf<String>()
        arr.items.forEachIndexed { idx, item ->
            val qPath = "$questionsPath[$idx]"
            val obj = item as? JsonValue.Obj
            if (obj == null) {
                errors.add("$qPath must be an object.")
                return@forEachIndexed
            }
            val qId = obj.stringOrNull("questionId")?.trim().orEmpty()
            if (qId.isEmpty()) errors.add("$qPath.questionId is missing.")
            else if (!seenIds.add(qId)) errors.add("$qPath.questionId '$qId' is duplicated.")

            val passageId = obj.stringOrNull("passageId")?.trim()?.takeIf { it.isNotEmpty() }
            if (passageId != null && validPassageIds != null && passageId !in validPassageIds) {
                errors.add("$qPath.passageId '$passageId' does not match any passage in this day.")
            }

            val prompt = obj.stringOrNull("prompt")?.trim().orEmpty()
            if (prompt.isEmpty()) errors.add("$qPath.prompt is missing.")

            val points = obj.intOrNull("points")
            if (points == null || points < 0) errors.add("$qPath.points must be a non-negative integer.")

            val explanation = obj.stringOrNull("explanation")?.trim()?.takeIf { it.isNotEmpty() }
            val type = obj.stringOrNull("type")?.trim()?.uppercase()
            when (type) {
                "MULTIPLE_CHOICE" -> {
                    val optionsArr = obj.arrOrNull("options")
                    val options = mutableListOf<QuestionOption>()
                    val seenOptIds = mutableSetOf<String>()
                    if (optionsArr == null || optionsArr.items.size < 2) {
                        errors.add("$qPath.options must contain at least 2 options.")
                    } else {
                        optionsArr.items.forEachIndexed { oIdx, ov ->
                            val oObj = ov as? JsonValue.Obj
                            val oId = oObj?.stringOrNull("optionId")?.trim().orEmpty()
                            val oText = oObj?.stringOrNull("text")?.trim().orEmpty()
                            if (oId.isEmpty() || oText.isEmpty()) {
                                errors.add("$qPath.options[$oIdx] requires optionId and text.")
                            } else if (!seenOptIds.add(oId)) {
                                errors.add("$qPath.options[$oIdx].optionId '$oId' is duplicated.")
                            } else {
                                options.add(QuestionOption(oId, oText))
                            }
                        }
                    }
                    val correctOptId = obj.stringOrNull("correctOptionId")?.trim().orEmpty()
                    if (correctOptId.isEmpty()) {
                        errors.add("$qPath.correctOptionId is missing.")
                    } else if (options.isNotEmpty() && options.none { it.optionId == correctOptId }) {
                        errors.add("$qPath.correctOptionId '$correctOptId' does not match any optionId.")
                    }
                    if (qId.isNotEmpty() && prompt.isNotEmpty() && points != null && options.isNotEmpty() && correctOptId.isNotEmpty()) {
                        questions.add(
                            Question.MultipleChoice(
                                questionId = qId,
                                passageId = passageId,
                                prompt = prompt,
                                points = points,
                                options = options,
                                correctOptionId = correctOptId,
                                explanation = explanation,
                            )
                        )
                    }
                }
                "TRUE_FALSE" -> {
                    val correctAns = obj.boolOrNull("correctAnswer")
                    if (correctAns == null) {
                        errors.add("$qPath.correctAnswer is missing or must be a boolean (true/false).")
                    } else if (qId.isNotEmpty() && prompt.isNotEmpty() && points != null) {
                        questions.add(
                            Question.TrueFalse(
                                questionId = qId,
                                passageId = passageId,
                                prompt = prompt,
                                points = points,
                                correctAnswer = correctAns,
                                explanation = explanation,
                            )
                        )
                    }
                }
                "FILL_IN_THE_BLANK" -> {
                    val accepted = obj.arrOrNull("acceptedAnswers")?.items
                        ?.mapNotNull { (it as? JsonValue.Str)?.value?.trim() }
                        ?.filter { it.isNotEmpty() }
                    if (accepted.isNullOrEmpty()) {
                        errors.add("$qPath.acceptedAnswers must be a non-empty string array.")
                    } else if (qId.isNotEmpty() && prompt.isNotEmpty() && points != null) {
                        val caseInsensitive = obj.boolOrNull("caseInsensitive") ?: true
                        questions.add(
                            Question.FillInTheBlank(
                                questionId = qId,
                                passageId = passageId,
                                prompt = prompt,
                                points = points,
                                acceptedAnswers = accepted,
                                caseInsensitive = caseInsensitive,
                                explanation = explanation,
                            )
                        )
                    }
                }
                "SHORT_ANSWER" -> {
                    val modelAnswer = obj.stringOrNull("modelAnswer")?.trim()
                    val accepted = obj.arrOrNull("acceptedAnswers")?.items
                        ?.mapNotNull { (it as? JsonValue.Str)?.value?.trim() }
                        ?.filter { it.isNotEmpty() }
                        ?: emptyList()
                    val requiresReview = obj.boolOrNull("requiresManualReview") ?: accepted.isEmpty()
                    if (modelAnswer.isNullOrEmpty() && accepted.isEmpty()) {
                        errors.add("$qPath requires modelAnswer or acceptedAnswers.")
                    } else if (qId.isNotEmpty() && prompt.isNotEmpty() && points != null) {
                        questions.add(
                            Question.ShortAnswer(
                                questionId = qId,
                                passageId = passageId,
                                prompt = prompt,
                                points = points,
                                modelAnswer = modelAnswer.orEmpty(),
                                acceptedAnswers = accepted,
                                requiresManualReview = requiresReview,
                                explanation = explanation,
                            )
                        )
                    }
                }
                else -> errors.add("$qPath.type '${type ?: "null"}' is invalid.")
            }
        }
        return questions
    }

    fun toJson(pkg: ContentPackage): JsonValue.Obj = StudyJson.objOf(
        "formatVersion" to StudyJson.num(pkg.formatVersion),
        "packageId" to StudyJson.str(pkg.packageId),
        "title" to StudyJson.str(pkg.title),
        "subjectName" to StudyJson.str(pkg.subjectName),
        "learningMode" to StudyJson.str(pkg.learningMode.name),
        "language" to StudyJson.str(pkg.language),
        "createdAt" to StudyJson.str(pkg.createdAt),
        "weekStartDate" to StudyJson.str(pkg.weekStartDate?.toIsoString()),
        "days" to StudyJson.arr(pkg.days.map { dayToJson(it) }),
    )

    private fun dayToJson(day: PackageDay): JsonValue.Obj = StudyJson.objOf(
        "dayId" to StudyJson.str(day.dayId),
        "dayKey" to StudyJson.str(day.dayKey.name),
        "sequenceNumber" to StudyJson.num(day.sequenceNumber),
        "dateOverride" to StudyJson.str(day.dateOverride?.toIsoString()),
        "restDay" to StudyJson.bool(day.restDay),
        "topic" to StudyJson.str(day.topic),
        "startTime" to StudyJson.str(day.startTime?.toIsoString()),
        "endTime" to StudyJson.str(day.endTime?.toIsoString()),
        "durationMinutes" to StudyJson.num(day.durationMinutes),
        "content" to contentToJson(day.content),
    )

    private fun contentToJson(content: DayContent): JsonValue.Obj = when (content) {
        DayContent.EmptyRestContent -> StudyJson.objOf()
        is DayContent.NotesQuizContent -> StudyJson.objOf(
            "noteBlocks" to StudyJson.arr(content.noteBlocks.map { blockToJson(it) }),
            "questions" to StudyJson.arr(content.questions.map { questionToJson(it) }),
        )
        is DayContent.ReadingContent -> StudyJson.objOf(
            "passages" to StudyJson.arr(content.passages.map { p ->
                StudyJson.objOf(
                    "passageId" to StudyJson.str(p.passageId),
                    "title" to StudyJson.str(p.title),
                    "level" to StudyJson.str(p.level),
                    "body" to StudyJson.str(p.body),
                    "estimatedReadingMinutes" to StudyJson.num(p.estimatedReadingMinutes),
                )
            }),
            "questions" to StudyJson.arr(content.questions.map { questionToJson(it) }),
        )
        is DayContent.SpellingContent -> StudyJson.objOf(
            "words" to StudyJson.arr(content.words.map { w ->
                StudyJson.objOf(
                    "wordId" to StudyJson.str(w.wordId),
                    "word" to StudyJson.str(w.word),
                    "pronunciation" to StudyJson.str(w.pronunciation),
                    "amharicMeaning" to StudyJson.str(w.amharicMeaning),
                    "englishDefinition" to StudyJson.str(w.englishDefinition),
                    "exampleSentence" to StudyJson.str(w.exampleSentence),
                    "exampleSentenceAmharic" to StudyJson.str(w.exampleSentenceAmharic),
                    "additionalExamples" to StudyJson.arr(w.additionalExamples.map { StudyJson.str(it) }),
                    "caseInsensitiveSpelling" to StudyJson.bool(w.caseInsensitiveSpelling),
                )
            })
        )
        is DayContent.VideoContent -> StudyJson.objOf(
            "videos" to StudyJson.arr(content.videos.map { v ->
                StudyJson.objOf(
                    "videoId" to StudyJson.str(v.videoId),
                    "title" to StudyJson.str(v.title),
                    "youtubeUrl" to StudyJson.str(v.youtubeUrl),
                    "description" to StudyJson.str(v.description),
                    "questions" to StudyJson.arr(v.questions.map { questionToJson(it) }),
                )
            })
        )
    }

    private fun blockToJson(block: NoteBlock): JsonValue.Obj = when (block) {
        is NoteBlock.Heading -> StudyJson.objOf(
            "blockId" to StudyJson.str(block.blockId),
            "type" to StudyJson.str("HEADING"),
            "text" to StudyJson.str(block.text),
        )
        is NoteBlock.Subheading -> StudyJson.objOf(
            "blockId" to StudyJson.str(block.blockId),
            "type" to StudyJson.str("SUBHEADING"),
            "text" to StudyJson.str(block.text),
        )
        is NoteBlock.Paragraph -> StudyJson.objOf(
            "blockId" to StudyJson.str(block.blockId),
            "type" to StudyJson.str("PARAGRAPH"),
            "text" to StudyJson.str(block.text),
        )
        is NoteBlock.BulletList -> StudyJson.objOf(
            "blockId" to StudyJson.str(block.blockId),
            "type" to StudyJson.str("BULLET_LIST"),
            "items" to StudyJson.arr(block.items.map { StudyJson.str(it) }),
        )
        is NoteBlock.NumberedList -> StudyJson.objOf(
            "blockId" to StudyJson.str(block.blockId),
            "type" to StudyJson.str("NUMBERED_LIST"),
            "items" to StudyJson.arr(block.items.map { StudyJson.str(it) }),
        )
        is NoteBlock.Definition -> StudyJson.objOf(
            "blockId" to StudyJson.str(block.blockId),
            "type" to StudyJson.str("DEFINITION"),
            "term" to StudyJson.str(block.term),
            "definition" to StudyJson.str(block.definition),
        )
        is NoteBlock.Formula -> StudyJson.objOf(
            "blockId" to StudyJson.str(block.blockId),
            "type" to StudyJson.str("FORMULA"),
            "title" to StudyJson.str(block.title),
            "expression" to StudyJson.str(block.expression),
            "explanation" to StudyJson.str(block.explanation),
        )
        is NoteBlock.Example -> StudyJson.objOf(
            "blockId" to StudyJson.str(block.blockId),
            "type" to StudyJson.str("EXAMPLE"),
            "title" to StudyJson.str(block.title),
            "problem" to StudyJson.str(block.problem),
            "solution" to StudyJson.str(block.solution),
        )
        is NoteBlock.ImportantPoint -> StudyJson.objOf(
            "blockId" to StudyJson.str(block.blockId),
            "type" to StudyJson.str("IMPORTANT"),
            "text" to StudyJson.str(block.text),
        )
    }

    private fun questionToJson(q: Question): JsonValue.Obj {
        val base = linkedMapOf<String, JsonValue>(
            "questionId" to StudyJson.str(q.questionId),
            "type" to StudyJson.str(
                when (q) {
                    is Question.MultipleChoice -> "MULTIPLE_CHOICE"
                    is Question.TrueFalse -> "TRUE_FALSE"
                    is Question.FillInTheBlank -> "FILL_IN_THE_BLANK"
                    is Question.ShortAnswer -> "SHORT_ANSWER"
                }
            ),
            "prompt" to StudyJson.str(q.prompt),
            "points" to StudyJson.num(q.points),
        )
        if (q.passageId != null) {
            base["passageId"] = StudyJson.str(q.passageId)
        }
        when (q) {
            is Question.MultipleChoice -> {
                base["options"] = StudyJson.arr(q.options.map { opt ->
                    StudyJson.objOf(
                        "optionId" to StudyJson.str(opt.optionId),
                        "text" to StudyJson.str(opt.text),
                    )
                })
                base["correctOptionId"] = StudyJson.str(q.correctOptionId)
            }
            is Question.TrueFalse -> {
                base["correctAnswer"] = StudyJson.bool(q.correctAnswer)
            }
            is Question.FillInTheBlank -> {
                base["acceptedAnswers"] = StudyJson.arr(q.acceptedAnswers.map { StudyJson.str(it) })
                base["caseInsensitive"] = StudyJson.bool(q.caseInsensitive)
            }
            is Question.ShortAnswer -> {
                base["modelAnswer"] = StudyJson.str(q.modelAnswer)
                base["acceptedAnswers"] = StudyJson.arr(q.acceptedAnswers.map { StudyJson.str(it) })
                base["requiresManualReview"] = StudyJson.bool(q.requiresManualReview)
            }
        }
        if (q.explanation != null) {
            base["explanation"] = StudyJson.str(q.explanation)
        }
        return JsonValue.Obj(base)
    }
}
