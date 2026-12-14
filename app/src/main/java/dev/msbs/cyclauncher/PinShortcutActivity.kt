package dev.msbs.cyclauncher

import android.content.Context
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.msbs.cyclauncher.coil.IconEpochManager
import dev.msbs.cyclauncher.coil.ShortcutIconFetcher
import dev.msbs.cyclauncher.data.AppActionsManager
import dev.msbs.cyclauncher.icons.IconShapeHelper
import dev.msbs.cyclauncher.model.PinnedShortcutJsonCodec
import dev.msbs.cyclauncher.model.PinnedShortcutRecord
import dev.msbs.cyclauncher.model.ProfileType
import dev.msbs.cyclauncher.model.canPersistShortcutPin
import dev.msbs.cyclauncher.shortcuts.ShortcutHelper
import dev.msbs.cyclauncher.ui.components.AppOutlinedTextField
import dev.msbs.cyclauncher.ui.theme.AccentColor
import dev.msbs.cyclauncher.ui.theme.LocalAnimationsEnabled
import dev.msbs.cyclauncher.ui.theme.LocalPopupAlpha
import dev.msbs.cyclauncher.ui.theme.LocalPopupTheme
import dev.msbs.cyclauncher.ui.theme.PopupTheme
import dev.msbs.cyclauncher.ui.theme.PrimaryTextColor
import dev.msbs.cyclauncher.utils.LocaleUtils
import dev.msbs.cyclauncher.utils.getSafeStorageContext
import dev.msbs.cyclauncher.utils.isUserUnlockedSafe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Dedicated translucent Activity handling Android 8.0+ (`ACTION_CONFIRM_PIN_SHORTCUT`) external
 * pin requests (e.g. from browsers, Telegram, Signal, PWA installers) without disturbing
 * `MainActivity`'s `singleTask` Home back-stack.
 *
 * Persists accepted pins through the process-wide [AppActionsManager.getInstance] singleton and
 * synchronously flushes disk writes before calling [finish].
 */
class PinShortcutActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleUtils.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            finish()
            return
        }

        if (!isUserUnlockedSafe()) {
            Toast.makeText(this, getString(R.string.toast_shortcut_unlock_device), Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val pendingRequest = ShortcutHelper.extractPinShortcutRequest(this, intent)
        if (pendingRequest == null) {
            Toast.makeText(this, getString(R.string.toast_shortcut_pin_failed), Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val safeCtx = getSafeStorageContext()
        val prefs = safeCtx.getSharedPreferences("launcher_prefs", Context.MODE_PRIVATE)
        val popupTheme = PopupTheme.fromName(
            prefs.getString("popup_theme", PopupTheme.DARK.name) ?: PopupTheme.DARK.name
        )
        val popupAlpha = try {
            prefs.getFloat("popup_alpha", 0.81f).coerceIn(0f, 1f)
        } catch (_: Throwable) {
            0.81f
        }
        val animationsEnabled = try {
            prefs.getBoolean("animations_enabled", true)
        } catch (_: Throwable) {
            true
        }
        val savedAccent = prefs.getString("accent_color", AccentColor.SKY.name) ?: AccentColor.SKY.name
        val accentColor = if (savedAccent == "WALLPAPER") {
            val cachedTheme = AccentColor.getCachedWallpaperTheme()
                ?: AccentColor.loadPersistedWallpaperTheme(safeCtx)
            if (cachedTheme != null) {
                AccentColor.wallpaperFromColor(cachedTheme.accentColor)
            } else {
                AccentColor.fromName(savedAccent, null)
            }
        } else {
            AccentColor.fromName(savedAccent, null)
        }
        val buttonTextColor = PrimaryTextColor.fromName(
            prefs.getString("button_text_color", PrimaryTextColor.BLACK.name) ?: PrimaryTextColor.BLACK.name
        )

        val actionsManager = AppActionsManager.getInstance(this)
        val info = pendingRequest.info
        val alreadyInFavorites = actionsManager.isFavorite(info.shortcutKey)
        val favoritesFull = !alreadyInFavorites && actionsManager.favorites.value.size >= 13

        setContent {
            MaterialTheme {
                CompositionLocalProvider(
                    LocalPopupTheme provides popupTheme,
                    LocalPopupAlpha provides popupAlpha,
                    LocalAnimationsEnabled provides animationsEnabled
                ) {
                    PinShortcutConfirmContent(
                        pendingRequest = pendingRequest,
                        popupTheme = popupTheme,
                        accentColor = accentColor,
                        buttonTextColor = buttonTextColor,
                        alreadyInFavorites = alreadyInFavorites,
                        favoritesFull = favoritesFull,
                        onCancel = { finish() },
                        onConfirm = { customLabel, addToFavorites ->
                            confirmAndPersistPin(
                                pendingRequest = pendingRequest,
                                actionsManager = actionsManager,
                                customLabel = customLabel,
                                addToFavorites = addToFavorites
                            )
                        }
                    )
                }
            }
        }
    }

    private suspend fun confirmAndPersistPin(
        pendingRequest: ShortcutHelper.PendingPinRequest,
        actionsManager: AppActionsManager,
        customLabel: String,
        addToFavorites: Boolean
    ) {
        val info = pendingRequest.info
        val appCtx = applicationContext

        val resultToastRes: Pair<Int, String?> = withContext(Dispatchers.IO) {
            val accepted = try {
                pendingRequest.accept()
            } catch (_: IllegalStateException) {
                false
            } catch (_: SecurityException) {
                false
            } catch (_: RuntimeException) {
                false
            } catch (_: Throwable) {
                false
            }

            val isPinnedInOs = if (accepted) {
                true
            } else {
                ShortcutHelper.isShortcutPinnedInOs(
                    context = appCtx,
                    packageName = info.packageName,
                    shortcutId = info.shortcutId,
                    userHandle = info.userHandle
                )
            }

            val canPersist = if (isPinnedInOs) {
                true
            } else if (info.profileType == ProfileType.PRIVATE &&
                ShortcutHelper.isProfileAvailableForShortcuts(appCtx, info.userHandle) &&
                ShortcutHelper.hasShortcutHostPermissionSafe(appCtx)
            ) {
                val live = ShortcutHelper.queryShortcutMetadata(
                    context = appCtx,
                    packageName = info.packageName,
                    shortcutId = info.shortcutId,
                    userHandle = info.userHandle
                )
                canPersistShortcutPin(
                    osPinSucceeded = false,
                    osPinRestrictedByPolicy = true,
                    profileType = info.profileType,
                    hasLiveVerifiedShortcut = live != null,
                    isLiveShortcutEnabled = live?.isEnabled == true
                )
            } else {
                false
            }

            if (!canPersist) {
                return@withContext Pair(R.string.toast_shortcut_pin_failed, null)
            }

            val record = PinnedShortcutRecord(
                shortcutKey = info.shortcutKey,
                packageName = info.packageName,
                shortcutId = info.shortcutId,
                userSerialNumber = info.userSerialNumber,
                profileType = info.profileType,
                shortLabel = info.shortLabel,
                longLabel = info.longLabel,
                parentActivityName = info.parentActivityName,
                isEnabled = info.isEnabled,
                disabledMessage = info.disabledMessage,
                pinnedAtMillis = System.currentTimeMillis()
            )
            val trimmedLabel = customLabel.trim().take(PinnedShortcutJsonCodec.MAX_LABEL_LENGTH)
            val persistResult = actionsManager.pinShortcutRecord(
                record = record,
                customLabel = trimmedLabel.takeIf { it.isNotEmpty() },
                addToFavorites = addToFavorites
            )
            actionsManager.flushPendingWrites()

            IconEpochManager.incrementEpoch(info.packageName)
            ShortcutHelper.evictShortcutMemoryCache(appCtx, shortcutKey = info.shortcutKey)

            val toastRes = if (addToFavorites && persistResult.favoritesFull) {
                R.string.toast_shortcut_pinned_favorites_full
            } else {
                R.string.toast_shortcut_pinned
            }
            Pair(toastRes, persistResult.displayLabel)
        }

        val (toastRes, labelArg) = resultToastRes
        val message = if (labelArg != null) {
            getString(toastRes, labelArg)
        } else {
            getString(toastRes)
        }
        Toast.makeText(this@PinShortcutActivity, message, Toast.LENGTH_SHORT).show()
        finish()
    }
}

@Composable
private fun PinShortcutConfirmContent(
    pendingRequest: ShortcutHelper.PendingPinRequest,
    popupTheme: PopupTheme,
    accentColor: AccentColor,
    buttonTextColor: PrimaryTextColor,
    alreadyInFavorites: Boolean,
    favoritesFull: Boolean,
    onCancel: () -> Unit,
    onConfirm: suspend (customLabel: String, addToFavorites: Boolean) -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val info = pendingRequest.info
    val dialogShape = RoundedCornerShape(20.dp)

    var labelText by remember(info.shortcutKey) { mutableStateOf(info.shortLabel) }
    var addToFavorites by remember(info.shortcutKey) { mutableStateOf(!favoritesFull) }
    var isSubmitting by remember { mutableStateOf(false) }

    // Load preview icon directly from the PinItemRequest's ShortcutInfo (not in FLAG_MATCH_PINNED yet)
    val previewSizePx = remember(density) { with(density) { 52.dp.roundToPx() }.coerceIn(96, 256) }
    val previewBitmap by produceState<ImageBitmap?>(initialValue = null, key1 = info.shortcutKey) {
        value = withContext(Dispatchers.IO) {
            try {
                val rawPreview = pendingRequest.loadPreviewDrawable(context)
                val parentDrawable = ShortcutIconFetcher.resolveParentAppDrawable(
                    context = context,
                    packageName = info.packageName,
                    parentActivityName = info.parentActivityName,
                    targetUser = info.userHandle,
                    allowLauncherAppsQuery = true
                )
                val mainDrawable = rawPreview ?: parentDrawable ?: context.packageManager.defaultActivityIcon
                val hasOwnShortcutIcon = rawPreview != null
                ShortcutIconFetcher.renderShapedShortcutBitmap(
                    context = context,
                    mainDrawable = mainDrawable,
                    sizePx = previewSizePx,
                    hasOwnShortcutIcon = hasOwnShortcutIcon,
                    badgeDrawable = if (hasOwnShortcutIcon) parentDrawable else null
                )?.asImageBitmap()
            } catch (_: Throwable) {
                null
            }
        }
    }

    val iconShape by produceState(
        initialValue = IconShapeHelper.getCachedComposeShape() ?: IconShapeHelper.defaultComposeShape,
        key1 = context
    ) {
        value = IconShapeHelper.resolveComposeShapeAsync(context)
    }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onCancel() },
        modifier = Modifier.border(1.dp, popupTheme.borderColor, dialogShape),
        tonalElevation = 0.dp,
        containerColor = popupTheme.solidBackgroundColor,
        titleContentColor = accentColor.color,
        textContentColor = popupTheme.contentColor,
        shape = dialogShape,
        title = {
            Text(
                text = stringResource(R.string.pin_shortcut_dialog_title),
                color = accentColor.color,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Preview header: shaped shortcut icon + shortcut/parent app labels
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(popupTheme.contentColor.copy(alpha = 0.06f))
                        .border(1.dp, popupTheme.borderColor, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val bmp = previewBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = info.shortLabel,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(48.dp)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(iconShape)
                                .background(popupTheme.contentColor.copy(alpha = 0.10f))
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = labelText.trim().ifEmpty { info.shortLabel },
                            color = popupTheme.contentColor,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val parentLabel = info.parentAppLabel
                        if (!parentLabel.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = parentLabel,
                                fontSize = 12.5.sp,
                                color = popupTheme.secondaryContentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Editable custom name field honoring LocalAnimationsEnabled
                AppOutlinedTextField(
                    value = labelText,
                    onValueChange = { updated ->
                        labelText = updated.take(PinnedShortcutJsonCodec.MAX_LABEL_LENGTH)
                    },
                    singleLine = true,
                    enabled = !isSubmitting,
                    textStyle = TextStyle(color = popupTheme.contentColor, fontSize = 15.sp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accentColor.color,
                        unfocusedBorderColor = popupTheme.borderColor,
                        focusedTextColor = popupTheme.contentColor,
                        unfocusedTextColor = popupTheme.contentColor,
                        cursorColor = accentColor.color
                    ),
                    cursorColor = accentColor.color,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                // "Add to Favorites" checkbox row
                val checkboxEnabled = !isSubmitting && !favoritesFull && !alreadyInFavorites
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = checkboxEnabled) {
                            addToFavorites = !addToFavorites
                        }
                        .padding(vertical = 2.dp)
                ) {
                    Checkbox(
                        checked = alreadyInFavorites || addToFavorites,
                        onCheckedChange = { checked ->
                            if (checkboxEnabled) {
                                addToFavorites = checked
                            }
                        },
                        enabled = checkboxEnabled,
                        colors = CheckboxDefaults.colors(
                            checkedColor = accentColor.color,
                            uncheckedColor = popupTheme.secondaryContentColor,
                            checkmarkColor = buttonTextColor.color,
                            disabledCheckedColor = accentColor.color.copy(alpha = 0.45f),
                            disabledUncheckedColor = popupTheme.secondaryContentColor.copy(alpha = 0.45f)
                        )
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.pin_shortcut_add_to_favorites),
                        color = if (favoritesFull) popupTheme.secondaryContentColor else popupTheme.contentColor,
                        fontSize = 14.sp
                    )
                }

                if (favoritesFull) {
                    Text(
                        text = stringResource(R.string.pin_shortcut_favorites_full_hint),
                        color = popupTheme.secondaryContentColor,
                        fontSize = 12.sp
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = { if (!isSubmitting) onCancel() },
                enabled = !isSubmitting,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.common_cancel),
                    color = popupTheme.secondaryContentColor
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (isSubmitting) return@Button
                    isSubmitting = true
                    scope.launch {
                        onConfirm(labelText, addToFavorites)
                    }
                },
                enabled = !isSubmitting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = accentColor.color,
                    contentColor = buttonTextColor.color,
                    disabledContainerColor = accentColor.color.copy(alpha = 0.35f),
                    disabledContentColor = buttonTextColor.color.copy(alpha = 0.45f)
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.pin_shortcut_dialog_confirm),
                    fontWeight = FontWeight.Bold,
                    color = buttonTextColor.color,
                    fontSize = 14.sp
                )
            }
        }
    )
}
