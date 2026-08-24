package io.shelldroid.feature.terminal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.shelldroid.core.ui.R as UiR

/**
 * Multiline composer bar above the hacker keyboard.
 *
 * The bar holds a text field, an attachment button, a share button for
 * the current attachments, and a send action. The bar owns its own
 * [FocusRequester] and never requests focus on appear — focus moves to
 * the composer text field only on explicit tap.
 */
@Composable
internal fun TerminalComposerBar(
    state: ComposerState,
    onText: (String) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = state.draft,
                onValueChange = onText,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 40.dp, max = 120.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .focusRequester(focusRequester)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = LocalContentColor.current,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                decorationBox = { innerTextField ->
                    Box {
                        if (state.draft.isEmpty()) {
                            Text(
                                text = stringResource(UiR.string.composer_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = LocalContentColor.current.copy(alpha = 0.5f),
                            )
                        }
                        innerTextField()
                    }
                },
            )

            IconButton(
                onClick = onSubmit,
                enabled = state.canSubmit,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = stringResource(UiR.string.composer_action_send),
                )
            }
        }
    }
}

@Composable
private fun AttachmentChip(
    attachment: ComposerAttachment,
    onRemove: () -> Unit,
) {
    val baseColor = LocalContentColor.current

    Row(
        modifier = Modifier
            .heightIn(min = 26.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(baseColor.copy(alpha = 0.12f))
            .padding(start = 8.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = attachment.displayName,
            modifier = Modifier.widthIn(max = 140.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = baseColor,
            fontSize = 11.sp,
            style = MaterialTheme.typography.labelSmall,
        )
        IconButton(
            onClick = onRemove,
            modifier = Modifier.size(20.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = stringResource(
                    UiR.string.composer_remove_attachment,
                    attachment.displayName,
                ),
                modifier = Modifier.size(14.dp),
                tint = baseColor,
            )
        }
    }
}
