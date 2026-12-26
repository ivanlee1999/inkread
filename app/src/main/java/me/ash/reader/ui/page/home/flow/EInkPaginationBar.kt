package me.ash.reader.ui.page.home.flow

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.ash.reader.R

@Composable
@OptIn(ExperimentalLayoutApi::class)
fun EInkPaginationBar(
    currentPage: Int,
    totalPages: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    totalArticles: Int? = null,
    lastSyncTime: Long? = null,
    canDecreaseFontSize: Boolean = false,
    canIncreaseFontSize: Boolean = false,
    onDecreaseFontSize: () -> Unit = {},
    onIncreaseFontSize: () -> Unit = {},
    onPrevArticle: (() -> Unit)? = null,
    onNextArticle: (() -> Unit)? = null,
    progress: Int? = null,
    currentArticleIndex: Int? = null,
    totalArticleCount: Int? = null,
    onBack: (() -> Unit)? = null,
    onFormattingClick: (() -> Unit)? = null,
    onSaveArticle: (() -> Unit)? = null,
    onContentSource: (() -> Unit)? = null,
    onLibraryActions: (() -> Unit)? = null,
    onSelectText: (() -> Unit)? = null,
    onAnnotationsClick: (() -> Unit)? = null,
    annotationStatus: String? = null,
    onUndoAutoHighlight: (() -> Unit)? = null,
) {
    // Solid gray rather than translucent ink, so disabled actions survive dithering.
    fun tone(enabled: Boolean) = if (enabled) Color.Black else Color(0xFF858585)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.White)
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // The reader retains its progress line as the top edge with controls open.
        if (progress == null) Divider(color = Color.Black, thickness = 1.dp)
        val hasPages = totalPages > 1
        val hasArticlePosition = currentArticleIndex != null && totalArticleCount != null
        Row(
            modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (hasPages) IconButton(onClick = onPrev, enabled = currentPage > 1, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.previous_page), tint = tone(currentPage > 1))
            }
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                if (hasPages || (!hasArticlePosition && totalArticles == null)) Text(
                    text = when {
                        progress == null -> "$currentPage / $totalPages"
                        !hasPages -> "$progress%"
                        else -> "$currentPage / $totalPages ($progress%)"
                    },
                    fontSize = 16.sp,
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.Black,
                )
                if (totalArticles != null) {
                    Text(stringResource(R.string.articles_count, totalArticles), fontSize = 13.sp, color = Color.Black)
                } else if (currentArticleIndex != null && totalArticleCount != null) {
                    Text(stringResource(R.string.reader_article_position, currentArticleIndex, totalArticleCount),
                        fontSize = if (hasPages) 13.sp else 16.sp, color = Color.Black)
                }
            }
            if (hasPages) IconButton(onClick = onNext, enabled = currentPage < totalPages, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, stringResource(R.string.next_page), tint = tone(currentPage < totalPages))
            }
        }
        if (onContentSource != null || onBack != null || onPrevArticle != null || onNextArticle != null || canDecreaseFontSize || canIncreaseFontSize || onFormattingClick != null || onSaveArticle != null || onLibraryActions != null || onSelectText != null || onAnnotationsClick != null) {
            // Keep the two ends stable when moving between stories. A standalone
            // saved article has no neighbours, so reserve neither button there.
            val hasNeighbours = onPrevArticle != null || onNextArticle != null
            val previousArticle = stringResource(R.string.reader_previous_article)
            val nextArticle = stringResource(R.string.next_article)
            val smallerText = stringResource(R.string.reader_smaller_text)
            val largerText = stringResource(R.string.reader_larger_text)
            val readingFormat = stringResource(R.string.reader_formatting_title)
            // Keep all 48dp targets intact in narrow split-screen windows.
            // Only this on-demand action row grows; reading space is never
            // reserved when controls are hidden.
            Divider(color = Color(0xFF888888), thickness = 1.dp)
            FlowRow(
                modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth().testTag("reader_secondary_controls"),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                if (onBack != null) {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), tint = Color.Black)
                    }
                }
                if (hasNeighbours) IconButton(onClick = { onPrevArticle?.invoke() },
                    enabled = onPrevArticle != null, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.SkipPrevious, previousArticle, tint = tone(onPrevArticle != null))
                }
                IconButton(onClick = onDecreaseFontSize, enabled = canDecreaseFontSize, modifier = Modifier.size(48.dp)) {
                    Text("A↓", color = tone(canDecreaseFontSize), fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { contentDescription = smallerText })
                }
                IconButton(onClick = onIncreaseFontSize, enabled = canIncreaseFontSize, modifier = Modifier.size(48.dp)) {
                    Text("A↑", color = tone(canIncreaseFontSize), fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { contentDescription = largerText })
                }
                if (onFormattingClick != null) {
                    Box(
                        modifier = Modifier.widthIn(min = 48.dp).heightIn(min = 48.dp)
                            .testTag("reader_formatting_open")
                            .semantics { contentDescription = readingFormat }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                                onClick = onFormattingClick,
                            ),
                        contentAlignment = Alignment.Center,
                    ) { Text("Aa", color = Color.Black, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.border(1.dp, Color.Black).padding(horizontal = 5.dp, vertical = 2.dp)) }
                }
                val save = onSaveArticle ?: onLibraryActions
                if (save != null) {
                    val library = onSaveArticle == null
                    val saveLabel = stringResource(if (library) R.string.reader_library_actions else R.string.reader_save_to_library)
                    Box(
                        Modifier.widthIn(min = 56.dp).heightIn(min = 48.dp)
                            .testTag(if (library) "reader_library_actions" else "reader_save_article")
                            .semantics { contentDescription = saveLabel }
                            .clickable(interactionSource = remember { MutableInteractionSource() },
                                indication = null, role = Role.Button, onClick = save),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(stringResource(if (library) R.string.saved_stories else R.string.reader_save_story),
                            color = Color.Black, fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 4.dp))
                    }
                }
                if (onContentSource != null || onSelectText != null || onAnnotationsClick != null) {
                    ReaderMoreActions(onContentSource, onSelectText, onAnnotationsClick)
                }
                if (hasNeighbours) IconButton(onClick = { onNextArticle?.invoke() },
                    enabled = onNextArticle != null, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.SkipNext, nextArticle, tint = tone(onNextArticle != null))
                }
            }
        }
        if (annotationStatus != null) Text(annotationStatus,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).testTag("reader_annotation_status"),
            color = Color.Black, style = MaterialTheme.typography.bodySmall)
        if (onUndoAutoHighlight != null) Text(stringResource(R.string.reader_undo_highlight),
            modifier = Modifier.fillMaxWidth().clickable(interactionSource = remember { MutableInteractionSource() },
                indication = null, role = Role.Button, onClick = onUndoAutoHighlight)
                .padding(horizontal = 12.dp, vertical = 14.dp).testTag("reader_annotation_undo"),
            color = Color.Black)
        if (lastSyncTime != null && lastSyncTime > 0L) {
            val elapsed = (System.currentTimeMillis() - lastSyncTime) / 1000
            val timeText = when {
                elapsed < 60 -> stringResource(R.string.last_sync_just_now)
                elapsed < 3600 -> stringResource(R.string.last_sync_min_ago, elapsed / 60)
                elapsed < 86400 -> stringResource(R.string.last_sync_hours_ago, elapsed / 3600)
                else -> stringResource(R.string.last_sync_days_ago, elapsed / 86400)
            }
            Text(
                text = stringResource(R.string.last_sync_prefix, timeText),
                fontSize = 13.sp,
                color = Color.DarkGray,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
    }
}

