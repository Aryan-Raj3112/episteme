package com.aryan.reader.shared.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aryan.reader.shared.HighlightStyle
import com.aryan.reader.shared.ReaderExternalLookupAction
import com.aryan.reader.shared.readerExternalLookupActionsAvailable
import com.aryan.reader.shared.currentTimestamp
import com.aryan.reader.shared.generated.resources.Res
import com.aryan.reader.shared.generated.resources.copy
import com.aryan.reader.shared.generated.resources.font_background
import com.aryan.reader.shared.generated.resources.format_underlined
import com.aryan.reader.shared.generated.resources.format_underlined_squiggle
import com.aryan.reader.shared.generated.resources.strikethrough
import com.aryan.reader.shared.generated.resources.translate
import com.aryan.reader.shared.pdf.DEFAULT_SHARED_PDF_COMMENT_AUTHOR
import com.aryan.reader.shared.pdf.SharedPdfAndroidHighlightColors
import com.aryan.reader.shared.pdf.SharedPdfAnnotation
import com.aryan.reader.shared.pdf.SharedPdfAnnotationComment
import com.aryan.reader.shared.pdf.pdfCommentChildren
import com.aryan.reader.shared.pdf.visiblePdfAnnotationComments
import com.aryan.reader.shared.pdf.withoutPdfCommentThread
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

