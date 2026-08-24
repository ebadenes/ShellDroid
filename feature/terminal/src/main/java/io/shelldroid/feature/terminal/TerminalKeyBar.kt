package io.shelldroid.feature.terminal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import org.connectbot.terminal.TerminalEmulator
import org.connectbot.terminal.VTermKey

/**
 * Compact single-row hacker keyboard bar (Moshi style).
 *
 * Main row: Ctrl  Esc  Tab  /  |  -  NAV  Paste  Copy  Snippets  advanced toggle  Keyboard
 * Optional rows: F1 .. F12 on one row, followed by Home, End, Pg↑, and Pg↓
 *
 * The advanced row is hidden by default and can be toggled without affecting
 * the main row. The NAV button opens a movable floating cross with arrows and
 * ENTER only. The panel remains open until its close button or NAV toggle is
 * pressed.
 * Each tap triggers haptic feedback (KEYBOARD_TAP).
 */
@Composable
fun TerminalKeyBar(
    emulator: TerminalEmulator,
    modifierManager: ShellDroidModifierManager,
    background: Color,
    foreground: Color,
    onRequestShowKeyboard: () -> Unit,
    onRequestSnippets: () -> Unit,
    onPaste: () -> Unit = {},
    onToggleComposer: () -> Unit = {},
    composerActive: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val hapticFeedback = LocalHapticFeedback.current
    val haptic: () -> Unit = {
        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    // Read directly from modifierManager (Compose-observable state via
    // mutableStateOf). When termlib calls clearTransients() after consuming
    // a keystroke, the button auto-unhighlights.
    val ctrlOn = modifierManager.ctrlActive
    var showAdvancedRow by remember { mutableStateOf(false) }
    var showNavPanel by remember { mutableStateOf(false) }
    var navPanelOffset by remember { mutableStateOf(IntOffset.Zero) }

    fun invokeKey(action: () -> Unit) {
        haptic()
        action()
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(background)
            .padding(horizontal = 3.dp, vertical = 3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        // ── Single row: essentials, navigation trigger, and utilities ──
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val w = Modifier.weight(1f)
            KeyBarButton("Ctrl", foreground, ctrlOn, w) {
                invokeKey { modifierManager.toggleCtrl() }
            }
            KeyBarButton("Esc", foreground, false, w) {
                invokeKey { emulator.dispatchKey(0, VTermKey.ESCAPE) }
            }
            KeyBarButton("Tab", foreground, false, w) {
                invokeKey { emulator.dispatchKey(0, VTermKey.TAB) }
            }
            KeyBarButton("/", foreground, false, w) {
                invokeKey { emulator.dispatchCharacter(0, '/'.code) }
            }
            KeyBarButton("|", foreground, false, w) {
                invokeKey { emulator.dispatchCharacter(0, '|'.code) }
            }
            KeyBarButton("-", foreground, false, w) {
                invokeKey { emulator.dispatchCharacter(0, '-'.code) }
            }
            Box(modifier = w) {
                KeyBarButton(
                    icon = Icons.Default.OpenWith,
                    contentDescription = "Navigation",
                    foreground = foreground,
                    active = showNavPanel,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    haptic()
                    showNavPanel = !showNavPanel
                }
                if (showNavPanel) {
                    Popup(
                        popupPositionProvider = NavPanelPositionProvider(navPanelOffset),
                        onDismissRequest = {},
                        properties = PopupProperties(
                            focusable = false,
                            dismissOnBackPress = false,
                            dismissOnClickOutside = false,
                        ),
                    ) {
                        Column(
                            modifier = Modifier
                                .width(222.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(background)
                                .padding(6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .pointerInput(Unit) {
                                        detectDragGestures { change, dragAmount ->
                                            change.consume()
                                            navPanelOffset += IntOffset(
                                                dragAmount.x.toInt(),
                                                dragAmount.y.toInt(),
                                            )
                                        }
                                    },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "NAVIGATION",
                                    color = foreground,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                KeyBarButton(
                                    icon = Icons.Default.Close,
                                    contentDescription = "Close navigation",
                                    foreground = foreground,
                                    active = false,
                                    modifier = Modifier.size(NAV_BUTTON_SIZE),
                                ) {
                                    haptic()
                                    showNavPanel = false
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(
                                    2.dp,
                                    Alignment.CenterHorizontally,
                                ),
                            ) {
                                KeyBarButton(
                                    icon = Icons.AutoMirrored.Filled.Backspace,
                                    contentDescription = "Backspace",
                                    foreground = foreground,
                                    active = false,
                                    modifier = Modifier.size(NAV_BUTTON_SIZE),
                                ) {
                                    invokeKey { emulator.dispatchKey(0, VTermKey.BACKSPACE) }
                                }
                                KeyBarButton(
                                    icon = Icons.Default.KeyboardArrowUp,
                                    contentDescription = "Move up",
                                    foreground = foreground,
                                    active = false,
                                    modifier = Modifier.size(NAV_BUTTON_SIZE),
                                ) {
                                    invokeKey { emulator.dispatchKey(0, VTermKey.UP) }
                                }
                                KeyBarButton(
                                    label = "^C",
                                    contentDescription = "Send Ctrl+C",
                                    foreground = foreground,
                                    active = false,
                                    modifier = Modifier.size(NAV_BUTTON_SIZE),
                                ) {
                                    // ETX (0x03) is the terminal byte for Ctrl+C.
                                    invokeKey { emulator.dispatchCharacter(0, 0x03) }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(
                                    2.dp,
                                    Alignment.CenterHorizontally,
                                ),
                            ) {
                                KeyBarButton(
                                    icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                    contentDescription = "Move left",
                                    foreground = foreground,
                                    active = false,
                                    modifier = Modifier.size(NAV_BUTTON_SIZE),
                                ) {
                                    invokeKey { emulator.dispatchKey(0, VTermKey.LEFT) }
                                }
                                KeyBarButton(
                                    icon = Icons.AutoMirrored.Filled.KeyboardReturn,
                                    contentDescription = "Enter",
                                    foreground = foreground,
                                    active = false,
                                    modifier = Modifier.size(NAV_BUTTON_SIZE),
                                ) {
                                    invokeKey { emulator.dispatchKey(0, VTermKey.ENTER) }
                                    showNavPanel = false
                                }
                                KeyBarButton(
                                    icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "Move right",
                                    foreground = foreground,
                                    active = false,
                                    modifier = Modifier.size(NAV_BUTTON_SIZE),
                                ) {
                                    invokeKey { emulator.dispatchKey(0, VTermKey.RIGHT) }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                KeyBarButton(
                                    icon = Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Move down",
                                    foreground = foreground,
                                    active = false,
                                    modifier = Modifier.size(NAV_BUTTON_SIZE),
                                ) {
                                    invokeKey { emulator.dispatchKey(0, VTermKey.DOWN) }
                                }
                            }
                        }
                    }
                }
            }
            KeyBarButton(
                icon = Icons.Default.ContentPaste,
                contentDescription = "Paste",
                foreground = foreground,
                active = false,
                modifier = w,
            ) { invokeKey { onPaste() } }
            KeyBarButton(
                icon = Icons.Default.Menu,
                contentDescription = "Snippets",
                foreground = foreground,
                active = false,
                modifier = w,
            ) { invokeKey { onRequestSnippets() } }
            KeyBarButton(
                label = "✎",
                contentDescription = "Toggle composer",
                foreground = foreground,
                active = composerActive,
                modifier = w,
            ) { invokeKey { onToggleComposer() } }
            KeyBarButton(
                icon = if (showAdvancedRow) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (showAdvancedRow) {
                    "Hide advanced keys"
                } else {
                    "Show advanced keys"
                },
                foreground = foreground,
                active = showAdvancedRow,
                modifier = w,
            ) {
                haptic()
                showAdvancedRow = !showAdvancedRow
            }
            KeyBarButton(
                icon = Icons.Default.Keyboard,
                contentDescription = "Show keyboard",
                foreground = foreground,
                active = false,
                modifier = w,
            ) {
                invokeKey { onRequestShowKeyboard() }
            }
        }
        if (showAdvancedRow) {
            val functionKeys = listOf(
                VTermKey.FUNCTION_1,
                VTermKey.FUNCTION_2,
                VTermKey.FUNCTION_3,
                VTermKey.FUNCTION_4,
                VTermKey.FUNCTION_5,
                VTermKey.FUNCTION_6,
                VTermKey.FUNCTION_7,
                VTermKey.FUNCTION_8,
                VTermKey.FUNCTION_9,
                VTermKey.FUNCTION_10,
                VTermKey.FUNCTION_11,
                VTermKey.FUNCTION_12,
            )
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                // F1-F12 intentionally share one row; this is the primary advanced layout.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    functionKeys.forEachIndexed { keyIndex, key ->
                        KeyBarButton(
                            label = "F${keyIndex + 1}",
                            foreground = foreground,
                            active = false,
                            modifier = Modifier.weight(1f),
                        ) {
                            invokeKey { emulator.dispatchKey(0, key) }
                        }
                    }
                }
                // Navigation keys stay in a compact second row below the function keys.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf(
                        "Home" to VTermKey.HOME,
                        "End" to VTermKey.END,
                        "Pg↑" to VTermKey.PAGEUP,
                        "Pg↓" to VTermKey.PAGEDOWN,
                    ).forEach { (label, key) ->
                        KeyBarButton(
                            label = label,
                            foreground = foreground,
                            active = false,
                            modifier = Modifier.weight(1f),
                        ) {
                            invokeKey { emulator.dispatchKey(0, key) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KeyBarButton(
    label: String? = null,
    foreground: Color,
    active: Boolean,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    contentDescription: String? = null,
    onClick: () -> Unit,
) {
    val bg = if (active) foreground.copy(alpha = 0.25f) else foreground.copy(alpha = 0.08f)
    val fg = if (active) foreground else foreground.copy(alpha = 0.85f)
    Box(
        modifier = modifier
            .heightIn(min = 26.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(bg)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = fg,
                modifier = Modifier.size(16.dp),
            )
        } else {
            Text(
                text = label.orEmpty(),
                color = fg,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

private val NAV_BUTTON_SIZE = 42.dp

private class NavPanelPositionProvider(
    private val dragOffset: IntOffset,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val centeredX = anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2
        val aboveAnchorY = anchorBounds.top - popupContentSize.height - 8
        val belowAnchorY = anchorBounds.bottom + 8
        val preferredY = if (aboveAnchorY >= 0) aboveAnchorY else belowAnchorY
        val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
        val maxY = (windowSize.height - popupContentSize.height).coerceAtLeast(0)

        return IntOffset(
            x = (centeredX + dragOffset.x).coerceIn(0, maxX),
            y = (preferredY + dragOffset.y).coerceIn(0, maxY),
        )
    }
}