/** A static dialog leaves the measured page and the current reading position alone. */
@Composable
private fun ReaderMoreActions(onSource: (() -> Unit)?, onSelect: (() -> Unit)?, onNotes: (() -> Unit)?) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }, modifier = Modifier.size(48.dp).testTag("reader_more")) {
        Icon(Icons.Rounded.MoreHoriz, stringResource(R.string.more), tint = Color.Black)
    }
    if (!open) return
    Dialog(onDismissRequest = { open = false }) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setWindowAnimations(0) }
        Column(Modifier.widthIn(max = 360.dp).fillMaxWidth().background(Color.White)
            .border(1.dp, Color.Black).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            @Composable
            fun item(label: Int, tag: String, action: (() -> Unit)?) {
                if (action == null) return
                Box(Modifier.fillMaxWidth().heightIn(min = 54.dp).testTag(tag)
                    .clickable(interactionSource = remember { MutableInteractionSource() },
                        indication = null, role = Role.Button) {
                        open = false
                        action()
                    }.padding(vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
                    Text(stringResource(label), color = Color.Black, fontSize = 17.sp)
                }
            }
            item(R.string.reader_choose_text, "reader_select_text", onSelect)
            item(R.string.reader_show_annotations, "reader_annotations_open", onNotes)
            item(R.string.reader_choose_source, "reader_content_source", onSource)
            Divider(color = Color.Black)
            item(R.string.close, "reader_more_close") {}
        }
    }
}
