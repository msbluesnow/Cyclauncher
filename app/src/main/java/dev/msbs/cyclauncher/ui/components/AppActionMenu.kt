package dev.msbs.cyclauncher.ui.components

import dev.msbs.cyclauncher.HandSide
import dev.msbs.cyclauncher.model.AppInfo
import dev.msbs.cyclauncher.model.AppShortcut
import dev.msbs.cyclauncher.model.Tag
import dev.msbs.cyclauncher.ui.theme.AccentColor
import dev.msbs.cyclauncher.ui.theme.LocalAnimationsEnabled
import dev.msbs.cyclauncher.ui.theme.PopupTheme
import dev.msbs.cyclauncher.ui.theme.PrimaryTextColor

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import dev.msbs.cyclauncher.R

/**
 * Context action menu for an application item (contextual shortcuts, favorites, tags, rename, info, uninstall)
 * or a pinned app shortcut (favorites, tags, rename, open parent app, app info, unpin — never uninstall).
 */
@Composable
fun AppActionMenu(
    app: AppInfo,
    isFavorite: Boolean,
    offset: Offset,
    onDismiss: () -> Unit,
    onToggleFavorite: () -> Unit,
    onUninstall: () -> Unit,
    onInfo: () -> Unit,
    onRename: () -> Unit,
    onTagsClick: () -> Unit,
    contextualShortcuts: List<AppShortcut> = emptyList(),
    pinnedShortcutKeys: Set<String> = emptySet(),
    onShortcutClick: (AppShortcut) -> Unit = {},
    onTogglePinShortcut: (AppShortcut) -> Unit = {},
    onOpenParentApp: () -> Unit = {},
    onUnpinShortcut: () -> Unit = {},
    handSide: HandSide = HandSide.RIGHT,
    accentColor: AccentColor = AccentColor.SKY,
    popupTheme: PopupTheme = PopupTheme.DARK,
    isCompact: Boolean = false
) {
    val menuWidth = if (isCompact) {
        if (app.isPinnedShortcut) 268.dp else 248.dp
    } else {
        252.dp
    }
    val showContextualShortcuts = !app.isPinnedShortcut && contextualShortcuts.isNotEmpty()
    val hasParentSubtitle = app.isPinnedShortcut && !app.parentAppLabel.isNullOrBlank()
    val menuHeight = if (isCompact) {
        if (app.isPinnedShortcut) {
            (104 + (if (hasParentSubtitle) 16 else 0)).dp
        } else {
            (104 + (if (showContextualShortcuts) contextualShortcuts.size * 36 + 7 else 0)).dp
        }
    } else if (app.isPinnedShortcut) {
        (61 + (if (hasParentSubtitle) 16 else 0) + 6 * 48).dp
    } else {
        (61 + (if (showContextualShortcuts) contextualShortcuts.size * 44 + 9 else 0) + 5 * 48).dp
    }
    val popupOffset = rememberClampedPopupOffset(
        offset = offset,
        menuWidth = menuWidth,
        menuHeight = menuHeight
    )

    var compactActionHint by remember(app.componentKey, isCompact) { mutableStateOf<String?>(null) }
    LaunchedEffect(compactActionHint) {
        if (compactActionHint != null) {
            kotlinx.coroutines.delay(1800L)
            compactActionHint = null
        }
    }

    Popup(
        offset = popupOffset,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        Box(
            modifier = Modifier
                .width(menuWidth)
                .clip(RoundedCornerShape(16.dp))
                .background(popupTheme.backgroundColor)
                .border(1.dp, popupTheme.borderColor, RoundedCornerShape(16.dp))
                .padding(vertical = if (isCompact) 6.dp else 8.dp)
        ) {
            Column {
                val iconPainter = rememberAppIconPainter(app.iconKey, 20, includeShortcutBadge = false)
                val headerIconSize = if (isCompact) 18.dp else 20.dp
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (handSide == HandSide.LEFT) Arrangement.Start else Arrangement.End,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = if (isCompact) 12.dp else 16.dp,
                            vertical = if (isCompact) 5.dp else 8.dp
                        )
                ) {
                    if (handSide == HandSide.LEFT) {
                        Image(
                            painter = iconPainter,
                            contentDescription = null,
                            modifier = Modifier
                                .size(headerIconSize)
                                .graphicsLayer { if (!app.isEnabled) alpha = 0.48f }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Column(
                        horizontalAlignment = if (handSide == HandSide.LEFT) Alignment.Start else Alignment.End,
                        modifier = Modifier.weight(1f)
                    ) {
                        val activeHint = if (isCompact) compactActionHint else null
                        Text(
                            text = activeHint ?: app.label,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (activeHint != null) accentColor.color else popupTheme.contentColor,
                            fontWeight = FontWeight.Bold,
                            textAlign = if (handSide == HandSide.LEFT) TextAlign.Start else TextAlign.End,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (hasParentSubtitle) {
                            Text(
                                text = app.parentAppLabel.orEmpty(),
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                color = popupTheme.secondaryContentColor,
                                textAlign = if (handSide == HandSide.LEFT) TextAlign.Start else TextAlign.End,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    if (handSide == HandSide.RIGHT) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Image(
                            painter = iconPainter,
                            contentDescription = null,
                            modifier = Modifier
                                .size(headerIconSize)
                                .graphicsLayer { if (!app.isEnabled) alpha = 0.48f }
                        )
                    }
                }

                HorizontalDivider(
                    color = popupTheme.dividerColor,
                    modifier = Modifier.padding(
                        horizontal = if (isCompact) 10.dp else 12.dp,
                        vertical = if (isCompact) 3.dp else 4.dp
                    )
                )

                if (showContextualShortcuts) {
                    for (shortcut in contextualShortcuts) {
                        ContextualShortcutRow(
                            shortcut = shortcut,
                            isPinned = shortcut.shortcutKey in pinnedShortcutKeys,
                            handSide = handSide,
                            accentColor = accentColor,
                            popupTheme = popupTheme,
                            isCompact = isCompact,
                            onClick = {
                                onShortcutClick(shortcut)
                                onDismiss()
                            },
                            onTogglePin = {
                                onTogglePinShortcut(shortcut)
                            }
                        )
                    }

                    HorizontalDivider(
                        color = popupTheme.dividerColor,
                        modifier = Modifier.padding(
                            horizontal = if (isCompact) 10.dp else 12.dp,
                            vertical = if (isCompact) 3.dp else 4.dp
                        )
                    )
                }

                if (isCompact) {
                    val favoriteLabel = if (isFavorite) {
                        stringResource(R.string.action_menu_remove_favorite)
                    } else {
                        stringResource(R.string.action_menu_add_favorite)
                    }
                    val tagsLabel = stringResource(R.string.action_menu_manage_tags)
                    val renameLabel = stringResource(R.string.action_menu_rename)
                    val infoLabel = stringResource(R.string.action_menu_info)
                    val openParentLabel = stringResource(R.string.action_menu_open_parent_app)
                    val unpinLabel = stringResource(R.string.action_menu_unpin_shortcut)
                    val uninstallLabel = stringResource(R.string.action_menu_uninstall)

                    val compactActions = buildList {
                        add(
                            CompactMenuAction(
                                icon = if (isFavorite) Icons.Outlined.Star else Icons.Outlined.StarOutline,
                                label = favoriteLabel,
                                isHighlighted = isFavorite,
                                onClick = {
                                    onToggleFavorite()
                                    onDismiss()
                                }
                            )
                        )
                        add(
                            CompactMenuAction(
                                icon = Icons.AutoMirrored.Outlined.Label,
                                label = tagsLabel,
                                onClick = {
                                    onTagsClick()
                                    onDismiss()
                                }
                            )
                        )
                        add(
                            CompactMenuAction(
                                icon = Icons.Outlined.Edit,
                                label = renameLabel,
                                onClick = {
                                    onRename()
                                    onDismiss()
                                }
                            )
                        )
                        if (app.isPinnedShortcut) {
                            add(
                                CompactMenuAction(
                                    icon = Icons.AutoMirrored.Outlined.OpenInNew,
                                    label = openParentLabel,
                                    onClick = {
                                        onOpenParentApp()
                                        onDismiss()
                                    }
                                )
                            )
                            add(
                                CompactMenuAction(
                                    icon = Icons.Outlined.Info,
                                    label = infoLabel,
                                    onClick = {
                                        onInfo()
                                        onDismiss()
                                    }
                                )
                            )
                            add(
                                CompactMenuAction(
                                    icon = Icons.Outlined.PushPin,
                                    label = unpinLabel,
                                    isDestructive = true,
                                    onClick = {
                                        onUnpinShortcut()
                                        onDismiss()
                                    }
                                )
                            )
                        } else {
                            add(
                                CompactMenuAction(
                                    icon = Icons.Outlined.Info,
                                    label = infoLabel,
                                    onClick = {
                                        onInfo()
                                        onDismiss()
                                    }
                                )
                            )
                            add(
                                CompactMenuAction(
                                    icon = Icons.Outlined.Delete,
                                    label = uninstallLabel,
                                    isDestructive = true,
                                    onClick = {
                                        onUninstall()
                                        onDismiss()
                                    }
                                )
                            )
                        }
                    }

                    CompactActionIconBar(
                        actions = compactActions,
                        handSide = handSide,
                        accentColor = accentColor,
                        popupTheme = popupTheme,
                        onHint = { hint -> compactActionHint = hint }
                    )
                } else {
                    MenuItem(
                        text = if (isFavorite) stringResource(R.string.action_menu_remove_favorite) else stringResource(R.string.action_menu_add_favorite),
                        icon = if (isFavorite) Icons.Outlined.Star else Icons.Outlined.StarOutline,
                        accentColor = accentColor,
                        popupTheme = popupTheme,
                        handSide = handSide,
                        onClick = {
                            onToggleFavorite()
                            onDismiss()
                        }
                    )

                    MenuItem(
                        text = stringResource(R.string.action_menu_manage_tags),
                        icon = Icons.AutoMirrored.Outlined.Label,
                        accentColor = accentColor,
                        popupTheme = popupTheme,
                        handSide = handSide,
                        onClick = {
                            onTagsClick()
                            onDismiss()
                        }
                    )

                    MenuItem(
                        text = stringResource(R.string.action_menu_rename),
                        icon = Icons.Outlined.Edit,
                        accentColor = accentColor,
                        popupTheme = popupTheme,
                        handSide = handSide,
                        onClick = {
                            onRename()
                            onDismiss()
                        }
                    )

                    if (app.isPinnedShortcut) {
                        MenuItem(
                            text = stringResource(R.string.action_menu_open_parent_app),
                            icon = Icons.AutoMirrored.Outlined.OpenInNew,
                            accentColor = accentColor,
                            popupTheme = popupTheme,
                            handSide = handSide,
                            onClick = {
                                onOpenParentApp()
                                onDismiss()
                            }
                        )

                        MenuItem(
                            text = stringResource(R.string.action_menu_info),
                            icon = Icons.Outlined.Info,
                            accentColor = accentColor,
                            popupTheme = popupTheme,
                            handSide = handSide,
                            onClick = {
                                onInfo()
                                onDismiss()
                            }
                        )

                        MenuItem(
                            text = stringResource(R.string.action_menu_unpin_shortcut),
                            icon = Icons.Outlined.PushPin,
                            accentColor = accentColor,
                            popupTheme = popupTheme,
                            handSide = handSide,
                            onClick = {
                                onUnpinShortcut()
                                onDismiss()
                            }
                        )
                    } else {
                        MenuItem(
                            text = stringResource(R.string.action_menu_info),
                            icon = Icons.Outlined.Info,
                            accentColor = accentColor,
                            popupTheme = popupTheme,
                            handSide = handSide,
                            onClick = {
                                onInfo()
                                onDismiss()
                            }
                        )

                        MenuItem(
                            text = stringResource(R.string.action_menu_uninstall),
                            icon = Icons.Outlined.Delete,
                            accentColor = accentColor,
                            popupTheme = popupTheme,
                            handSide = handSide,
                            onClick = {
                                onUninstall()
                                onDismiss()
                            }
                        )
                    }
                }
            }
        }
    }
}

private data class CompactMenuAction(
    val icon: ImageVector,
    val label: String,
    val isHighlighted: Boolean = false,
    val isDestructive: Boolean = false,
    val onClick: () -> Unit
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CompactActionIconBar(
    actions: List<CompactMenuAction>,
    handSide: HandSide,
    accentColor: AccentColor,
    popupTheme: PopupTheme,
    onHint: (String) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val orderedActions = if (handSide == HandSide.RIGHT) actions.reversed() else actions
    val destructiveColor = if (popupTheme == PopupTheme.DARK) Color(0xFFEF4444) else Color(0xFFDC2626)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        orderedActions.forEach { action ->
            val bgColor = when {
                action.isDestructive -> destructiveColor.copy(alpha = 0.12f)
                action.isHighlighted -> accentColor.color.copy(alpha = 0.20f)
                else -> popupTheme.contentColor.copy(alpha = 0.07f)
            }
            val iconTint = if (action.isDestructive) destructiveColor else accentColor.color

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(bgColor)
                    .combinedClickable(
                        onClick = action.onClick,
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onHint(action.label)
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = action.icon,
                    contentDescription = action.label,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun ContextualShortcutRow(
    shortcut: AppShortcut,
    isPinned: Boolean,
    handSide: HandSide,
    accentColor: AccentColor,
    popupTheme: PopupTheme,
    isCompact: Boolean = false,
    onClick: () -> Unit,
    onTogglePin: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val animationsEnabled = LocalAnimationsEnabled.current
    val iconPainter = rememberAppIconPainter(shortcut.shortcutKey, 20, includeShortcutBadge = false)

    val pinTint by animateColorAsState(
        targetValue = if (isPinned) accentColor.color else popupTheme.secondaryContentColor,
        animationSpec = if (animationsEnabled) tween(150) else snap(),
        label = "shortcutPinTint"
    )
    val pinScale by animateFloatAsState(
        targetValue = if (isPinned) 1.08f else 1.0f,
        animationSpec = if (animationsEnabled) tween(150) else snap(),
        label = "shortcutPinScale"
    )

    val pinButton: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .size(if (isCompact) 28.dp else 32.dp)
                .clip(CircleShape)
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onTogglePin()
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                contentDescription = if (isPinned) {
                    stringResource(R.string.action_menu_unpin_shortcut)
                } else {
                    stringResource(R.string.action_menu_pin_shortcut)
                },
                tint = pinTint,
                modifier = Modifier
                    .size(if (isCompact) 16.dp else 18.dp)
                    .graphicsLayer {
                        scaleX = pinScale
                        scaleY = pinScale
                    }
            )
        }
    }

    val rowOuterPadding = if (isCompact) 12.dp else 16.dp
    val rowInnerPadding = if (isCompact) 8.dp else 10.dp
    val iconSize = if (isCompact) 18.dp else 20.dp
    val iconSpacer = if (isCompact) 10.dp else 12.dp
    val labelStyle = if (isCompact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (isCompact) 36.dp else 44.dp)
            .clickable { onClick() }
            .padding(
                start = if (handSide == HandSide.LEFT) rowOuterPadding else rowInnerPadding,
                end = if (handSide == HandSide.LEFT) rowInnerPadding else rowOuterPadding
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (handSide == HandSide.LEFT) {
            Image(
                painter = iconPainter,
                contentDescription = null,
                modifier = Modifier.size(iconSize)
            )
            Spacer(modifier = Modifier.width(iconSpacer))
            Text(
                text = shortcut.shortLabel,
                color = popupTheme.contentColor,
                style = labelStyle,
                textAlign = TextAlign.Start,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(4.dp))
            pinButton()
        } else {
            pinButton()
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = shortcut.shortLabel,
                color = popupTheme.contentColor,
                style = labelStyle,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(iconSpacer))
            Image(
                painter = iconPainter,
                contentDescription = null,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

/**
 * Context action menu for the history section (edit mode, pause/resume recording, clear).
 */
@Composable
fun HistoryActionMenu(
    isHistoryPaused: Boolean,
    hasHistoryItems: Boolean,
    offset: Offset,
    onDismiss: () -> Unit,
    onEditHistory: () -> Unit,
    onTogglePause: () -> Unit,
    onClearHistory: (() -> Unit)? = null,
    isEditMode: Boolean = false,
    accentColor: AccentColor = AccentColor.SKY,
    primaryTextColor: PrimaryTextColor = PrimaryTextColor.WHITE,
    popupTheme: PopupTheme = PopupTheme.DARK
) {
    val menuWidth = 250.dp
    val itemsCount = if (hasHistoryItems && onClearHistory != null) 3 else 2
    val popupOffset = rememberClampedPopupOffset(
        offset = offset,
        menuWidth = menuWidth,
        menuHeight = (60 + itemsCount * 48).dp
    )

    Popup(
        offset = popupOffset,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        Box(
            modifier = Modifier
                .width(menuWidth)
                .clip(RoundedCornerShape(16.dp))
                .background(popupTheme.backgroundColor)
                .border(1.dp, popupTheme.borderColor, RoundedCornerShape(16.dp))
                .padding(vertical = 8.dp)
        ) {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.History,
                        contentDescription = null,
                        tint = accentColor.color,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.history_menu_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = popupTheme.contentColor,
                        fontWeight = FontWeight.Bold
                    )
                    if (isHistoryPaused) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.history_menu_paused),
                            style = MaterialTheme.typography.labelSmall,
                            color = popupTheme.secondaryContentColor
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                if (hasHistoryItems) {
                    MenuItem(
                        text = if (isEditMode) stringResource(R.string.history_menu_done_edit) else stringResource(R.string.history_menu_edit),
                        icon = if (isEditMode) Icons.Outlined.Check else Icons.Outlined.Edit,
                        accentColor = accentColor,
                        popupTheme = popupTheme,
                        onClick = {
                            onDismiss()
                            onEditHistory()
                        }
                    )
                }

                MenuItem(
                    text = if (isHistoryPaused) stringResource(R.string.history_menu_resume) else stringResource(R.string.history_menu_pause),
                    icon = if (isHistoryPaused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                    accentColor = accentColor,
                    popupTheme = popupTheme,
                    onClick = {
                        onDismiss()
                        onTogglePause()
                    }
                )

                if (hasHistoryItems && onClearHistory != null) {
                    MenuItem(
                        text = stringResource(R.string.history_menu_clear),
                        icon = Icons.Outlined.Delete,
                        accentColor = accentColor,
                        popupTheme = popupTheme,
                        onClick = {
                            onDismiss()
                            onClearHistory()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun MenuItem(
    text: String,
    icon: ImageVector,
    accentColor: AccentColor,
    popupTheme: PopupTheme = PopupTheme.DARK,
    handSide: HandSide = HandSide.LEFT,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (handSide == HandSide.LEFT) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor.color,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = text,
                color = popupTheme.contentColor,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Start,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        } else {
            Text(
                text = text,
                color = popupTheme.contentColor,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor.color,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Dialog for managing tags assigned to an application.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun TagSelectionDialog(
    app: AppInfo,
    allTags: List<Tag>,
    assignedTagIds: List<String>,
    onToggleTag: (String) -> Unit,
    onCreateTag: (String, Color, String?) -> Unit,
    onUpdateTag: (Tag) -> Unit,
    onDeleteTag: (String) -> Unit,
    onDismiss: () -> Unit,
    accentColor: AccentColor = AccentColor.SKY,
    buttonTextColor: PrimaryTextColor = PrimaryTextColor.BLACK,
    popupTheme: PopupTheme = PopupTheme.DARK
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var tagToEdit by remember { mutableStateOf<Tag?>(null) }
    val scrollState = rememberScrollState()
    val dialogShape = RoundedCornerShape(20.dp)
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.border(1.dp, popupTheme.borderColor, dialogShape),
        tonalElevation = 0.dp,
        title = { Text(stringResource(R.string.tag_dialog_title, app.label), color = popupTheme.contentColor) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 300.dp)
                    .verticalScroll(scrollState)
            ) {
                if (allTags.isEmpty()) {
                    Text(stringResource(R.string.tag_dialog_empty), color = popupTheme.secondaryContentColor, fontSize = 14.sp)
                } else {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        allTags.forEach { tag ->
                            val isAssigned = assignedTagIds.contains(tag.id)
                            Surface(
                                modifier = Modifier.combinedClickable(
                                    onClick = { onToggleTag(tag.id) },
                                    onLongClick = { tagToEdit = tag }
                                ),
                                shape = CircleShape,
                                color = if (isAssigned) tag.color.copy(alpha = 0.12f) else popupTheme.contentColor.copy(
                                    alpha = 0.04f
                                ),
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (isAssigned) tag.color else tag.color.copy(alpha = 0.38f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val vectorIcon = TagIconRegistry.getVectorIcon(tag.emoji)
                                    val emojiSymbol = tag.emoji?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("icon:", ignoreCase = true) }
                                    if (vectorIcon != null) {
                                        Icon(
                                            imageVector = vectorIcon,
                                            contentDescription = null,
                                            tint = if (isAssigned) tag.color else popupTheme.contentColor,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                    } else if (emojiSymbol != null) {
                                        Text(
                                            text = emojiSymbol,
                                            fontSize = 13.sp
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                    }
                                    Text(
                                        text = tag.name,
                                        color = if (isAssigned) tag.color else popupTheme.contentColor,
                                        fontSize = 13.sp,
                                        fontWeight = if (isAssigned) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { showCreateDialog = true },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor.color,
                        contentColor = buttonTextColor.color
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = buttonTextColor.color
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.tag_dialog_new_tag), fontWeight = FontWeight.Bold, color = buttonTextColor.color, fontSize = 14.sp)
                }
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor.color,
                        contentColor = buttonTextColor.color
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(stringResource(R.string.common_done), fontWeight = FontWeight.Bold, color = buttonTextColor.color, fontSize = 14.sp)
                }
            }
        },
        containerColor = popupTheme.solidBackgroundColor,
        textContentColor = popupTheme.contentColor,
        shape = dialogShape
    )

    if (showCreateDialog) {
        TagEditDialog(
            onDismiss = { showCreateDialog = false },
            onConfirm = { name, color, emoji ->
                onCreateTag(name, color, emoji)
                showCreateDialog = false
            },
            accentColor = accentColor,
            buttonTextColor = buttonTextColor,
            popupTheme = popupTheme
        )
    }

    tagToEdit?.let { tag ->
        TagEditDialog(
            tag = tag,
            onDismiss = { tagToEdit = null },
            onConfirm = { name, color, emoji ->
                onUpdateTag(tag.copy(name = name, color = color, emoji = emoji))
                tagToEdit = null
            },
            onDelete = {
                onDeleteTag(tag.id)
                tagToEdit = null
            },
            accentColor = accentColor,
            buttonTextColor = buttonTextColor,
            popupTheme = popupTheme
        )
    }
}

/**
 * Header for TagEditDialog showing title, smooth 2.3-second progress line, and trash icon.
 * Holding the trash icon animates the line from the title text towards the trash icon.
 */
@Composable
private fun TagEditHeader(
    title: String,
    titleColor: Color,
    onDelete: (() -> Unit)?,
    holdDurationMs: Long = 1800L,
    deleteColor: Color = Color(0xFFEF4444)
) {
    val haptic = LocalHapticFeedback.current
    var isPressed by remember { mutableStateOf(false) }
    val progress by rememberHoldToConfirmProgress(
        isPressed = isPressed,
        holdDurationMs = holdDurationMs,
        enabled = onDelete != null,
        onConfirmed = {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            onDelete?.invoke()
        }
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = titleColor,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp
        )

        if (onDelete != null) {
            // Animated progress line connecting the title to the trash icon
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp)
                    .height(3.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (progress > 0f) {
                    // Subtle background track
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(deleteColor.copy(alpha = 0.18f))
                    )
                    // Active filling line from title to trash icon
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(deleteColor)
                    )
                }
            }

            // Trash Icon Button
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (progress > 0f) deleteColor.copy(alpha = 0.15f) else Color.Transparent)
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            isPressed = true
                            waitForUpOrCancellation()
                            isPressed = false
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Delete,
                    contentDescription = stringResource(R.string.tag_dialog_hold_to_delete),
                    tint = if (progress > 0f) deleteColor else deleteColor.copy(alpha = 0.85f),
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

/**
 * Dialog for creating, editing, or deleting a tag.
 * Supports Vector Icons (tints with tag color), Emojis, and interactive color picker.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagEditDialog(
    tag: Tag? = null,
    onDismiss: () -> Unit,
    onConfirm: (String, Color, String?) -> Unit,
    onDelete: (() -> Unit)? = null,
    accentColor: AccentColor,
    buttonTextColor: PrimaryTextColor = PrimaryTextColor.BLACK,
    popupTheme: PopupTheme = PopupTheme.DARK
) {
    val quickSwatches = remember {
        listOf(
            Color(0xFFF44336), Color(0xFFE91E63), Color(0xFF9C27B0), Color(0xFF673AB7),
            Color(0xFF3F51B5), Color(0xFF2196F3), Color(0xFF03A9F4), Color(0xFF00BCD4),
            Color(0xFF009688), Color(0xFF4CAF50), Color(0xFF8BC34A), Color(0xFFCDDC39),
            Color(0xFFFFEB3B), Color(0xFFFFC107), Color(0xFFFF9800), Color(0xFFFF5722)
        )
    }

    val emojiPresets = remember {
        listOf(
            "📁", "🎮", "💼", "💬", "🎵", "📸", "🌐", "🛒",
            "📚", "⚙️", "🎬", "🚀", "💰", "💡", "🍔", "⭐",
            "❤️", "🔥", "⚡", "🏠", "🔒", "🎨", "🛠️", "🎧"
        )
    }

    var name by remember(tag) { mutableStateOf(tag?.name ?: "") }
    var selectedColor by remember(tag) { mutableStateOf(tag?.color ?: quickSwatches[0]) }
    var emojiText by remember(tag) { mutableStateOf(tag?.emoji ?: "") }
    var showEmojiPicker by remember { mutableStateOf(true) }
    var showAllIconsDialog by remember { mutableStateOf(false) }
    var iconTab by remember(tag) { mutableIntStateOf(if (TagIconRegistry.isVectorIcon(tag?.emoji) || tag?.emoji.isNullOrBlank()) 0 else 1) }

    val isInitialCustom = remember(tag?.color) {
        tag?.color != null && !quickSwatches.contains(tag.color)
    }
    var selectedTab by remember(tag) { mutableIntStateOf(if (isInitialCustom) 1 else 0) }

    val initialHsv = remember(tag) {
        val initialColor = tag?.color ?: quickSwatches[0]
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(initialColor.toArgb(), hsv)
        hsv
    }
    var currentHue by remember(tag) { mutableFloatStateOf(initialHsv[0]) }
    var currentSat by remember(tag) { mutableFloatStateOf(initialHsv[1]) }
    var currentVal by remember(tag) { mutableFloatStateOf(initialHsv[2]) }

    var hexInputText by remember(tag) {
        val initialColor = tag?.color ?: quickSwatches[0]
        val argb = initialColor.toArgb()
        mutableStateOf(String.format("%06X", 0xFFFFFF and argb))
    }

    val previewVectorIcon = remember(emojiText) { TagIconRegistry.getVectorIcon(emojiText) }
    val previewEmojiText = remember(emojiText) {
        emojiText.trim().takeIf { it.isNotEmpty() && !it.startsWith("icon:", ignoreCase = true) }
    }
    val dialogShape = RoundedCornerShape(20.dp)

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.border(1.dp, popupTheme.borderColor, dialogShape),
        tonalElevation = 0.dp,
        title = {
            TagEditHeader(
                title = if (tag == null) stringResource(R.string.tag_dialog_create_title) else stringResource(R.string.tag_dialog_edit_tag),
                titleColor = popupTheme.contentColor,
                onDelete = onDelete
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Live Tag Preview Box
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(selectedColor.copy(alpha = 0.12f))
                        .border(1.dp, selectedColor.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (previewVectorIcon != null) {
                            Icon(
                                imageVector = previewVectorIcon,
                                contentDescription = null,
                                tint = selectedColor,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        } else if (previewEmojiText != null) {
                            Text(
                                text = previewEmojiText,
                                fontSize = 18.sp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(selectedColor)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(
                            text = if (name.isBlank()) stringResource(R.string.tag_dialog_preview) else name,
                            color = popupTheme.contentColor,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(selectedColor.copy(alpha = 0.2f))
                            .border(0.8.dp, selectedColor.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (previewVectorIcon != null) {
                            Icon(
                                imageVector = previewVectorIcon,
                                contentDescription = null,
                                tint = selectedColor,
                                modifier = Modifier.size(14.dp)
                            )
                        } else if (previewEmojiText != null) {
                            Text(
                                text = previewEmojiText,
                                fontSize = 13.sp
                            )
                        } else {
                            Text(
                                text = "#",
                                color = selectedColor,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                // Row: Icon Selector Button + Tag Name Field
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Custom Icon / Emoji Button
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (emojiText.isNotBlank()) selectedColor.copy(alpha = 0.15f) else popupTheme.contentColor.copy(
                                    alpha = 0.08f
                                )
                            )
                            .border(
                                width = 1.dp,
                                color = if (emojiText.isNotBlank()) selectedColor else popupTheme.contentColor.copy(
                                    alpha = 0.2f
                                ),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable { showEmojiPicker = !showEmojiPicker },
                        contentAlignment = Alignment.Center
                    ) {
                        if (previewVectorIcon != null) {
                            Icon(
                                imageVector = previewVectorIcon,
                                contentDescription = stringResource(R.string.tag_dialog_tab_vector),
                                tint = selectedColor,
                                modifier = Modifier.size(24.dp)
                            )
                        } else if (previewEmojiText != null) {
                            Text(
                                text = previewEmojiText,
                                fontSize = 22.sp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Folder,
                                contentDescription = stringResource(R.string.tag_dialog_choose_icon),
                                tint = popupTheme.secondaryContentColor,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    // Tag Name Field
                    AppOutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.tag_dialog_name_label), color = popupTheme.secondaryContentColor) },
                        placeholder = {
                            Text(
                                stringResource(R.string.tag_dialog_name_placeholder),
                                color = popupTheme.secondaryContentColor.copy(alpha = 0.6f)
                            )
                        },
                        textStyle = TextStyle(color = popupTheme.contentColor, fontSize = 15.sp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = selectedColor,
                            unfocusedBorderColor = popupTheme.contentColor.copy(alpha = 0.2f),
                            focusedTextColor = popupTheme.contentColor,
                            unfocusedTextColor = popupTheme.contentColor
                        ),
                        cursorColor = selectedColor,
                        shape = RoundedCornerShape(10.dp),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }

                // Expandable Icon & Emoji Picker Panel
                if (showEmojiPicker) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(popupTheme.contentColor.copy(alpha = 0.05f))
                            .border(1.dp, popupTheme.contentColor.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.tag_dialog_folder_icon),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = popupTheme.secondaryContentColor
                            )
                            if (emojiText.isNotBlank()) {
                                Surface(
                                    shape = CircleShape,
                                    color = Color(0xFFEF4444).copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.45f)),
                                    modifier = Modifier.clickable { emojiText = "" }
                                ) {
                                    Text(
                                        text = stringResource(R.string.common_restore),
                                        fontSize = 11.sp,
                                        color = Color(0xFFEF4444),
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }

                        // Tab Switcher between Vector Icons and Emoji (themed with accentColor)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(popupTheme.contentColor.copy(alpha = 0.08f))
                                .padding(2.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (iconTab == 0) accentColor.color.copy(alpha = 0.22f) else Color.Transparent)
                                    .clickable { iconTab = 0 }
                                    .padding(vertical = 5.dp, horizontal = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                TouchMarqueeText(
                                    text = stringResource(R.string.tag_dialog_tab_vector),
                                    fontSize = 11.sp,
                                    fontWeight = if (iconTab == 0) FontWeight.Bold else FontWeight.Normal,
                                    color = if (iconTab == 0) accentColor.color else popupTheme.secondaryContentColor
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (iconTab == 1) accentColor.color.copy(alpha = 0.22f) else Color.Transparent)
                                    .clickable { iconTab = 1 }
                                    .padding(vertical = 5.dp, horizontal = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                TouchMarqueeText(
                                    text = stringResource(R.string.tag_dialog_tab_emoji),
                                    fontSize = 11.sp,
                                    fontWeight = if (iconTab == 1) FontWeight.Bold else FontWeight.Normal,
                                    color = if (iconTab == 1) accentColor.color else popupTheme.secondaryContentColor
                                )
                            }
                        }

                        if (iconTab == 0) {
                            // Material Vector Icons Grid (tinted with accentColor)
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                TagIconRegistry.PRIMARY_ICONS.forEach { vectorItem ->
                                    val formattedKey = TagIconRegistry.formatKey(vectorItem.key)
                                    val isSelected = emojiText == formattedKey || emojiText == vectorItem.key
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                if (isSelected) accentColor.color.copy(alpha = 0.22f) else popupTheme.contentColor.copy(
                                                    alpha = 0.04f
                                                )
                                            )
                                            .border(
                                                width = if (isSelected) 1.5.dp else 0.5.dp,
                                                color = if (isSelected) accentColor.color else popupTheme.contentColor.copy(
                                                    alpha = 0.15f
                                                ),
                                                shape = RoundedCornerShape(8.dp)
                                            )
                                            .clickable {
                                                emojiText = if (isSelected) "" else formattedKey
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = vectorItem.icon,
                                            contentDescription = vectorItem.name,
                                            tint = if (isSelected) accentColor.color else popupTheme.contentColor.copy(
                                                alpha = 0.85f
                                            ),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }

                                // More Icons button "+"
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(accentColor.color.copy(alpha = 0.14f))
                                        .border(
                                            width = 1.dp,
                                            color = accentColor.color.copy(alpha = 0.5f),
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        .clickable {
                                            showAllIconsDialog = true
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Add,
                                        contentDescription = "More Icons",
                                        tint = accentColor.color,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        } else {
                            // Emoji Tab (strictly 1 valid emoji or unicode symbol)
                            val currentEmojiValue = if (TagIconRegistry.isVectorIcon(emojiText)) "" else emojiText
                            AppOutlinedTextField(
                                value = currentEmojiValue,
                                onValueChange = { input ->
                                    if (input.isEmpty()) {
                                        emojiText = ""
                                    } else {
                                        val singleEmoji = EmojiUtils.extractSingleEmoji(input)
                                        if (singleEmoji != null) {
                                            emojiText = singleEmoji
                                        }
                                    }
                                },
                                placeholder = {
                                    TouchMarqueeText(
                                        text = stringResource(R.string.tag_dialog_emoji_placeholder),
                                        fontSize = 12.sp,
                                        color = popupTheme.secondaryContentColor.copy(alpha = 0.6f)
                                    )
                                },
                                textStyle = TextStyle(color = popupTheme.contentColor, fontSize = 15.sp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = accentColor.color,
                                    unfocusedBorderColor = popupTheme.contentColor.copy(alpha = 0.2f),
                                    focusedTextColor = popupTheme.contentColor,
                                    unfocusedTextColor = popupTheme.contentColor
                                ),
                                cursorColor = accentColor.color,
                                shape = RoundedCornerShape(8.dp),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                emojiPresets.forEach { preset ->
                                    val isSelected = emojiText == preset
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isSelected) accentColor.color.copy(alpha = 0.25f) else Color.Transparent)
                                            .border(
                                                width = if (isSelected) 1.5.dp else 0.5.dp,
                                                color = if (isSelected) accentColor.color else popupTheme.contentColor.copy(
                                                    alpha = 0.15f
                                                ),
                                                shape = RoundedCornerShape(8.dp)
                                            )
                                            .clickable {
                                                emojiText = if (emojiText == preset) "" else preset
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(text = preset, fontSize = 18.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(popupTheme.contentColor.copy(alpha = 0.08f))
                        .padding(3.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selectedTab == 0) popupTheme.contentColor.copy(alpha = 0.16f) else Color.Transparent)
                            .clickable { selectedTab = 0 }
                            .padding(vertical = 7.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        TouchMarqueeText(
                            text = stringResource(R.string.tag_dialog_tab_presets),
                            fontSize = 12.sp,
                            fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Normal,
                            color = if (selectedTab == 0) popupTheme.contentColor else popupTheme.secondaryContentColor
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selectedTab == 1) popupTheme.contentColor.copy(alpha = 0.16f) else Color.Transparent)
                            .clickable { selectedTab = 1 }
                            .padding(vertical = 7.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        TouchMarqueeText(
                            text = stringResource(R.string.tag_dialog_tab_custom),
                            fontSize = 12.sp,
                            fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Normal,
                            color = if (selectedTab == 1) popupTheme.contentColor else popupTheme.secondaryContentColor
                        )
                    }
                }

                if (selectedTab == 0) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        quickSwatches.forEach { color ->
                            val isSelected = selectedColor == color
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(color)
                                    .border(
                                        width = if (isSelected) 2.5.dp else 1.dp,
                                        color = if (isSelected) popupTheme.contentColor else Color.Black.copy(alpha = 0.2f),
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        selectedColor = color
                                        val hsv = FloatArray(3)
                                        android.graphics.Color.colorToHSV(color.toArgb(), hsv)
                                        currentHue = hsv[0]
                                        currentSat = hsv[1]
                                        currentVal = hsv[2]
                                        hexInputText = String.format("%06X", 0xFFFFFF and color.toArgb())
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = "Selected",
                                        tint = if (color.luminance() > 0.5f) Color.Black else Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                } else {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        quickSwatches.forEach { swatch ->
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                                    .border(
                                        width = if (selectedColor == swatch) 2.dp else 1.dp,
                                        color = if (selectedColor == swatch) popupTheme.contentColor else Color.Black.copy(
                                            alpha = 0.2f
                                        ),
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        val hsv = FloatArray(3)
                                        android.graphics.Color.colorToHSV(swatch.toArgb(), hsv)
                                        currentHue = hsv[0]
                                        currentSat = hsv[1]
                                        currentVal = hsv[2]
                                        val argb = swatch.toArgb()
                                        hexInputText = String.format("%06X", 0xFFFFFF and argb)
                                        selectedColor = swatch
                                    }
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        TouchMarqueeText(
                            text = stringResource(R.string.settings_hue_format, currentHue.toInt()),
                            fontSize = 11.sp,
                            color = popupTheme.secondaryContentColor
                        )
                        TagHueSlider(
                            hue = currentHue,
                            onHueChange = {
                                currentHue = it
                                val hsv = floatArrayOf(currentHue, currentSat, currentVal)
                                val col = Color(android.graphics.Color.HSVToColor(hsv))
                                hexInputText = String.format("%06X", 0xFFFFFF and col.toArgb())
                                selectedColor = col
                            }
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        TouchMarqueeText(
                            text = stringResource(R.string.settings_saturation_format, (currentSat * 100).toInt()),
                            fontSize = 11.sp,
                            color = popupTheme.secondaryContentColor
                        )
                        Slider(
                            value = currentSat,
                            onValueChange = {
                                currentSat = it
                                val hsv = floatArrayOf(currentHue, currentSat, currentVal)
                                val col = Color(android.graphics.Color.HSVToColor(hsv))
                                hexInputText = String.format("%06X", 0xFFFFFF and col.toArgb())
                                selectedColor = col
                            },
                            valueRange = 0f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = selectedColor,
                                activeTrackColor = selectedColor,
                                inactiveTrackColor = popupTheme.contentColor.copy(alpha = 0.15f)
                            )
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        TouchMarqueeText(
                            text = stringResource(R.string.settings_brightness_format, (currentVal * 100).toInt()),
                            fontSize = 11.sp,
                            color = popupTheme.secondaryContentColor
                        )
                        Slider(
                            value = currentVal,
                            onValueChange = {
                                currentVal = it
                                val hsv = floatArrayOf(currentHue, currentSat, currentVal)
                                val col = Color(android.graphics.Color.HSVToColor(hsv))
                                hexInputText = String.format("%06X", 0xFFFFFF and col.toArgb())
                                selectedColor = col
                            },
                            valueRange = 0f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = selectedColor,
                                activeTrackColor = selectedColor,
                                inactiveTrackColor = popupTheme.contentColor.copy(alpha = 0.15f)
                            )
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(selectedColor)
                                .border(1.5.dp, popupTheme.contentColor.copy(alpha = 0.3f), CircleShape)
                        )
                        AppOutlinedTextField(
                            value = hexInputText,
                            onValueChange = { input ->
                                val filtered = input.filter { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }.take(6)
                                    .uppercase()
                                hexInputText = filtered
                                if (filtered.length == 6) {
                                    try {
                                        val parsed = filtered.toLong(16)
                                        val col = Color((0xFF000000 or parsed).toInt())
                                        val hsv = FloatArray(3)
                                        android.graphics.Color.colorToHSV(col.toArgb(), hsv)
                                        currentHue = hsv[0]
                                        currentSat = hsv[1]
                                        currentVal = hsv[2]
                                        selectedColor = col
                                    } catch (_: Exception) {
                                    }
                                }
                            },
                            prefix = { Text("#", color = popupTheme.contentColor, fontWeight = FontWeight.Bold) },
                            singleLine = true,
                            label = { Text(stringResource(R.string.tag_dialog_hex_code), color = popupTheme.secondaryContentColor) },
                            textStyle = TextStyle(color = popupTheme.contentColor, fontSize = 15.sp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = selectedColor,
                                unfocusedBorderColor = popupTheme.contentColor.copy(alpha = 0.2f),
                                focusedTextColor = popupTheme.contentColor,
                                unfocusedTextColor = popupTheme.contentColor
                            ),
                            cursorColor = accentColor.color,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        val finalEmoji = emojiText.trim().takeIf { it.isNotBlank() }
                        onConfirm(name.trim(), selectedColor, finalEmoji)
                    }
                },
                enabled = name.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accentColor.color,
                    contentColor = buttonTextColor.color,
                    disabledContainerColor = accentColor.color.copy(alpha = 0.35f),
                    disabledContentColor = buttonTextColor.color.copy(alpha = 0.45f)
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = if (tag == null) stringResource(R.string.common_create) else stringResource(R.string.common_save),
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(stringResource(R.string.common_cancel), color = popupTheme.secondaryContentColor)
            }
        },
        containerColor = popupTheme.solidBackgroundColor,
        textContentColor = popupTheme.contentColor,
        shape = dialogShape
    )

    if (showAllIconsDialog) {
        AllTagVectorIconsDialog(
            selectedKey = emojiText,
            selectedColor = selectedColor,
            popupTheme = popupTheme,
            accentColor = accentColor,
            buttonTextColor = buttonTextColor,
            onSelectIcon = { newKey ->
                emojiText = newKey
                showAllIconsDialog = false
            },
            onDismiss = { showAllIconsDialog = false }
        )
    }
}

/**
 * Modal dialog for browsing, filtering by categories, and searching all available Material Vector Icons.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AllTagVectorIconsDialog(
    selectedKey: String,
    selectedColor: Color,
    popupTheme: PopupTheme,
    accentColor: AccentColor,
    buttonTextColor: PrimaryTextColor,
    onSelectIcon: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategoryIndex by remember { mutableIntStateOf(0) }

    val filteredIcons = remember(searchQuery, selectedCategoryIndex) {
        val q = searchQuery.trim().lowercase()
        if (q.isNotEmpty()) {
            TagIconRegistry.ALL_ICONS.filter {
                it.name.lowercase().contains(q) || it.key.lowercase().contains(q)
            }
        } else if (selectedCategoryIndex == 0) {
            TagIconRegistry.ALL_ICONS
        } else {
            TagIconRegistry.CATEGORIES.getOrNull(selectedCategoryIndex - 1)?.icons ?: TagIconRegistry.ALL_ICONS
        }
    }

    val dialogShape = RoundedCornerShape(20.dp)
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.border(1.dp, popupTheme.borderColor, dialogShape),
        tonalElevation = 0.dp,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.tag_dialog_tab_vector),
                    color = popupTheme.contentColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.common_close),
                        tint = popupTheme.secondaryContentColor
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Search Bar
                AppOutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            stringResource(R.string.tag_dialog_search_icons),
                            fontSize = 13.sp,
                            color = popupTheme.secondaryContentColor.copy(alpha = 0.6f)
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null,
                            tint = popupTheme.secondaryContentColor,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = stringResource(R.string.common_clear),
                                    tint = popupTheme.secondaryContentColor,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    },
                    textStyle = TextStyle(color = popupTheme.contentColor, fontSize = 14.sp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accentColor.color,
                        unfocusedBorderColor = popupTheme.contentColor.copy(alpha = 0.2f),
                        focusedTextColor = popupTheme.contentColor,
                        unfocusedTextColor = popupTheme.contentColor
                    ),
                    cursorColor = accentColor.color,
                    shape = RoundedCornerShape(10.dp),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Category Chips (when not searching)
                if (searchQuery.isEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val allLabel = stringResource(R.string.common_all)
                        val categoryTitles = remember(allLabel) { listOf(allLabel) + TagIconRegistry.CATEGORIES.map { it.title } }
                        categoryTitles.forEachIndexed { index, title ->
                            val isSelected = selectedCategoryIndex == index
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (isSelected) accentColor.color.copy(alpha = 0.22f) else popupTheme.contentColor.copy(
                                    alpha = 0.06f
                                ),
                                border = BorderStroke(
                                    width = if (isSelected) 1.2.dp else 0.5.dp,
                                    color = if (isSelected) accentColor.color else popupTheme.contentColor.copy(alpha = 0.15f)
                                ),
                                modifier = Modifier.clickable { selectedCategoryIndex = index }
                            ) {
                                Text(
                                    text = title,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) accentColor.color else popupTheme.secondaryContentColor,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }

                // Icons Grid
                if (filteredIcons.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.tag_dialog_no_icons),
                            color = popupTheme.secondaryContentColor,
                            fontSize = 13.sp
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 42.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .heightIn(max = 340.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (searchQuery.isEmpty() && selectedCategoryIndex == 0) {
                            TagIconRegistry.CATEGORIES.forEach { category ->
                                item(
                                    key = "cat_${category.title}",
                                    span = { GridItemSpan(maxLineSpan) }
                                ) {
                                    Text(
                                        text = category.title,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = popupTheme.secondaryContentColor,
                                        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                                    )
                                }
                                items(
                                    items = category.icons,
                                    key = { "${category.title}_${it.key}" }
                                ) { item ->
                                    TagVectorIconTile(
                                        item = item,
                                        selectedKey = selectedKey,
                                        accentColor = accentColor,
                                        popupTheme = popupTheme,
                                        onSelectIcon = onSelectIcon
                                    )
                                }
                            }
                        } else {
                            items(
                                items = filteredIcons,
                                key = { it.key }
                            ) { item ->
                                TagVectorIconTile(
                                    item = item,
                                    selectedKey = selectedKey,
                                    accentColor = accentColor,
                                    popupTheme = popupTheme,
                                    onSelectIcon = onSelectIcon
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = accentColor.color),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(stringResource(R.string.common_close), color = buttonTextColor.color, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        },
        containerColor = popupTheme.solidBackgroundColor,
        textContentColor = popupTheme.contentColor,
        shape = dialogShape
    )
}

@Composable
private fun TagVectorIconTile(
    item: TagVectorIcon,
    selectedKey: String,
    accentColor: AccentColor,
    popupTheme: PopupTheme,
    onSelectIcon: (String) -> Unit
) {
    val formattedKey = TagIconRegistry.formatKey(item.key)
    val isSelected = selectedKey == formattedKey || selectedKey == item.key
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (isSelected) accentColor.color.copy(alpha = 0.25f) else popupTheme.contentColor.copy(
                    alpha = 0.04f
                )
            )
            .border(
                width = if (isSelected) 1.5.dp else 0.5.dp,
                color = if (isSelected) accentColor.color else popupTheme.contentColor.copy(
                    alpha = 0.15f
                ),
                shape = RoundedCornerShape(10.dp)
            )
            .clickable {
                onSelectIcon(formattedKey)
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = item.icon,
            contentDescription = item.name,
            tint = if (isSelected) accentColor.color else popupTheme.contentColor.copy(alpha = 0.85f),
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun TagHueSlider(
    hue: Float,
    onHueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val hueColors = remember {
        listOf(
            Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red
        )
    }

    Slider(
        value = hue,
        onValueChange = onHueChange,
        valueRange = 0f..360f,
        modifier = modifier.drawBehind {
            val trackHeight = 8.dp.toPx()
            val top = (size.height - trackHeight) / 2
            drawRoundRect(
                brush = Brush.horizontalGradient(hueColors),
                topLeft = Offset(0f, top),
                size = Size(size.width, trackHeight),
                cornerRadius = CornerRadius(trackHeight / 2, trackHeight / 2)
            )
        },
        colors = SliderDefaults.colors(
            thumbColor = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 1f, 1f))),
            activeTrackColor = Color.Transparent,
            inactiveTrackColor = Color.Transparent
        )
    )
}

/**
 * Dialog for renaming an application label.
 */
@Composable
fun RenameDialog(
    initialValue: String,
    accentColor: AccentColor,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    buttonTextColor: PrimaryTextColor = PrimaryTextColor.BLACK,
    popupTheme: PopupTheme = PopupTheme.DARK
) {
    var text by remember { mutableStateOf(initialValue) }
    val dialogShape = RoundedCornerShape(20.dp)

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.border(1.dp, popupTheme.borderColor, dialogShape),
        tonalElevation = 0.dp,
        title = { Text(stringResource(R.string.rename_dialog_title), color = accentColor.color) },
        text = {
            AppTextField(
                value = text,
                onValueChange = { text = it },
                textStyle = TextStyle(color = popupTheme.contentColor, fontSize = 15.sp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedTextColor = popupTheme.contentColor,
                    unfocusedTextColor = popupTheme.contentColor,
                    focusedIndicatorColor = accentColor.color
                ),
                cursorColor = accentColor.color,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { if (text.isNotBlank()) onConfirm(text.trim()) },
                enabled = text.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accentColor.color,
                    contentColor = buttonTextColor.color,
                    disabledContainerColor = accentColor.color.copy(alpha = 0.35f),
                    disabledContentColor = buttonTextColor.color.copy(alpha = 0.45f)
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(stringResource(R.string.rename_dialog_button), color = buttonTextColor.color, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(stringResource(R.string.common_cancel), color = popupTheme.secondaryContentColor)
            }
        },
        containerColor = popupTheme.solidBackgroundColor,
        textContentColor = popupTheme.contentColor,
        shape = dialogShape
    )
}