private enum class SharedMobilePdfAnnotationSection { NOTE, COMMENTS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SharedMobilePdfAnnotationBottomSheet(
    annotation: SharedPdfAnnotation,
    onUpdate: (SharedPdfAnnotation) -> Unit,
    onDelete: () -> Unit,
    onReadAloud: () -> Unit,
    onClipboardError: ((String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var noteText by remember(annotation.id) { mutableStateOf(annotation.note.orEmpty()) }
    var comments by remember(annotation.id) { mutableStateOf(annotation.comments) }
    var section by remember(annotation.id) { mutableStateOf(SharedMobilePdfAnnotationSection.NOTE) }
    var commentText by remember(annotation.id) { mutableStateOf("") }
    var commentAuthor by remember(annotation.id) { mutableStateOf(DEFAULT_SHARED_PDF_COMMENT_AUTHOR) }
    var replyTargetId by remember(annotation.id) { mutableStateOf<String?>(null) }
    var editingCommentId by remember(annotation.id) { mutableStateOf<String?>(null) }
    val copiedTextLabel = readerString("clip_label_copied_text", "Copied Text")
    val clipboardErrorMessage = readerString("error_copy_to_clipboard", "Could not copy to clipboard")

    fun updateComments(next: List<SharedPdfAnnotationComment>) {
        comments = next
        onUpdate(annotation.copy(note = noteText.trim().ifBlank { null }, comments = next))
    }

    // Draft autosave, same contract as the EPUB sheet: `onUpdate` is "persist", the sheet reports
    // the note through it long before Done and flushes on every dismissal path, so a swipe-down or
    // a back press no longer takes the note with it.
    val scope = rememberCoroutineScope()
    val commitNote by rememberUpdatedState<(String) -> Unit> { text ->
        onUpdate(annotation.copy(note = text.trim().ifBlank { null }, comments = comments))
    }
    val autosave = remember(annotation.id) {
        SharedReaderNoteAutosave(
            scope = scope,
            initialText = annotation.note.orEmpty(),
            commit = { commitNote(it) }
        )
    }
    val dismissWithFlush: () -> Unit = {
        autosave.flush(noteText)
        onDismiss()
    }
    // Delete/Done are the only part of the editor that steps aside while the keyboard is up; the
    // styling rows, the snippet, the tools and the note field keep the resting layout (see
    // `sharedMobileAnnotationSheetLayout`). Nothing depends on the row: the note is committed as it
    // is typed and on dismissal, and it returns when the keyboard closes.
    val isImeVisible = sharedMobileAnnotationSheetImeVisible()
    val annotationLayout = sharedMobileAnnotationSheetLayout(isImeVisible)

    ModalBottomSheet(
        onDismissRequest = dismissWithFlush,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        // Same defect as the EPUB editor: the sheet lives in a dialog window that does not resize
        // for the keyboard, so the IME inset must be exposed explicitly or the note field stays
        // hidden behind it. See `sharedMobileAnnotationSheetInsets`.
        contentWindowInsets = { sharedMobileAnnotationSheetInsets() }
    ) {
        Column(Modifier.fillMaxWidth().imePadding()) {
            // Scrollable body, pinned actions: with the keyboard up the note field scrolls into view
            // instead of pushing Done/Delete off the sheet (see the EPUB sheet for the full story).
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp).padding(bottom = 16.dp)
            ) {
                SharedMobilePdfHighlightStyleRow(annotation.highlightStyle) { style ->
                    onUpdate(annotation.copy(highlightStyle = style, note = noteText.ifBlank { null }, comments = comments))
                }
                SharedMobilePdfHighlightColorRow(annotation.colorArgb) { color ->
                    onUpdate(annotation.copy(colorArgb = color, note = noteText.ifBlank { null }, comments = comments))
                }
                val displayColor = Color(annotation.colorArgb)
                Surface(
                    color = displayColor.copy(alpha = 0.1f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, displayColor.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(Modifier.heightIn(min = 64.dp)) {
                        Box(Modifier.width(6.dp).fillMaxHeight().background(displayColor))
                        Text(
                            text = "\"${
                                annotation.text.ifBlank {
                                    readerString("msg_highlighted_section_default", "Highlighted section")
                                }
                            }\"",
                            style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SharedMobilePdfAnnotationTool(icon = Res.drawable.copy, label = readerString("action_copy", "Copy")) {
                        val result = writeSharedClipboard(copiedTextLabel, annotation.text)
                        if (!result.success) onClipboardError?.invoke(clipboardErrorMessage)
                    }
                    SharedMobilePdfAnnotationTool(imageVector = Icons.AutoMirrored.Filled.VolumeUp, label = readerString("action_read_aloud", "Read aloud"), onClick = onReadAloud)
                    if (readerExternalLookupActionsAvailable(annotation.text.length)) {
                        SharedMobilePdfAnnotationTool(imageVector = Icons.Default.Book, label = readerString("label_dict", "Dict")) {
                            openSharedMobileEpubLookup(ReaderExternalLookupAction.DICTIONARY, annotation.text)
                        }
                        SharedMobilePdfAnnotationTool(icon = Res.drawable.translate, label = readerString("action_translate", "Translate")) {
                            openSharedMobileEpubLookup(ReaderExternalLookupAction.TRANSLATE, annotation.text)
                        }
                        SharedMobilePdfAnnotationTool(imageVector = Icons.Default.Search, label = readerString("action_search", "Search")) {
                            openSharedMobileEpubLookup(ReaderExternalLookupAction.SEARCH, annotation.text)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                SharedMobilePdfAnnotationTabs(section, comments.count { it.contents.isNotBlank() }) { section = it }
                Spacer(Modifier.height(12.dp))
                if (section == SharedMobilePdfAnnotationSection.COMMENTS) {
                    SharedMobilePdfCommentsEditor(
                        comments = comments,
                        commentText = commentText,
                        commentAuthor = commentAuthor,
                        replyTargetId = replyTargetId,
                        editingCommentId = editingCommentId,
                        onTextChange = { commentText = it },
                        onAuthorChange = { commentAuthor = it },
                        onReply = { replyTargetId = it.id; editingCommentId = null; commentText = "" },
                        onEdit = { editingCommentId = it.id; replyTargetId = null; commentText = it.contents; commentAuthor = it.author.ifBlank { DEFAULT_SHARED_PDF_COMMENT_AUTHOR } },
                        onCancel = { replyTargetId = null; editingCommentId = null; commentText = "" },
                        onDelete = { target -> updateComments(comments.withoutPdfCommentThread(target.id)) },
                        onSubmit = {
                            val contents = commentText.trim()
                            if (contents.isNotBlank()) {
                                val author = commentAuthor.trim().ifBlank { DEFAULT_SHARED_PDF_COMMENT_AUTHOR }
                                val now = currentTimestamp()
                                val next = if (editingCommentId != null) {
                                    comments.map { if (it.id == editingCommentId) it.copy(author = author, contents = contents, modifiedAt = now) else it }
                                } else {
                                    comments + SharedPdfAnnotationComment(
                                        id = "pdf_comment_${now}_${comments.size}", parentId = replyTargetId,
                                        author = author, contents = contents, createdAt = now, modifiedAt = now
                                    )
                                }
                                updateComments(next)
                                commentText = ""; replyTargetId = null; editingCommentId = null
                            }
                        }
                    )
                }
            }

            // Pinned below the scrolling header, exactly like the EPUB sheet: the keyboard may shrink
            // the sheet, but it can neither scroll the note field out of the editor nor grow it over
            // the styling rows above it.
            if (section == SharedMobilePdfAnnotationSection.NOTE) {
                OutlinedTextField(
                    value = noteText,
                    onValueChange = {
                        noteText = it
                        autosave.onTextChanged(it)
                    },
                    // Android labels the note field `label_note` ("Note"), not the menu action.
                    placeholder = { Text(readerString("label_note", "Note")) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .padding(bottom = 16.dp)
                        .heightIn(min = 100.dp),
                    maxLines = annotationLayout.noteFieldMaxLines,
                    shape = RoundedCornerShape(12.dp)
                )
            }

            if (annotationLayout.bottomActionsVisible) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Button(
                        onClick = {
                            // Drop the draft first: a pending commit would write the note back onto the
                            // annotation this button just deleted.
                            autosave.discard()
                            onDelete()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        )
                    ) {
                        Icon(Icons.Default.Delete, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Delete")
                    }
                    Button(onClick = dismissWithFlush) { Text("Done") }
                }
            }
        }
    }
}

@Composable
private fun SharedMobilePdfHighlightStyleRow(selected: HighlightStyle, onSelect: (HighlightStyle) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        HighlightStyle.entries.forEach { style ->
            val resource = when (style) {
                HighlightStyle.BACKGROUND -> Res.drawable.font_background
                HighlightStyle.UNDERLINE -> Res.drawable.format_underlined
                HighlightStyle.WAVY_UNDERLINE -> Res.drawable.format_underlined_squiggle
                HighlightStyle.STRIKETHROUGH -> Res.drawable.strikethrough
            }
            Surface(
                color = if (style == selected) MaterialTheme.colorScheme.primary.copy(alpha = .16f) else Color.Transparent,
                contentColor = if (style == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, if (style == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.size(width = 38.dp, height = 30.dp).clickable { onSelect(style) }
            ) { Box(contentAlignment = Alignment.Center) { Icon(painterResource(resource), style.id, Modifier.size(18.dp)) } }
        }
    }
}

@Composable
private fun SharedMobilePdfHighlightColorRow(selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SharedPdfAndroidHighlightColors.palette.forEach { color ->
            Box(
                Modifier.size(30.dp).clip(CircleShape).background(Color(color))
                    .then(if (color == selected) Modifier.padding(3.dp).clip(CircleShape).background(Color(color)) else Modifier)
                    .clickable { onSelect(color) }
            )
        }
    }
}

@Composable
private fun SharedMobilePdfAnnotationTabs(selected: SharedMobilePdfAnnotationSection, count: Int, onSelect: (SharedMobilePdfAnnotationSection) -> Unit) {
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.onSurface.copy(alpha = .06f), RoundedCornerShape(8.dp)).padding(4.dp)) {
        listOf(
            SharedMobilePdfAnnotationSection.NOTE to readerString("label_note", "Note"),
            SharedMobilePdfAnnotationSection.COMMENTS to "${readerString("label_comments", "Comments")} ($count)"
        ).forEach { (section, label) ->
            Box(
                Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(6.dp))
                    .background(if (selected == section) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .clickable { onSelect(section) },
                contentAlignment = Alignment.Center
            ) { Text(label, style = MaterialTheme.typography.labelLarge, color = if (selected == section) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) }
        }
    }
}

@Composable
private fun SharedMobilePdfCommentsEditor(
    comments: List<SharedPdfAnnotationComment>, commentText: String, commentAuthor: String,
    replyTargetId: String?, editingCommentId: String?, onTextChange: (String) -> Unit,
    onAuthorChange: (String) -> Unit, onReply: (SharedPdfAnnotationComment) -> Unit,
    onEdit: (SharedPdfAnnotationComment) -> Unit, onCancel: () -> Unit,
    onDelete: (SharedPdfAnnotationComment) -> Unit, onSubmit: () -> Unit
) {
    val visible = comments.visiblePdfAnnotationComments()
    Column {
        Column(Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
            SharedMobilePdfCommentThread(visible, null, 0, emptySet(), onReply, onEdit, onDelete)
        }
        if (replyTargetId != null || editingCommentId != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (editingCommentId != null) {
                        readerString("label_editing_comment", "Editing comment")
                    } else {
                        // Android names the commenter being replied to ("Replying to %1$s").
                        comments.firstOrNull { it.id == replyTargetId }?.author?.takeIf { it.isNotBlank() }
                            ?.let { readerString("label_replying_to", "Replying to %1\$s", it) }
                            ?: readerString("action_reply", "Reply")
                    },
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onCancel) { Text(readerString("action_cancel", "Cancel")) }
            }
        }
        OutlinedTextField(commentAuthor, onAuthorChange, label = { Text(readerString("author", "Author")) }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp))
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(commentText, onTextChange, placeholder = { Text(readerString("placeholder_add_comment", "Add a comment…")) }, modifier = Modifier.fillMaxWidth().heightIn(min = 88.dp), maxLines = 4, shape = RoundedCornerShape(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onSubmit, enabled = commentText.isNotBlank()) {
                Text(
                    if (editingCommentId != null) {
                        readerString("action_save_comment", "Save Comment")
                    } else {
                        readerString("action_add_comment", "Add Comment")
                    }
                )
            }
        }
    }
}

@Composable
private fun SharedMobilePdfCommentThread(
    comments: List<SharedPdfAnnotationComment>, parentId: String?, depth: Int, visited: Set<String>,
    onReply: (SharedPdfAnnotationComment) -> Unit, onEdit: (SharedPdfAnnotationComment) -> Unit,
    onDelete: (SharedPdfAnnotationComment) -> Unit
) {
    comments.pdfCommentChildren(parentId).forEach { comment ->
        if (comment.id !in visited) {
            Row(Modifier.fillMaxWidth().padding(start = (depth * 16).dp, top = 6.dp, bottom = 6.dp)) {
                if (depth > 0) { Box(Modifier.width(2.dp).height(60.dp).background(MaterialTheme.colorScheme.outlineVariant)); Spacer(Modifier.width(12.dp)) }
                Column(Modifier.weight(1f)) {
                    Text(comment.author.ifBlank { DEFAULT_SHARED_PDF_COMMENT_AUTHOR }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    Text(comment.contents, style = MaterialTheme.typography.bodyMedium)
                    Row { TextButton({ onReply(comment) }) { Text("Reply") }; TextButton({ onEdit(comment) }) { Text("Edit") }; TextButton({ onDelete(comment) }) { Text("Delete", color = MaterialTheme.colorScheme.error) } }
                }
            }
            SharedMobilePdfCommentThread(comments, comment.id, depth + 1, visited + comment.id, onReply, onEdit, onDelete)
        }
    }
}

@Composable
private fun SharedMobilePdfAnnotationTool(icon: DrawableResource? = null, imageVector: androidx.compose.ui.graphics.vector.ImageVector? = null, label: String, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (icon != null) Icon(painterResource(icon), label, Modifier.size(22.dp)) else if (imageVector != null) Icon(imageVector, label, Modifier.size(22.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}
