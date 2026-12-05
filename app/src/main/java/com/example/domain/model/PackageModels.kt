package com.example.domain.model

import com.example.util.StudyDate
import com.example.util.StudyTime
import com.example.util.StudyWeekday

data class ContentPackage(
    val formatVersion: Int,
    val packageId: String,
    val title: String,
    val subjectName: String,
    val learningMode: LearningMode,
    val language: String,
    val createdAt: String,
    val weekStartDate: StudyDate? = null,
    val days: List<PackageDay>,
) {
    companion object {
        const val CURRENT_FORMAT_VERSION = 1
    }
}

data class PackageDay(
    val dayId: String,
    val dayKey: StudyWeekday,
    val sequenceNumber: Int,
    val dateOverride: StudyDate? = null,
    val restDay: Boolean = false,
    val topic: String = "",
    val startTime: StudyTime? = null,
    val endTime: StudyTime? = null,
    val durationMinutes: Int? = null,
    val content: DayContent = DayContent.EmptyRestContent,
)

sealed class DayContent {
    data object EmptyRestContent : DayContent()

    data class NotesQuizContent(
        val noteBlocks: List<NoteBlock>,
        val questions: List<Question>,
    ) : DayContent()

    data class ReadingContent(
        val passages: List<ReadingPassage>,
        val questions: List<Question>,
    ) : DayContent()

    data class SpellingContent(
        val words: List<SpellingWord>,
    ) : DayContent()

    data class VideoContent(
        val videos: List<VideoItem>,
    ) : DayContent()
}

sealed class NoteBlock {
    abstract val blockId: String

    data class Heading(
        override val blockId: String,
        val text: String,
    ) : NoteBlock()

    data class Subheading(
        override val blockId: String,
        val text: String,
    ) : NoteBlock()

    data class Paragraph(
        override val blockId: String,
        val text: String,
    ) : NoteBlock()

    data class BulletList(
        override val blockId: String,
        val items: List<String>,
    ) : NoteBlock()

    data class NumberedList(
        override val blockId: String,
        val items: List<String>,
    ) : NoteBlock()

    data class Definition(
        override val blockId: String,
        val term: String,
        val definition: String,
    ) : NoteBlock()

    data class Formula(
        override val blockId: String,
        val title: String,
        val expression: String,
        val explanation: String? = null,
    ) : NoteBlock()

    data class Example(
        override val blockId: String,
        val title: String,
        val problem: String,
        val solution: String,
    ) : NoteBlock()

    data class ImportantPoint(
        override val blockId: String,
        val text: String,
    ) : NoteBlock()
}

data class ReadingPassage(
    val passageId: String,
    val title: String,
    val level: String? = null,
    val body: String,
    val estimatedReadingMinutes: Int? = null,
)

data class SpellingWord(
    val wordId: String,
    val word: String,
    val pronunciation: String? = null,
    val amharicMeaning: String,
    val englishDefinition: String? = null,
    val exampleSentence: String,
    val exampleSentenceAmharic: String? = null,
    val additionalExamples: List<String> = emptyList(),
    val caseInsensitiveSpelling: Boolean = true,
)

data class VideoItem(
    val videoId: String,
    val title: String,
    val youtubeUrl: String,
    val extractedYoutubeId: String,
    val description: String = "",
    val questions: List<Question> = emptyList(),
)

data class QuestionOption(
    val optionId: String,
    val text: String,
)

sealed class Question {
    abstract val questionId: String
    abstract val passageId: String?
    abstract val prompt: String
    abstract val points: Int
    abstract val explanation: String?

    data class MultipleChoice(
        override val questionId: String,
        override val passageId: String? = null,
        override val prompt: String,
        override val points: Int,
        val options: List<QuestionOption>,
        val correctOptionId: String,
        override val explanation: String? = null,
    ) : Question()

    data class TrueFalse(
        override val questionId: String,
        override val passageId: String? = null,
        override val prompt: String,
        override val points: Int,
        val correctAnswer: Boolean,
        override val explanation: String? = null,
    ) : Question()

    data class FillInTheBlank(
        override val questionId: String,
        override val passageId: String? = null,
        override val prompt: String,
        override val points: Int,
        val acceptedAnswers: List<String>,
        val caseInsensitive: Boolean = true,
        override val explanation: String? = null,
    ) : Question()

    data class ShortAnswer(
        override val questionId: String,
        override val passageId: String? = null,
        override val prompt: String,
        override val points: Int,
        val modelAnswer: String,
        val acceptedAnswers: List<String> = emptyList(),
        val requiresManualReview: Boolean = true,
        override val explanation: String? = null,
    ) : Question()
}
