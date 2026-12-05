package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.engine.QuestionGrader
import com.example.domain.model.*
import com.example.media.OfflineTtsController
import com.example.media.TtsPlaybackState
import com.example.media.YouTubeEmbedPlayer
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.LearningModeBadge
import com.example.ui.theme.Emerald600
import com.example.util.StudyClock

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LessonRunnerScreen(
    occurrence: ScheduledOccurrence,
    bookmarks: List<BookmarkItem>,
    difficultWordIds: Set<String>,
    ttsController: OfflineTtsController,
    onMarkOpened: () -> Unit,
    onCompleteSession: (
        pkg: ContentPackage,
        day: PackageDay,
        startedAtIso: String,
        durationSeconds: Long,
        answers: List<QuestionAnswerSnapshot>,
        spellingAttempts: Int,
        spellingCorrect: Int,
    ) -> Unit,
    onToggleBookmark: (ContentPackage, PackageDay, ref: String, title: String, excerpt: String) -> Unit,
    onToggleDifficultWord: (ContentPackage, PackageDay, SpellingWord, attempts: Int, correct: Int) -> Unit,
    onAssignContent: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler {
        ttsController.stop()
        onBack()
    }

    val startedAtMillis = remember(occurrence.occurrenceId) { System.currentTimeMillis() }
    val startedAtIso = remember(occurrence.occurrenceId) { StudyClock.nowIsoUtc() }

    LaunchedEffect(occurrence.occurrenceId) {
        if (occurrence.contentState is OccurrenceContentState.LessonReady && !occurrence.isCompleted) {
            onMarkOpened()
        }
    }

    DisposableEffect(Unit) {
        onDispose { ttsController.stop() }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(occurrence.schedule.sectionName, style = MaterialTheme.typography.titleMedium)
                        Text(
                            occurrence.subject?.name ?: "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = {
                        ttsController.stop()
                        onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back from lesson")
                    }
                },
                actions = {
                    LearningModeBadge(occurrence.schedule.learningMode, modifier = Modifier.padding(end = 12.dp))
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when (val cs = occurrence.contentState) {
                is OccurrenceContentState.ContentNotAssigned,
                is OccurrenceContentState.PackageMissing -> {
                    Box(Modifier.padding(20.dp)) {
                        EmptyStateCard(
                            icon = Icons.Default.Inventory2,
                            title = stringResource(R.string.content_not_assigned),
                            subtitle = "This study section does not have a matching ${occurrence.schedule.learningMode.label} JSON package yet.",
                            actionLabel = stringResource(R.string.add_learning_content),
                            onAction = onAssignContent,
                        )
                    }
                }
                is OccurrenceContentState.SequenceExhausted -> {
                    Box(Modifier.padding(20.dp)) {
                        EmptyStateCard(
                            icon = Icons.Default.EventRepeat,
                            title = stringResource(R.string.import_next_week),
                            subtitle = "All lessons in '${cs.contentPackage.title}' have been reached. Import the next weekly package or adjust sequence behavior in Schedule.",
                            actionLabel = stringResource(R.string.add_learning_content),
                            onAction = onAssignContent,
                        )
                    }
                }
                is OccurrenceContentState.WeekdayMissingInPackage -> {
                    Box(Modifier.padding(20.dp)) {
                        EmptyStateCard(
                            icon = Icons.Default.EventBusy,
                            title = "No ${cs.weekday.displayName} entry",
                            subtitle = "'${cs.contentPackage.title}' has no lesson matching ${cs.weekday.displayName}.",
                            actionLabel = stringResource(R.string.add_learning_content),
                            onAction = onAssignContent,
                        )
                    }
                }
                is OccurrenceContentState.RestDay -> {
                    Box(Modifier.padding(20.dp)) {
                        EmptyStateCard(
                            icon = Icons.Default.SelfImprovement,
                            title = "Scheduled Rest Day",
                            subtitle = "Today is marked as a rest day in '${cs.contentPackage.title}'. Take time to recharge!",
                            actionLabel = "Back to Dashboard",
                            onAction = onBack,
                        )
                    }
                }
                is OccurrenceContentState.LessonReady -> {
                    val pkg = cs.contentPackage
                    val day = cs.day
                    LaunchedEffect(pkg.language) {
                        ttsController.setLanguageTag(pkg.language)
                    }

                    fun durationSec() = ((System.currentTimeMillis() - startedAtMillis) / 1000L).coerceAtLeast(1L)

                    when (val content = day.content) {
                        is DayContent.NotesQuizContent -> NotesLessonBody(
                            pkg = pkg,
                            day = day,
                            content = content,
                            bookmarks = bookmarks,
                            onToggleBookmark = { ref, title, excerpt ->
                                onToggleBookmark(pkg, day, ref, title, excerpt)
                            },
                            onComplete = { answers ->
                                onCompleteSession(pkg, day, startedAtIso, durationSec(), answers, 0, 0)
                            },
                        )
                        is DayContent.ReadingContent -> ReadingLessonBody(
                            pkg = pkg,
                            day = day,
                            content = content,
                            bookmarks = bookmarks,
                            ttsController = ttsController,
                            onToggleBookmark = { ref, title, excerpt ->
                                onToggleBookmark(pkg, day, ref, title, excerpt)
                            },
                            onComplete = { answers ->
                                onCompleteSession(pkg, day, startedAtIso, durationSec(), answers, 0, 0)
                            },
                        )
                        is DayContent.SpellingContent -> SpellingLessonBody(
                            pkg = pkg,
                            day = day,
                            content = content,
                            difficultWordIds = difficultWordIds,
                            ttsController = ttsController,
                            onToggleDifficult = { word, att, cor ->
                                onToggleDifficultWord(pkg, day, word, att, cor)
                            },
                            onComplete = { attempts, correct ->
                                onCompleteSession(pkg, day, startedAtIso, durationSec(), emptyList(), attempts, correct)
                            },
                        )
                        is DayContent.VideoContent -> VideoLessonBody(
                            pkg = pkg,
                            day = day,
                            content = content,
                            onComplete = { answers ->
                                onCompleteSession(pkg, day, startedAtIso, durationSec(), answers, 0, 0)
                            },
                        )
                        DayContent.EmptyRestContent -> Unit
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotesLessonBody(
    pkg: ContentPackage,
    day: PackageDay,
    content: DayContent.NotesQuizContent,
    bookmarks: List<BookmarkItem>,
    onToggleBookmark: (ref: String, title: String, excerpt: String) -> Unit,
    onComplete: (List<QuestionAnswerSnapshot>) -> Unit,
) {
    var markedCompleteOnly by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    var showToc by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState()

    val tocItems = remember(content.noteBlocks) {
        content.noteBlocks.mapNotNull { block ->
            when (block) {
                is NoteBlock.Heading -> block.blockId to block.text
                is NoteBlock.Subheading -> block.blockId to block.text
                else -> null
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Chapter Header Banner
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = pkg.subjectName,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                        if (tocItems.isNotEmpty()) {
                            TextButton(onClick = { showToc = true }) {
                                Icon(Icons.Default.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Contents (${tocItems.size})")
                            }
                        }
                    }

                    Text(
                        text = day.topic.ifBlank { pkg.title },
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 4.dp),
                        thickness = 2.dp,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                    )

                    Text(
                        text = "Digital Textbook Chapter • Continuous Reading Mode",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Continuous Textbook Body Blocks (No separate cards per note!)
            content.noteBlocks.forEach { block ->
                val ref = "block:${block.blockId}"
                val isBookmarked = bookmarks.any {
                    it.packageId == pkg.packageId && it.dayId == day.dayId && it.blockOrPassageRef == ref
                }
                val blockExcerpt = when (block) {
                    is NoteBlock.Heading -> block.text
                    is NoteBlock.Subheading -> block.text
                    is NoteBlock.Paragraph -> block.text
                    is NoteBlock.BulletList -> block.items.joinToString(" • ")
                    is NoteBlock.NumberedList -> block.items.joinToString(" • ")
                    is NoteBlock.Definition -> "${block.term}: ${block.definition}"
                    is NoteBlock.Formula -> "${block.title}: ${block.expression}"
                    is NoteBlock.Example -> "${block.title}: ${block.problem}"
                    is NoteBlock.ImportantPoint -> block.text
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                renderTextbookBlock(block)
                            }
                            IconButton(
                                onClick = { onToggleBookmark(ref, day.topic, blockExcerpt) },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                    contentDescription = "Bookmark section",
                                    tint = if (isBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(12.dp))

            if (content.questions.isNotEmpty()) {
                Text(
                    text = "Chapter Knowledge Check",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                QuestionFlowSection(
                    questions = content.questions,
                    onSubmitAttempt = onComplete,
                )
            } else {
                Button(
                    onClick = {
                        markedCompleteOnly = true
                        onComplete(emptyList())
                    },
                    enabled = !markedCompleteOnly,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (markedCompleteOnly) "Chapter Completed" else "Mark Chapter Completed")
                }
            }
        }
    }

    if (showToc) {
        ModalBottomSheet(
            onDismissRequest = { showToc = false },
            sheetState = sheetState,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = "Table of Contents",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                HorizontalDivider()
                if (tocItems.isEmpty()) {
                    Text("No section headings found in this chapter.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        tocItems.forEachIndexed { idx, (_, title) ->
                            Surface(
                                onClick = { showToc = false },
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "${idx + 1}.",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.bodyLarge,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun renderTextbookBlock(block: NoteBlock) {
    when (block) {
        is NoteBlock.Heading -> {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = block.text,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                HorizontalDivider(
                    thickness = 1.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f),
                )
            }
        }
        is NoteBlock.Subheading -> {
            Spacer(Modifier.height(6.dp))
            Text(
                text = block.text,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        is NoteBlock.Paragraph -> {
            Text(
                text = block.text,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 17.sp,
                    lineHeight = 28.sp,
                ),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
            )
        }
        is NoteBlock.BulletList -> {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                block.items.forEach { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text("•", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Text(
                            text = item,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 16.sp,
                                lineHeight = 26.sp,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        is NoteBlock.NumberedList -> {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                block.items.forEachIndexed { idx, item ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = "${idx + 1}.",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = item,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 16.sp,
                                lineHeight = 26.sp,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        is NoteBlock.Definition -> {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
            ) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .width(5.dp)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.primary),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Default.MenuBook,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "DEFINITION: ${block.term}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text(
                            text = block.definition,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 16.sp,
                                lineHeight = 26.sp,
                            ),
                        )
                    }
                }
            }
        }
        is NoteBlock.Formula -> {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.3f)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (block.title.isNotBlank()) {
                        Text(
                            text = block.title.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                    Text(
                        text = block.expression,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                        ),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (!block.explanation.isNullOrBlank()) {
                        Text(
                            text = block.explanation,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        is NoteBlock.Example -> {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primary,
                        ) {
                            Text(
                                text = " EXAMPLE ",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        if (block.title.isNotBlank()) {
                            Text(
                                text = block.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    Text(
                        text = block.problem,
                        style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 26.sp),
                    )
                    if (block.solution.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "Solution:",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = block.solution,
                                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 24.sp),
                                )
                            }
                        }
                    }
                }
            }
        }
        is NoteBlock.ImportantPoint -> {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.2f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.3f)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        Icons.Default.Lightbulb,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(24.dp),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "IMPORTANT",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error,
                        )
                        Text(
                            text = block.text,
                            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 26.sp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadingLessonBody(
    pkg: ContentPackage,
    day: PackageDay,
    content: DayContent.ReadingContent,
    bookmarks: List<BookmarkItem>,
    ttsController: OfflineTtsController,
    onToggleBookmark: (ref: String, title: String, excerpt: String) -> Unit,
    onComplete: (List<QuestionAnswerSnapshot>) -> Unit,
) {
    val ttsState by ttsController.state.collectAsState()
    var showVoicePicker by remember { mutableStateOf(false) }
    var activePassageText by remember(day.dayId) {
        mutableStateOf(content.passages.joinToString("\n\n") { "${it.title}. ${it.body}" })
    }
    var readingCompletedOnly by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Offline TTS Controls Card
        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
            ),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.Default.RecordVoiceOver, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Offline Read Aloud", style = MaterialTheme.typography.titleSmall)
                    }
                    OutlinedButton(onClick = { showVoicePicker = true }) {
                        Text("Voice")
                    }
                }

                if (ttsState.missingVoiceMessage != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = ttsState.missingVoiceMessage!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            TextButton(onClick = { ttsController.openAndroidTtsSettings() }) {
                                Text("Open Android Speech Settings")
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = {
                            when (ttsState.playbackState) {
                                TtsPlaybackState.IDLE -> ttsController.speakPassage(activePassageText)
                                TtsPlaybackState.SPEAKING -> ttsController.pause()
                                TtsPlaybackState.PAUSED -> ttsController.resume()
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = when (ttsState.playbackState) {
                                TtsPlaybackState.SPEAKING -> Icons.Default.Pause
                                else -> Icons.Default.PlayArrow
                            },
                            contentDescription = null,
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            when (ttsState.playbackState) {
                                TtsPlaybackState.IDLE -> "Play"
                                TtsPlaybackState.SPEAKING -> "Pause"
                                TtsPlaybackState.PAUSED -> "Resume"
                            }
                        )
                    }
                    OutlinedButton(onClick = { ttsController.stop() }) {
                        Icon(Icons.Default.Stop, contentDescription = "Stop reading")
                    }
                    OutlinedButton(onClick = {
                        if (ttsState.totalChunks == 0) ttsController.speakPassage(activePassageText)
                        else ttsController.restart()
                    }) {
                        Icon(Icons.Default.Replay, contentDescription = "Restart reading")
                    }
                }

                // Rate & Pitch
                Column {
                    Text(
                        "Speed: ${String.format("%.2fx", ttsState.speechRate)}",
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Slider(
                        value = ttsState.speechRate,
                        onValueChange = { ttsController.setSpeechRate(it) },
                        valueRange = 0.5f..2.0f,
                    )
                    Text(
                        "Pitch: ${String.format("%.2f", ttsState.speechPitch)}",
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Slider(
                        value = ttsState.speechPitch,
                        onValueChange = { ttsController.setPitch(it) },
                        valueRange = 0.5f..2.0f,
                    )
                    if (ttsState.supportsIndependentVolume) {
                        Text(
                            "Speech Volume: ${(ttsState.speechVolume * 100).toInt()}% (device media volume also applies)",
                            style = MaterialTheme.typography.labelSmall,
                        )
                        Slider(
                            value = ttsState.speechVolume,
                            onValueChange = { ttsController.setSpeechVolume(it) },
                            valueRange = 0.0f..1.0f,
                        )
                    } else {
                        Text(
                            "Device media volume controls speech sound.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // Passages as Continuous Digital Textbook Document
        content.passages.forEach { passage ->
            val ref = "passage:${passage.passageId}"
            val isBookmarked = bookmarks.any {
                it.packageId == pkg.packageId && it.dayId == day.dayId && it.blockOrPassageRef == ref
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = passage.title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        val meta = listOfNotNull(
                            passage.level,
                            passage.estimatedReadingMinutes?.let { "$it min read" },
                        ).joinToString(" • ")
                        if (meta.isNotBlank()) {
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }
                    IconButton(onClick = {
                        onToggleBookmark(ref, passage.title, passage.body)
                    }) {
                        Icon(
                            imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            contentDescription = "Bookmark passage",
                            tint = if (isBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        )
                    }
                }

                HorizontalDivider(
                    thickness = 1.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                )

                var currentCursor = 0
                val paragraphs = passage.body.split("\n").filter { it.isNotBlank() }.map { para ->
                    val start = passage.body.indexOf(para, currentCursor)
                    currentCursor = start + para.length
                    ParagraphTextInfo(para, start)
                }

                paragraphs.forEach { paraInfo ->
                    HighlightedParagraph(
                        paragraphText = paraInfo,
                        activeRange = ttsState.activeHighlightRange,
                    )
                }
            }
        }

        if (content.questions.isNotEmpty()) {
            HorizontalDivider()
            QuestionFlowSection(
                questions = content.questions,
                onSubmitAttempt = onComplete,
            )
        } else {
            Button(
                onClick = {
                    readingCompletedOnly = true
                    onComplete(emptyList())
                },
                enabled = !readingCompletedOnly,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (readingCompletedOnly) "Reading Completed" else "Complete Reading")
            }
        }
    }

    if (showVoicePicker) {
        AlertDialog(
            onDismissRequest = { showVoicePicker = false },
            title = { Text("Installed Offline Voices") },
            text = {
                if (ttsState.availableOfflineVoices.isEmpty()) {
                    Text("No offline voices detected. Open Android Speech Settings to download an offline voice.")
                } else {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ttsState.availableOfflineVoices.forEach { v ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                RadioButton(
                                    selected = ttsState.selectedVoiceName == v.name,
                                    onClick = {
                                        ttsController.selectVoice(v.name)
                                        showVoicePicker = false
                                    },
                                )
                                Text(v.displayLabel, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { ttsController.openAndroidTtsSettings() }) {
                    Text("Speech Settings")
                }
            },
            dismissButton = {
                TextButton(onClick = { showVoicePicker = false }) { Text("Close") }
            },
        )
    }
}

private fun OfflineTtsController.setPitch(pitch: Float) = setSpeechPitch(pitch)

data class ParagraphTextInfo(
    val text: String,
    val absoluteStart: Int,
)

@Composable
private fun HighlightedParagraph(
    paragraphText: ParagraphTextInfo,
    activeRange: IntRange?,
) {
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val onPrimaryContainer = MaterialTheme.colorScheme.onPrimaryContainer
    val onSurface = MaterialTheme.colorScheme.onSurface

    val words = remember(paragraphText.text) {
        val list = mutableListOf<Triple<String, Int, Int>>()
        val matcher = Regex("\\S+").findAll(paragraphText.text)
        for (m in matcher) {
            list.add(Triple(m.value, m.range.first, m.range.last + 1))
        }
        list
    }

    val annotatedString = remember(paragraphText.text, activeRange, primaryContainer, onPrimaryContainer, onSurface) {
        buildAnnotatedString {
            var lastIdx = 0
            val absStart = paragraphText.absoluteStart
            for ((word, localStart, localEnd) in words) {
                if (localStart > lastIdx) {
                    append(paragraphText.text.substring(lastIdx, localStart))
                }
                val wordAbsStart = absStart + localStart
                val wordAbsEnd = absStart + localEnd
                val isHighlighted = activeRange != null && (
                    wordAbsStart in activeRange ||
                        wordAbsEnd in activeRange ||
                        (wordAbsStart <= activeRange.first && wordAbsEnd >= activeRange.last)
                )

                pushStyle(
                    SpanStyle(
                        background = if (isHighlighted) primaryContainer else Color.Transparent,
                        color = if (isHighlighted) onPrimaryContainer else onSurface.copy(alpha = 0.9f),
                        fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Normal,
                    )
                )
                append(word)
                pop()
                lastIdx = localEnd
            }
            if (lastIdx < paragraphText.text.length) {
                append(paragraphText.text.substring(lastIdx))
            }
        }
    }

    Text(
        text = annotatedString,
        style = MaterialTheme.typography.bodyLarge.copy(
            fontSize = 17.sp,
            lineHeight = 28.sp,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun SpellingLessonBody(
    pkg: ContentPackage,
    day: PackageDay,
    content: DayContent.SpellingContent,
    difficultWordIds: Set<String>,
    ttsController: OfflineTtsController,
    onToggleDifficult: (SpellingWord, attempts: Int, correct: Int) -> Unit,
    onComplete: (attempts: Int, correct: Int) -> Unit,
) {
    val words = content.words
    if (words.isEmpty()) return

    var currentIndex by remember(day.dayId) { mutableIntStateOf(0) }
    var listMode by remember { mutableStateOf(false) }
    var hideWord by remember(currentIndex, day.dayId) { mutableStateOf(true) }
    var typedSpelling by remember(currentIndex, day.dayId) { mutableStateOf("") }
    var lastCheckPassed by remember(currentIndex, day.dayId) { mutableStateOf<Boolean?>(null) }
    var totalAttempts by remember(day.dayId) { mutableIntStateOf(0) }
    var totalCorrect by remember(day.dayId) { mutableIntStateOf(0) }
    val perWordAttempts = remember(day.dayId) { mutableStateMapOf<String, Int>() }
    val perWordCorrect = remember(day.dayId) { mutableStateMapOf<String, Int>() }
    var sessionSaved by remember(day.dayId) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = day.topic.ifBlank { "Spelling Practice" },
                style = MaterialTheme.typography.titleLarge,
            )
            TextButton(onClick = { listMode = !listMode }) {
                Text(if (listMode) "Practice Card" else "Browse Word List (${words.size})")
            }
        }

        // Accuracy Summary
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            shape = RoundedCornerShape(12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Attempts: $totalAttempts", style = MaterialTheme.typography.labelLarge)
                Text("Correct: $totalCorrect", style = MaterialTheme.typography.labelLarge, color = Emerald600)
                val acc = if (totalAttempts > 0) (totalCorrect * 100) / totalAttempts else 0
                Text("Accuracy: $acc%", style = MaterialTheme.typography.labelLarge)
            }
        }

        if (listMode) {
            words.forEachIndexed { idx, w ->
                Card(
                    onClick = {
                        currentIndex = idx
                        listMode = false
                    },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(w.word, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(w.amharicMeaning, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
                            if (!w.pronunciation.isNullOrBlank()) {
                                Text(w.pronunciation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        IconButton(onClick = { ttsController.speakWord(w.word) }) {
                            Icon(Icons.Default.VolumeUp, contentDescription = "Pronounce ${w.word}")
                        }
                    }
                }
            }
        } else {
            val word = words[currentIndex.coerceIn(0, words.lastIndex)]
            val isDifficult = word.wordId in difficultWordIds

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Word ${currentIndex + 1} of ${words.size}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        Row {
                            IconButton(onClick = { ttsController.speakWord(word.word) }) {
                                Icon(Icons.Default.VolumeUp, contentDescription = "Pronounce word")
                            }
                            IconButton(
                                onClick = {
                                    onToggleDifficult(
                                        word,
                                        perWordAttempts[word.wordId] ?: 0,
                                        perWordCorrect[word.wordId] ?: 0,
                                    )
                                },
                            ) {
                                Icon(
                                    imageVector = if (isDifficult) Icons.Default.Star else Icons.Default.StarBorder,
                                    contentDescription = if (isDifficult) "Unmark difficult word" else "Mark word as difficult",
                                    tint = if (isDifficult) Color(0xFFD97706) else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    // Word reveal / hide
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (hideWord && lastCheckPassed != false) "•••••• (Hidden for practice)" else word.word,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        TextButton(onClick = { hideWord = !hideWord }) {
                            Text(if (hideWord) "Reveal Word" else "Hide Word")
                        }
                    }

                    if (!word.pronunciation.isNullOrBlank()) {
                        Text(
                            text = "Pronunciation: ${word.pronunciation}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    // Exact Amharic / Ethiopic meaning
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text("Amharic Meaning", style = MaterialTheme.typography.labelSmall)
                            Text(
                                text = word.amharicMeaning,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }

                    if (!word.englishDefinition.isNullOrBlank()) {
                        Text(
                            text = "Definition: ${word.englishDefinition}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Text(
                        text = "Example: ${if (hideWord && lastCheckPassed == null) maskWord(word.exampleSentence, word.word) else word.exampleSentence}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!word.exampleSentenceAmharic.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.4f),
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text("Amharic Example Meaning", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
                                Text(
                                    text = if (hideWord && lastCheckPassed == null) "••••••••••••" else word.exampleSentenceAmharic,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                    word.additionalExamples.forEach { ex ->
                        Text(
                            text = "• ${if (hideWord && lastCheckPassed == null) maskWord(ex, word.word) else ex}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    HorizontalDivider()

                    OutlinedTextField(
                        value = typedSpelling,
                        onValueChange = { typedSpelling = it },
                        label = { Text("Type the English spelling") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("spelling_input"),
                    )

                    if (lastCheckPassed == true) {
                        Text(
                            text = "Correct! Well spelled.",
                            color = Emerald600,
                            style = MaterialTheme.typography.titleSmall,
                        )
                    } else if (lastCheckPassed == false) {
                        Text(
                            text = "Not quite. Correct spelling: ${word.word} — try typing it again!",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    Button(
                        onClick = {
                            val ok = QuestionGrader.compareSpelling(
                                input = typedSpelling,
                                expected = word.word,
                                caseInsensitive = word.caseInsensitiveSpelling,
                            )
                            totalAttempts++
                            perWordAttempts[word.wordId] = (perWordAttempts[word.wordId] ?: 0) + 1
                            if (ok) {
                                totalCorrect++
                                perWordCorrect[word.wordId] = (perWordCorrect[word.wordId] ?: 0) + 1
                            }
                            lastCheckPassed = ok
                        },
                        enabled = typedSpelling.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("check_spelling_button"),
                    ) {
                        Text("Check Spelling")
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (currentIndex > 0) {
                    OutlinedButton(
                        onClick = { currentIndex-- },
                        modifier = Modifier.weight(1f),
                    ) { Text("Previous Word") }
                }
                if (currentIndex < words.lastIndex) {
                    Button(
                        onClick = { currentIndex++ },
                        modifier = Modifier.weight(1f),
                    ) { Text("Next Word") }
                } else {
                    Button(
                        onClick = {
                            sessionSaved = true
                            onComplete(totalAttempts, totalCorrect)
                        },
                        enabled = !sessionSaved,
                        modifier = Modifier.weight(1f),
                    ) { Text(if (sessionSaved) "Saved!" else "Finish & Save") }
                }
            }
        }
    }
}

private fun maskWord(sentence: String, word: String): String {
    if (word.isBlank()) return sentence
    return sentence.replace(Regex("\\b${Regex.escape(word)}\\b", RegexOption.IGNORE_CASE), "_____")
}

@Composable
private fun VideoLessonBody(
    pkg: ContentPackage,
    day: PackageDay,
    content: DayContent.VideoContent,
    onComplete: (List<QuestionAnswerSnapshot>) -> Unit,
) {
    var selectedVideoIdx by remember(day.dayId) { mutableIntStateOf(0) }
    val videos = content.videos
    if (videos.isEmpty()) return
    val currentVideo = videos[selectedVideoIdx.coerceIn(0, videos.lastIndex)]
    var watchedSaved by remember(currentVideo.videoId) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (videos.size > 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                videos.forEachIndexed { idx, v ->
                    FilterChip(
                        selected = selectedVideoIdx == idx,
                        onClick = { selectedVideoIdx = idx },
                        label = { Text("Video ${idx + 1}") },
                    )
                }
            }
        }

        Text(
            text = currentVideo.title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )

        YouTubeEmbedPlayer(
            youtubeUrl = currentVideo.youtubeUrl,
            videoTitle = currentVideo.title,
        )

        if (currentVideo.description.isNotBlank()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Text(
                    text = currentVideo.description,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(14.dp),
                )
            }
        }

        if (currentVideo.questions.isNotEmpty()) {
            HorizontalDivider()
            QuestionFlowSection(
                questions = currentVideo.questions,
                onSubmitAttempt = onComplete,
            )
        } else {
            Button(
                onClick = {
                    watchedSaved = true
                    onComplete(emptyList())
                },
                enabled = !watchedSaved,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (watchedSaved) "Lesson Completed" else "Mark Video Lesson Completed")
            }
        }
    }
}
