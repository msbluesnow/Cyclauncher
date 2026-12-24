package dev.msbs.cyclauncher.ui.screens

import dev.msbs.cyclauncher.model.HighlightSwipe
import dev.msbs.cyclauncher.ui.theme.capsuleColor
import dev.msbs.cyclauncher.ui.theme.capsuleBorderColor
import dev.msbs.cyclauncher.LauncherViewModel
import dev.msbs.cyclauncher.HandSide
import dev.msbs.cyclauncher.SearchMethod
import dev.msbs.cyclauncher.SideAlphabetSlotMode
import dev.msbs.cyclauncher.ui.theme.AccentColor
import dev.msbs.cyclauncher.ui.theme.PopupTheme
import dev.msbs.cyclauncher.ui.theme.PrimaryTextColor
import dev.msbs.cyclauncher.icons.IconPackInfo
import dev.msbs.cyclauncher.icons.IconPackManager
import dev.msbs.cyclauncher.ui.components.AppDropdownMenu
import dev.msbs.cyclauncher.ui.components.ContributorsDialog
import dev.msbs.cyclauncher.ui.components.KeepAndroidOpenBanner
import dev.msbs.cyclauncher.ui.components.KeepAndroidOpenDialog
import dev.msbs.cyclauncher.seasonal.SeasonalGameSettingsCard
import dev.msbs.cyclauncher.seasonal.SeasonalWinterPrefs
import dev.msbs.cyclauncher.ui.components.ScreenTopBar
import dev.msbs.cyclauncher.ui.components.ShadowedIcon
import dev.msbs.cyclauncher.ui.components.TouchMarqueeText
import dev.msbs.cyclauncher.ui.components.rememberAppIconPainter
import androidx.compose.foundation.interaction.MutableInteractionSource
import dev.msbs.cyclauncher.utils.LocaleUtils
import dev.msbs.cyclauncher.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import dev.msbs.cyclauncher.ui.theme.LocalAnimationsEnabled
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Main settings screen with preferences for layout, theme, colors, backup, and community links.
 */
@Composable
fun SettingsScreen(
    viewModel: LauncherViewModel,
    enabled: Boolean = true,
    onBack: () -> Unit,
    onOpenWinterGame: () -> Unit = {}
) {
    val handSide by viewModel.handSide.collectAsState()
    val invertHighlightsSwipe by viewModel.invertHighlightsSwipe.collectAsState()
    val searchMethod by viewModel.searchMethod.collectAsState()
    val accentColor by viewModel.accentColor.collectAsState()
    val primaryTextColor by viewModel.primaryTextColor.collectAsState()
    val buttonTextColor by viewModel.buttonTextColor.collectAsState()
    val popupTheme by viewModel.popupTheme.collectAsState()
    val showShadows by viewModel.showShadows.collectAsState()
    val shadowColorOverride by viewModel.shadowColor.collectAsState()
    val hideStatusBar by viewModel.hideStatusBar.collectAsState()
    val showSearchWidgets by viewModel.showSearchWidgets.collectAsState()
    val sideAlphabetSlotMode by viewModel.sideAlphabetSlotMode.collectAsState()
    val animationsEnabled by viewModel.animationsEnabled.collectAsState()
    val marqueeEnabled by viewModel.marqueeEnabled.collectAsState()
    val hapticFeedbackEnabled by viewModel.hapticFeedbackEnabled.collectAsState()
    val monochromeHistory by viewModel.monochromeHistory.collectAsState()
    val monochromeTags by viewModel.monochromeTags.collectAsState()
    val showTagsArea by viewModel.showTagsArea.collectAsState()
    val showHistoryArea by viewModel.showHistoryArea.collectAsState()
    val compactAppMenu by viewModel.compactAppMenu.collectAsState()
    val showKeepAndroidOpenDays by viewModel.showKeepAndroidOpenDays.collectAsState()
    val isWpDark by viewModel.isWallpaperDark.collectAsState()
    val customCharMappings by viewModel.customCharMappings.collectAsState()
    val currentIsDefault by viewModel.isDefaultLauncherState.collectAsState()
    val screenScrimAlpha by viewModel.screenScrimAlpha.collectAsState()
    val screenScrimIsDark by viewModel.screenScrimIsDark.collectAsState()
    val capsuleAlpha by viewModel.capsuleAlpha.collectAsState()
    val capsuleIsDark by viewModel.capsuleIsDark.collectAsState()
    val popupAlpha by viewModel.popupAlpha.collectAsState()
    val selectedIconPack by viewModel.selectedIconPack.collectAsState()
    val installedIconPacks by viewModel.installedIconPacks.collectAsState()
    val systemIconPackPackage by viewModel.systemIconPackPackage.collectAsState()

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val mainScrollState = rememberScrollState()

    var showDefaultLauncherDialog by remember { mutableStateOf(false) }
    var pendingDefaultLauncherResult by remember { mutableStateOf(false) }
    var showAutoTagsScreen by remember { mutableStateOf(false) }
    var showCharacterMappingScreen by remember { mutableStateOf(false) }
    var showIconPackDialog by remember { mutableStateOf(false) }
    var showKeepAndroidOpenDialog by remember { mutableStateOf(false) }
    var showContributorsDialog by remember { mutableStateOf(false) }
    var showAccentColorDialog by remember { mutableStateOf(false) }
    var isRelaunching by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.resetRequest.collect {
            showCharacterMappingScreen = false
            showAutoTagsScreen = false
            showIconPackDialog = false
            showDefaultLauncherDialog = false
            showKeepAndroidOpenDialog = false
            showContributorsDialog = false
            showAccentColorDialog = false
            pendingDefaultLauncherResult = false
        }
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let { viewModel.exportTagsBackup(it) } }

    val importBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri -> uri?.let { viewModel.loadTagsBackupPreview(it) } }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && pendingDefaultLauncherResult) {
                pendingDefaultLauncherResult = false
                viewModel.updateDefaultLauncherStatus {
                    showDefaultLauncherDialog = true
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val shadow = primaryTextColor.getShadow(showShadows, shadowColorOverride)

    BackHandler(enabled = enabled && !showCharacterMappingScreen && !showAutoTagsScreen, onBack = onBack)

    if (showCharacterMappingScreen) {
        CharacterMappingScreen(
            viewModel = viewModel,
            onBack = { showCharacterMappingScreen = false }
        )
        return
    }

    if (showAutoTagsScreen) {
        AutoTagsScreen(
            viewModel = viewModel,
            onBack = {
                viewModel.dismissImportPreviews()
                showAutoTagsScreen = false
            }
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        ScreenTopBar(
            title = stringResource(R.string.settings_title),
            handSide = handSide,
            accentColor = accentColor,
            primaryTextColor = primaryTextColor,
            showShadows = showShadows,
            shadowColorOverride = shadowColorOverride,
            onBack = onBack
        )

        // Scrollable content (hoisted scrollState preserves position across subscreens)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(mainScrollState)
                .padding(horizontal = 24.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = primaryTextColor.capsuleColor(0.05f)),
                border = BorderStroke(1.dp, primaryTextColor.capsuleBorderColor(0.12f))
            ) {
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        InteractionSection(
                            handSide = handSide,
                            searchMethod = searchMethod,
                            showSearchWidgets = showSearchWidgets,
                            sideAlphabetSlotMode = sideAlphabetSlotMode,
                            accentColor = accentColor,
                            primaryTextColor = primaryTextColor,
                            buttonTextColor = buttonTextColor,
                            popupTheme = popupTheme,
                            showShadows = showShadows,
                            shadowColorOverride = shadowColorOverride,
                            shadow = shadow,
                            isWpDark = isWpDark,
                            animationsEnabled = animationsEnabled,
                            onHandSideChange = { viewModel.setHandSide(it) },
                            onSearchMethodChange = { viewModel.setSearchMethod(it) },
                            onToggleSearchWidgets = { viewModel.setShowSearchWidgets(!showSearchWidgets) },
                            onSideAlphabetSlotModeChange = { viewModel.setSideAlphabetSlotMode(it) }
                        )

                        SettingsDivider(primaryTextColor, top = 8.dp, bottom = 5.dp)

                        StatusBarAndAnimationsSection(
                            highlightSwipe = HighlightSwipe.forHand(handSide, invertHighlightsSwipe),
                            invertHighlightsSwipe = invertHighlightsSwipe,
                            onInvertHighlightsSwipeChange = viewModel::setInvertHighlightsSwipe,
                            hideStatusBar = hideStatusBar,
                            animationsEnabled = animationsEnabled,
                            marqueeEnabled = marqueeEnabled,
                            hapticFeedbackEnabled = hapticFeedbackEnabled,
                            monochromeHistory = monochromeHistory,
                            monochromeTags = monochromeTags,
                            showTagsArea = showTagsArea,
                            showHistoryArea = showHistoryArea,
                            compactAppMenu = compactAppMenu,
                            accentColor = accentColor,
                            primaryTextColor = primaryTextColor,
                            popupTheme = popupTheme,
                            showShadows = showShadows,
                            shadowColorOverride = shadowColorOverride,
                            shadow = shadow,
                            onToggleStatusBar = { viewModel.setHideStatusBar(!hideStatusBar) },
                            onAnimationsChange = { viewModel.setAnimationsEnabled(it) },
                            onMarqueeChange = { viewModel.setMarqueeEnabled(it) },
                            onHapticFeedbackChange = { viewModel.setHapticFeedbackEnabled(it) },
                            onMonochromeHistoryChange = { viewModel.setMonochromeHistory(it) },
                            onMonochromeTagsChange = { viewModel.setMonochromeTags(it) },
                            onShowTagsAreaChange = { viewModel.setShowTagsArea(it) },
                            onShowHistoryAreaChange = { viewModel.setShowHistoryArea(it) },
                            onCompactAppMenuChange = { viewModel.setCompactAppMenu(it) }
                        )

                        SettingsDivider(primaryTextColor, top = 5.dp, bottom = 8.dp)

                        MappingAndIconPackSection(
                            customCharMappings = customCharMappings,
                            selectedIconPack = selectedIconPack,
                            installedIconPacks = installedIconPacks,
                            systemIconPackPackage = systemIconPackPackage,
                            accentColor = accentColor,
                            primaryTextColor = primaryTextColor,
                            showShadows = showShadows,
                            shadowColorOverride = shadowColorOverride,
                            shadow = shadow,
                            onOpenCharacterMapping = { showCharacterMappingScreen = true },
                            onOpenIconPackDialog = {
                                viewModel.reloadInstalledIconPacks()
                                showIconPackDialog = true
                            }
                        )

                        SettingsDivider(primaryTextColor)

                        ThemeAndColorsSection(
                            accentColor = accentColor,
                            primaryTextColor = primaryTextColor,
                            buttonTextColor = buttonTextColor,
                            shadowColorOverride = shadowColorOverride,
                            popupTheme = popupTheme,
                            showShadows = showShadows,
                            isWpDark = isWpDark,
                            animationsEnabled = animationsEnabled,
                            shadow = shadow,
                            screenScrimAlpha = screenScrimAlpha,
                            screenScrimIsDark = screenScrimIsDark,
                            capsuleAlpha = capsuleAlpha,
                            capsuleIsDark = capsuleIsDark,
                            popupAlpha = popupAlpha,
                            onScrimAlphaChange = { value, persist -> viewModel.setScreenScrimAlpha(value, persist) },
                            onScrimIsDarkChange = { viewModel.setScreenScrimIsDark(it) },
                            onCapsuleAlphaChange = { value, persist -> viewModel.setCapsuleAlpha(value, persist) },
                            onCapsuleIsDarkChange = { viewModel.setCapsuleIsDark(it) },
                            onPopupAlphaChange = { value, persist -> viewModel.setPopupAlpha(value, persist) },
                            onOpenAccentColorDialog = { showAccentColorDialog = true },
                            onShadowsChange = { viewModel.setShowShadows(it) },
                            onShadowColorChange = { viewModel.setShadowColor(it) },
                            onPrimaryTextColorChange = { viewModel.setPrimaryTextColor(it) },
                            onButtonTextColorChange = { viewModel.setButtonTextColor(it) },
                            onPopupThemeChange = { viewModel.setPopupTheme(it) },
                            onAutoMatchColors = {
                                val currentWpDark = isWpDark
                                val isLightAccent = accentColor.color.luminance() > 0.5f
                                val targetMainColor =
                                    if (currentWpDark) PrimaryTextColor.WHITE else PrimaryTextColor.BLACK
                                val targetShadowColor =
                                    if (targetMainColor == PrimaryTextColor.BLACK) PrimaryTextColor.WHITE else PrimaryTextColor.BLACK
                                val targetBtnText =
                                    if (isLightAccent) PrimaryTextColor.BLACK else PrimaryTextColor.WHITE
                                val targetPopupTheme =
                                    if (targetBtnText == PrimaryTextColor.BLACK) PopupTheme.DARK else PopupTheme.LIGHT

                                viewModel.setPrimaryTextColor(targetMainColor)
                                viewModel.setShadowColor(targetShadowColor)
                                viewModel.setButtonTextColor(targetBtnText)
                                viewModel.setPopupTheme(targetPopupTheme)
                                val targetDark = targetMainColor != PrimaryTextColor.BLACK
                                viewModel.setScreenScrimIsDark(targetDark)
                                viewModel.setCapsuleIsDark(targetDark)
                            }
                        )

                        SettingsDivider(primaryTextColor)

                        BackupAndTagsSection(
                            accentColor = accentColor,
                            primaryTextColor = primaryTextColor,
                            showShadows = showShadows,
                            shadowColorOverride = shadowColorOverride,
                            shadow = shadow,
                            onExportBackup = { exportBackupLauncher.launch("cyclauncher_backup.json") },
                            onImportBackup = {
                                viewModel.dismissImportPreviews()
                                importBackupLauncher.launch("*/*")
                            },
                            onOpenAutoTags = { showAutoTagsScreen = true }
                        )

                        SettingsDivider(primaryTextColor)

                        DefaultLauncherAndRelaunchRow(
                            isDefault = currentIsDefault,
                            accentColor = accentColor,
                            primaryTextColor = primaryTextColor,
                            showShadows = showShadows,
                            shadowColorOverride = shadowColorOverride,
                            onDefaultClick = {
                                pendingDefaultLauncherResult = true
                                viewModel.openDefaultLauncherSettings(context)
                            },
                            onRelaunchClick = {
                                if (!isRelaunching) {
                                    isRelaunching = true
                                    coroutineScope.launch {
                                        withContext(Dispatchers.IO) {
                                            viewModel.flushPendingPersistence()
                                        }
                                        val pm = context.packageManager
                                        val intent = pm.getLaunchIntentForPackage(context.packageName)
                                        if (intent != null) {
                                            val mainIntent = Intent.makeRestartActivityTask(intent.component)
                                            context.startActivity(mainIntent)
                                            Runtime.getRuntime().exit(0)
                                        } else {
                                            isRelaunching = false
                                        }
                                    }
                                }
                            }
                        )

                        SettingsDivider(primaryTextColor)

                        val tutorialBtnSource = remember { MutableInteractionSource() }
                        Button(
                            onClick = {
                                viewModel.startTutorial()
                                onBack()
                            },
                            interactionSource = tutorialBtnSource,
                            colors = ButtonDefaults.buttonColors(containerColor = accentColor.color),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 46.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.School,
                                contentDescription = null,
                                tint = buttonTextColor.color,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            TouchMarqueeText(
                                text = stringResource(R.string.settings_tutorial),
                                color = buttonTextColor.color,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                interactionSource = tutorialBtnSource
                            )
                        }

                        SettingsDivider(primaryTextColor)

                        SupportAndCommunitySection(
                            accentColor = accentColor,
                            primaryTextColor = primaryTextColor,
                            showShadows = showShadows,
                            shadowColorOverride = shadowColorOverride,
                            shadow = shadow,
                            onGitHubClick = { viewModel.openGitHubPage() },
                            onDiscordClick = { viewModel.openDiscordPage() },
                            onContributorsClick = { showContributorsDialog = true },
                            onSupportClick = { viewModel.openSupportPage() }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            KeepAndroidOpenBanner(
                accentColor = accentColor,
                primaryTextColor = primaryTextColor,
                popupTheme = popupTheme,
                showShadows = showShadows,
                showDaysCount = showKeepAndroidOpenDays,
                onToggleShowDaysCount = { viewModel.setShowKeepAndroidOpenDays(!showKeepAndroidOpenDays) },
                onLearnMoreClick = { showKeepAndroidOpenDialog = true },
                onWebsiteClick = { viewModel.openKeepAndroidOpenPage() }
            )

            if (SeasonalWinterPrefs.isWithinSeasonalWindow()) {
                Spacer(modifier = Modifier.height(10.dp))

                val bestWinterScore by SeasonalWinterPrefs.bestScore.collectAsState()
                val isSnowflakeHidden by SeasonalWinterPrefs.isSnowflakeHidden.collectAsState()
                SeasonalGameSettingsCard(
                    bestScore = bestWinterScore,
                    isSnowflakeHidden = isSnowflakeHidden,
                    isActive = enabled,
                    accentColor = accentColor,
                    primaryTextColor = primaryTextColor,
                    popupTheme = popupTheme,
                    showShadows = showShadows,
                    shadow = shadow,
                    onRestoreSnowflake = { SeasonalWinterPrefs.setSnowflakeHidden(context, false) },
                    onPlayClick = onOpenWinterGame
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            SettingsVersionText(
                primaryTextColor = primaryTextColor,
                shadow = shadow
            )

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showKeepAndroidOpenDialog) {
        KeepAndroidOpenDialog(
            popupTheme = popupTheme,
            accentColor = accentColor,
            onDismiss = { showKeepAndroidOpenDialog = false },
            onOpenWebsite = { viewModel.openKeepAndroidOpenPage() }
        )
    }

    if (showContributorsDialog) {
        ContributorsDialog(
            popupTheme = popupTheme,
            accentColor = accentColor,
            buttonTextColor = buttonTextColor,
            onOpenProfile = { viewModel.openGitHubProfile(it) },
            onOpenContribute = { viewModel.openContributePage() },
            onDismiss = { showContributorsDialog = false }
        )
    }

    if (showIconPackDialog) {
        IconPackSelectionDialog(
            installedIconPacks = installedIconPacks,
            selectedPackageName = selectedIconPack,
            systemPackPkg = systemIconPackPackage,
            accentColor = accentColor,
            popupTheme = popupTheme,
            onSelect = { viewModel.setIconPack(it) },
            onDismiss = { showIconPackDialog = false }
        )
    }

    if (showAccentColorDialog) {
        AccentColorDialog(
            selectedColor = accentColor,
            popupTheme = popupTheme,
            isWallpaperDark = isWpDark,
            onDismiss = { showAccentColorDialog = false },
            onSelect = {
                viewModel.setAccentColor(it)
                showAccentColorDialog = false
            }
        )
    }

    if (showDefaultLauncherDialog) {
        val defaultLauncherDialogShape = RoundedCornerShape(20.dp)
        AlertDialog(
            onDismissRequest = { showDefaultLauncherDialog = false },
            modifier = Modifier.border(1.dp, popupTheme.borderColor, defaultLauncherDialogShape),
            tonalElevation = 0.dp,
            title = { Text(stringResource(R.string.settings_default_launcher_title), color = accentColor.color) },
            text = {
                Text(
                    if (currentIsDefault) stringResource(R.string.settings_default_launcher_success) else stringResource(R.string.settings_default_launcher_failed),
                    color = popupTheme.contentColor
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (!currentIsDefault) {
                        pendingDefaultLauncherResult = true
                        showDefaultLauncherDialog = false
                        viewModel.openDefaultLauncherSettings(context)
                    } else {
                        showDefaultLauncherDialog = false
                    }
                }) {
                    Text(if (currentIsDefault) stringResource(R.string.settings_default_launcher_great) else stringResource(R.string.settings_default_launcher_set), color = accentColor.color)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDefaultLauncherDialog = false }) {
                    Text(
                        stringResource(R.string.common_cancel),
                        color = popupTheme.secondaryContentColor
                    )
                }
            },
            containerColor = popupTheme.solidBackgroundColor,
            textContentColor = popupTheme.contentColor,
            shape = defaultLauncherDialogShape
        )
    }
}

/**
 * Common horizontal divider with unified padding inside settings cards.
 */
@Composable
private fun SettingsDivider(
    primaryTextColor: PrimaryTextColor,
    top: Dp = 8.dp,
    bottom: Dp = 8.dp
) {
    HorizontalDivider(
        color = primaryTextColor.color.copy(alpha = 0.08f),
        modifier = Modifier.padding(top = top, bottom = bottom)
    )
}

/**
 * Animated circular action or toggle button with shadow support.
 */
@Composable
private fun CircleActionButton(
    icon: ImageVector,
    isSelected: Boolean,
    contentDescription: String?,
    accentColor: AccentColor,
    primaryTextColor: PrimaryTextColor,
    selectedIconTint: Color,
    showShadows: Boolean,
    animationsEnabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val unselectedBg = primaryTextColor.capsuleColor(0.08f, isNested = true)
    val unselectedBorder = primaryTextColor.capsuleBorderColor(0.15f)

    val buttonBg by animateColorAsState(
        targetValue = if (isSelected) accentColor.color else unselectedBg,
        animationSpec = if (animationsEnabled) spring() else snap(),
        label = "circleBtnBg"
    )
    val buttonBorderColor by animateColorAsState(
        targetValue = if (isSelected) accentColor.color else unselectedBorder,
        animationSpec = if (animationsEnabled) spring() else snap(),
        label = "circleBtnBorderColor"
    )
    val iconTint by animateColorAsState(
        targetValue = if (isSelected) selectedIconTint else primaryTextColor.color,
        animationSpec = if (animationsEnabled) spring() else snap(),
        label = "circleBtnIconTint"
    )

    Box(
        modifier = modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(buttonBg)
            .border(BorderStroke(1.dp, buttonBorderColor), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (!isSelected && showShadows) {
            val shadowTint = primaryTextColor.getShadowColor()
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = shadowTint.copy(alpha = 0.35f),
                modifier = Modifier.size(16.dp).offset(1.dp, 1.dp)
            )
        }
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(16.dp)
        )
    }
}

/**
 * Section for Hand Side, Search Method, Search Widget visibility, and Side Slot mode.
 */
@Composable
private fun InteractionSection(
    handSide: HandSide,
    searchMethod: SearchMethod,
    showSearchWidgets: Boolean,
    sideAlphabetSlotMode: SideAlphabetSlotMode,
    accentColor: AccentColor,
    primaryTextColor: PrimaryTextColor,
    buttonTextColor: PrimaryTextColor,
    popupTheme: PopupTheme,
    showShadows: Boolean,
    shadowColorOverride: PrimaryTextColor?,
    shadow: Shadow?,
    isWpDark: Boolean,
    animationsEnabled: Boolean,
    onHandSideChange: (HandSide) -> Unit,
    onSearchMethodChange: (SearchMethod) -> Unit,
    onToggleSearchWidgets: () -> Unit,
    onSideAlphabetSlotModeChange: (SideAlphabetSlotMode) -> Unit
) {
    val haptic = LocalHapticFeedback.current

    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1.1f)
        ) {
            ShadowedIcon(
                imageVector = Icons.Outlined.PanTool,
                tint = primaryTextColor.color.copy(alpha = 0.7f),
                size = 20.dp,
                showShadows = showShadows,
                primaryTextColor = primaryTextColor,
                shadowColorOverride = shadowColorOverride
            )
            Spacer(modifier = Modifier.width(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HandArrowButton(
                    icon = Icons.AutoMirrored.Outlined.ArrowBack,
                    isSelected = handSide == HandSide.LEFT,
                    contentDescription = stringResource(R.string.settings_hand_left),
                    accentColor = accentColor,
                    primaryTextColor = primaryTextColor,
                    buttonTextColor = buttonTextColor,
                    showShadows = showShadows,
                    animationsEnabled = animationsEnabled,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onHandSideChange(HandSide.LEFT)
                    }
                )
                HandArrowButton(
                    icon = Icons.AutoMirrored.Outlined.ArrowForward,
                    isSelected = handSide == HandSide.RIGHT,
                    contentDescription = stringResource(R.string.settings_hand_right),
                    accentColor = accentColor,
                    primaryTextColor = primaryTextColor,
                    buttonTextColor = buttonTextColor,
                    showShadows = showShadows,
                    animationsEnabled = animationsEnabled,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onHandSideChange(HandSide.RIGHT)
                    }
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
            modifier = Modifier.weight(1f)
        ) {
            ShadowedIcon(
                imageVector = Icons.Outlined.Search,
                tint = primaryTextColor.color.copy(alpha = 0.7f),
                size = 20.dp,
                showShadows = showShadows,
                primaryTextColor = primaryTextColor,
                shadowColorOverride = shadowColorOverride
            )
            Spacer(modifier = Modifier.width(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SearchMethodIconOption(
                    isHorizontal = true,
                    isSelected = searchMethod == SearchMethod.WHEEL,
                    accentColor = accentColor,
                    primaryTextColor = primaryTextColor,
                    handSide = handSide,
                    onClick = { onSearchMethodChange(SearchMethod.WHEEL) }
                )

                SearchMethodIconOption(
                    isHorizontal = false,
                    isSelected = searchMethod == SearchMethod.SIDE_ALPHABET,
                    accentColor = accentColor,
                    primaryTextColor = primaryTextColor,
                    handSide = handSide,
                    onClick = { onSearchMethodChange(SearchMethod.SIDE_ALPHABET) }
                )
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(0.95f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ShadowedIcon(
                    imageVector = Icons.Outlined.Search,
                    tint = primaryTextColor.color,
                    size = 16.dp,
                    showShadows = showShadows,
                    primaryTextColor = primaryTextColor,
                    shadowColorOverride = shadowColorOverride
                )
                TouchMarqueeText(
                    text = stringResource(R.string.widget_title),
                    color = primaryTextColor.color,
                    style = TextStyle(shadow = shadow, fontSize = 13.5.sp),
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
            val widgetIcon = if (showSearchWidgets) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff
            val widgetTint = if (showSearchWidgets) accentColor.color else primaryTextColor.color.copy(alpha = 0.5f)
            IconButton(
                onClick = onToggleSearchWidgets,
                modifier = Modifier.size(36.dp)
            ) {
                ShadowedIcon(
                    imageVector = widgetIcon,
                    contentDescription = stringResource(R.string.settings_toggle_search_widgets),
                    tint = widgetTint,
                    size = 22.dp,
                    showShadows = showShadows,
                    primaryTextColor = primaryTextColor,
                    shadowColorOverride = shadowColorOverride
                )
            }
        }

        Row(
            modifier = Modifier.weight(1.05f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TouchMarqueeText(
                text = stringResource(R.string.settings_side_slot),
                color = primaryTextColor.color,
                style = TextStyle(shadow = shadow, fontSize = 13.5.sp),
                modifier = Modifier.weight(1f, fill = false)
            )
            var expanded by remember { mutableStateOf(false) }
            val (currentIcon, currentLabelRes) = when (sideAlphabetSlotMode) {
                SideAlphabetSlotMode.HISTORY -> Pair(Icons.Outlined.History, R.string.settings_side_slot_history)
                SideAlphabetSlotMode.WIDGET -> Pair(Icons.Outlined.Widgets, R.string.settings_side_slot_widget)
                SideAlphabetSlotMode.DISABLED -> Pair(Icons.Outlined.VisibilityOff, R.string.settings_side_slot_disabled)
            }
            Box {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(primaryTextColor.capsuleColor(0.08f, isNested = true))
                        .border(1.dp, primaryTextColor.capsuleBorderColor(0.18f), RoundedCornerShape(8.dp))
                        .clickable { expanded = true }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = currentIcon,
                        contentDescription = stringResource(currentLabelRes),
                        tint = if (sideAlphabetSlotMode == SideAlphabetSlotMode.DISABLED) {
                            primaryTextColor.color.copy(alpha = 0.5f)
                        } else {
                            accentColor.color
                        },
                        modifier = Modifier.size(16.dp)
                    )
                    Icon(
                        imageVector = Icons.Outlined.ArrowDropDown,
                        contentDescription = stringResource(R.string.settings_select_side_slot_mode),
                        tint = primaryTextColor.color.copy(alpha = 0.7f),
                        modifier = Modifier.size(18.dp)
                    )
                }

                AppDropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                    shape = RoundedCornerShape(14.dp),
                    containerColor = popupTheme.solidBackgroundColor,
                    border = BorderStroke(1.dp, popupTheme.borderColor),
                    shadowElevation = 8.dp
                ) {
                    listOf(
                        SideAlphabetSlotMode.HISTORY,
                        SideAlphabetSlotMode.WIDGET,
                        SideAlphabetSlotMode.DISABLED
                    ).forEach { mode ->
                        val isSelected = sideAlphabetSlotMode == mode
                        val (modeIcon, modeLabelRes) = when (mode) {
                            SideAlphabetSlotMode.HISTORY -> Pair(Icons.Outlined.History, R.string.settings_side_slot_history)
                            SideAlphabetSlotMode.WIDGET -> Pair(Icons.Outlined.Widgets, R.string.settings_side_slot_widget)
                            SideAlphabetSlotMode.DISABLED -> Pair(Icons.Outlined.VisibilityOff, R.string.settings_side_slot_disabled)
                        }
                        DropdownMenuItem(
                            text = {
                                TouchMarqueeText(
                                    text = stringResource(modeLabelRes),
                                    color = if (isSelected) accentColor.color else popupTheme.contentColor,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 14.sp
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = modeIcon,
                                    contentDescription = null,
                                    tint = if (mode == SideAlphabetSlotMode.DISABLED) {
                                        popupTheme.contentColor.copy(alpha = 0.5f)
                                    } else {
                                        if (isSelected) accentColor.color else popupTheme.contentColor.copy(alpha = 0.7f)
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            trailingIcon = if (isSelected) {
                                {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = null,
                                        tint = accentColor.color,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            } else null,
                            onClick = {
                                onSideAlphabetSlotModeChange(mode)
                                expanded = false
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CrossedOutIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    tint: Color,
    modifier: Modifier = Modifier,
    crossColor: Color = tint
) {
    Icon(
        imageVector = imageVector,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier.drawWithContent {
            drawContent()
            val strokeWidth = 1.75.dp.toPx()
            drawLine(
                color = crossColor,
                start = Offset(size.width * 0.15f, size.height * 0.15f),
                end = Offset(size.width * 0.85f, size.height * 0.85f),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round
            )
        }
    )
}

/**
 * Section for Status Bar, visibility/display menus, motion/haptics toggles, and language.
 */
@Composable
private fun StatusBarAndAnimationsSection(
    highlightSwipe: HighlightSwipe,
    invertHighlightsSwipe: Boolean,
    onInvertHighlightsSwipeChange: (Boolean) -> Unit,
    hideStatusBar: Boolean,
    animationsEnabled: Boolean,
    marqueeEnabled: Boolean,
    hapticFeedbackEnabled: Boolean,
    monochromeHistory: Boolean,
    monochromeTags: Boolean,
    showTagsArea: Boolean,
    showHistoryArea: Boolean,
    compactAppMenu: Boolean,
    accentColor: AccentColor,
    primaryTextColor: PrimaryTextColor,
    popupTheme: PopupTheme,
    showShadows: Boolean,
    shadowColorOverride: PrimaryTextColor?,
    shadow: Shadow?,
    onToggleStatusBar: () -> Unit,
    onAnimationsChange: (Boolean) -> Unit,
    onMarqueeChange: (Boolean) -> Unit,
    onHapticFeedbackChange: (Boolean) -> Unit,
    onMonochromeHistoryChange: (Boolean) -> Unit,
    onMonochromeTagsChange: (Boolean) -> Unit,
    onShowTagsAreaChange: (Boolean) -> Unit,
    onShowHistoryAreaChange: (Boolean) -> Unit,
    onCompactAppMenuChange: (Boolean) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Row 1: Status Bar | Main Screen
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TouchMarqueeText(
                    text = stringResource(R.string.settings_status_bar),
                    color = primaryTextColor.color,
                    style = TextStyle(shadow = shadow, fontSize = 13.5.sp),
                    modifier = Modifier.weight(1f, fill = false)
                )
                val visibilityIcon =
                    if (hideStatusBar) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility
                val statusBarTint =
                    if (hideStatusBar) primaryTextColor.color.copy(alpha = 0.5f) else accentColor.color
                IconButton(
                    onClick = onToggleStatusBar,
                    modifier = Modifier.size(32.dp)
                ) {
                    ShadowedIcon(
                        imageVector = visibilityIcon,
                        contentDescription = stringResource(R.string.settings_toggle_status_bar),
                        tint = statusBarTint,
                        size = 20.dp,
                        showShadows = showShadows,
                        primaryTextColor = primaryTextColor,
                        shadowColorOverride = shadowColorOverride
                    )
                }
            }

            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TouchMarqueeText(
                    text = stringResource(R.string.settings_main_screen),
                    color = primaryTextColor.color,
                    style = TextStyle(shadow = shadow, fontSize = 13.5.sp),
                    modifier = Modifier.weight(1f, fill = false)
                )

                var mainScreenExpanded by remember { mutableStateOf(false) }

                Box {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(primaryTextColor.capsuleColor(0.08f, isNested = true))
                            .border(1.dp, primaryTextColor.capsuleBorderColor(0.18f), RoundedCornerShape(8.dp))
                            .clickable { mainScreenExpanded = true }
                            .padding(horizontal = 7.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (showHistoryArea && showTagsArea) {
                            Icon(
                                imageVector = Icons.Outlined.Visibility,
                                contentDescription = stringResource(R.string.settings_main_screen_all_visible),
                                tint = primaryTextColor.color.copy(alpha = 0.5f),
                                modifier = Modifier.size(16.dp)
                            )
                        } else {
                            if (!showHistoryArea) {
                                CrossedOutIcon(
                                    imageVector = Icons.Outlined.History,
                                    contentDescription = stringResource(R.string.settings_hide_history_desc),
                                    tint = accentColor.color,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            if (!showTagsArea) {
                                CrossedOutIcon(
                                    imageVector = Icons.Outlined.Folder,
                                    contentDescription = stringResource(R.string.settings_hide_tags_desc),
                                    tint = accentColor.color,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Outlined.ArrowDropDown,
                            contentDescription = stringResource(R.string.settings_main_screen_options),
                            tint = primaryTextColor.color.copy(alpha = 0.7f),
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    AppDropdownMenu(
                        expanded = mainScreenExpanded,
                        onDismissRequest = { mainScreenExpanded = false },
                        shape = RoundedCornerShape(14.dp),
                        containerColor = popupTheme.solidBackgroundColor,
                        border = BorderStroke(1.dp, popupTheme.borderColor),
                        shadowElevation = 8.dp
                    ) {
                        DropdownMenuItem(
                            text = {
                                TouchMarqueeText(
                                    text = stringResource(R.string.settings_monochrome_history),
                                    color = if (showHistoryArea) accentColor.color else popupTheme.contentColor,
                                    fontWeight = if (showHistoryArea) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 14.sp
                                )
                            },
                            leadingIcon = {
                                if (showHistoryArea) {
                                    Icon(
                                        imageVector = Icons.Outlined.History,
                                        contentDescription = null,
                                        tint = accentColor.color,
                                        modifier = Modifier.size(20.dp)
                                    )
                                } else {
                                    CrossedOutIcon(
                                        imageVector = Icons.Outlined.History,
                                        contentDescription = null,
                                        tint = popupTheme.contentColor.copy(alpha = 0.5f),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            },
                            trailingIcon = if (showHistoryArea) {
                                {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = null,
                                        tint = accentColor.color,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            } else null,
                            onClick = {
                                onShowHistoryAreaChange(!showHistoryArea)
                            }
                        )

                        DropdownMenuItem(
                            text = {
                                TouchMarqueeText(
                                    text = stringResource(R.string.settings_monochrome_tags),
                                    color = if (showTagsArea) accentColor.color else popupTheme.contentColor,
                                    fontWeight = if (showTagsArea) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 14.sp
                                )
                            },
                            leadingIcon = {
                                if (showTagsArea) {
                                    Icon(
                                        imageVector = Icons.Outlined.Folder,
                                        contentDescription = null,
                                        tint = accentColor.color,
                                        modifier = Modifier.size(20.dp)
                                    )
                                } else {
                                    CrossedOutIcon(
                                        imageVector = Icons.Outlined.Folder,
                                        contentDescription = null,
                                        tint = popupTheme.contentColor.copy(alpha = 0.5f),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            },
                            trailingIcon = if (showTagsArea) {
                                {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = null,
                                        tint = accentColor.color,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            } else null,
                            onClick = {
                                onShowTagsAreaChange(!showTagsArea)
                            }
                        )

                        val swipeRight = highlightSwipe == HighlightSwipe.RIGHT
                        DropdownMenuItem(
                            modifier = Modifier.semantics {
                                role = Role.Checkbox
                                toggleableState = ToggleableState(invertHighlightsSwipe)
                            },
                            text = {
                                TouchMarqueeText(
                                    text = stringResource(R.string.settings_invert_highlights_swipe),
                                    color = if (invertHighlightsSwipe) accentColor.color else popupTheme.contentColor,
                                    fontWeight = if (invertHighlightsSwipe) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 14.sp
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (swipeRight) Icons.Outlined.East else Icons.Outlined.West,
                                    contentDescription = stringResource(
                                        if (swipeRight) R.string.tutorial_step4_right else R.string.tutorial_step4_left
                                    ),
                                    tint = if (invertHighlightsSwipe) accentColor.color else popupTheme.contentColor.copy(alpha = 0.7f),
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            trailingIcon = if (invertHighlightsSwipe) {
                                {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = null,
                                        tint = accentColor.color,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            } else null,
                            onClick = { onInvertHighlightsSwipeChange(!invertHighlightsSwipe) }
                        )
                    }
                }
            }
        }

        // Row 2: Animations | Monochrome
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TouchMarqueeText(
                    text = stringResource(R.string.settings_animations),
                    color = primaryTextColor.color,
                    style = TextStyle(shadow = shadow, fontSize = 13.5.sp),
                    modifier = Modifier.weight(1f, fill = false)
                )
                Switch(
                    checked = animationsEnabled,
                    onCheckedChange = onAnimationsChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = accentColor.color,
                        checkedTrackColor = accentColor.color.copy(alpha = 0.45f),
                        checkedBorderColor = accentColor.color.copy(alpha = 0.80f),
                        uncheckedThumbColor = accentColor.color.copy(alpha = 0.65f),
                        uncheckedTrackColor = accentColor.color.copy(alpha = 0.12f),
                        uncheckedBorderColor = accentColor.color.copy(alpha = 0.35f)
                    )
                )
            }

            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TouchMarqueeText(
                    text = stringResource(R.string.settings_monochrome),
                    color = primaryTextColor.color,
                    style = TextStyle(shadow = shadow, fontSize = 13.5.sp),
                    modifier = Modifier.weight(1f, fill = false)
                )

                var monochromeExpanded by remember { mutableStateOf(false) }

                Box {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(primaryTextColor.capsuleColor(0.08f, isNested = true))
                            .border(1.dp, primaryTextColor.capsuleBorderColor(0.18f), RoundedCornerShape(8.dp))
                            .clickable { monochromeExpanded = true }
                            .padding(horizontal = 7.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (!monochromeHistory && !monochromeTags) {
                            Icon(
                                imageVector = Icons.Outlined.VisibilityOff,
                                contentDescription = stringResource(R.string.settings_monochrome_disabled),
                                tint = primaryTextColor.color.copy(alpha = 0.5f),
                                modifier = Modifier.size(16.dp)
                            )
                        } else {
                            if (monochromeHistory) {
                                Icon(
                                    imageVector = Icons.Outlined.History,
                                    contentDescription = stringResource(R.string.settings_monochrome_history_desc),
                                    tint = accentColor.color,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            if (monochromeTags) {
                                Icon(
                                    imageVector = Icons.Outlined.Folder,
                                    contentDescription = stringResource(R.string.settings_monochrome_tags_desc),
                                    tint = accentColor.color,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Outlined.ArrowDropDown,
                            contentDescription = stringResource(R.string.settings_monochrome_options),
                            tint = primaryTextColor.color.copy(alpha = 0.7f),
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    AppDropdownMenu(
                        expanded = monochromeExpanded,
                        onDismissRequest = { monochromeExpanded = false },
                        shape = RoundedCornerShape(14.dp),
                        containerColor = popupTheme.solidBackgroundColor,
                        border = BorderStroke(1.dp, popupTheme.borderColor),
                        shadowElevation = 8.dp
                    ) {
                        DropdownMenuItem(
                            text = {
                                TouchMarqueeText(
                                    text = stringResource(R.string.settings_monochrome_history),
                                    color = if (monochromeHistory) accentColor.color else popupTheme.contentColor,
                                    fontWeight = if (monochromeHistory) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 14.sp
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.History,
                                    contentDescription = null,
                                    tint = if (monochromeHistory) accentColor.color else popupTheme.contentColor.copy(alpha = 0.7f),
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            trailingIcon = if (monochromeHistory) {
                                {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = null,
                                        tint = accentColor.color,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            } else null,
                            onClick = {
                                onMonochromeHistoryChange(!monochromeHistory)
                            }
                        )

                        DropdownMenuItem(
                            text = {
                                TouchMarqueeText(
                                    text = stringResource(R.string.settings_monochrome_tags),
                                    color = if (monochromeTags) accentColor.color else popupTheme.contentColor,
                                    fontWeight = if (monochromeTags) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 14.sp
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Folder,
                                    contentDescription = null,
                                    tint = if (monochromeTags) accentColor.color else popupTheme.contentColor.copy(alpha = 0.7f),
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            trailingIcon = if (monochromeTags) {
                                {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = null,
                                        tint = accentColor.color,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            } else null,
                            onClick = {
                                onMonochromeTagsChange(!monochromeTags)
                            }
                        )
                    }
                }
            }
        }

        // Row 3: Marquee Text | App Menu
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TouchMarqueeText(
                    text = stringResource(R.string.settings_marquee),
                    color = primaryTextColor.color,
                    style = TextStyle(shadow = shadow, fontSize = 13.5.sp),
                    modifier = Modifier.weight(1f, fill = false)
                )
                Switch(
                    checked = marqueeEnabled,
                    onCheckedChange = onMarqueeChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = accentColor.color,
                        checkedTrackColor = accentColor.color.copy(alpha = 0.45f),
                        checkedBorderColor = accentColor.color.copy(alpha = 0.80f),
                        uncheckedThumbColor = accentColor.color.copy(alpha = 0.65f),
                        uncheckedTrackColor = accentColor.color.copy(alpha = 0.12f),
                        uncheckedBorderColor = accentColor.color.copy(alpha = 0.35f)
                    )
                )
            }

            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TouchMarqueeText(
                    text = stringResource(R.string.settings_app_menu),
                    color = primaryTextColor.color,
                    style = TextStyle(shadow = shadow, fontSize = 13.5.sp),
                    modifier = Modifier.weight(1f, fill = false)
                )

                var appMenuExpanded by remember { mutableStateOf(false) }

                Box {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(primaryTextColor.capsuleColor(0.08f, isNested = true))
                            .border(1.dp, primaryTextColor.capsuleBorderColor(0.18f), RoundedCornerShape(8.dp))
                            .clickable { appMenuExpanded = true }
                            .padding(horizontal = 7.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (compactAppMenu) Icons.Outlined.ViewColumn else Icons.AutoMirrored.Outlined.ViewList,
                            contentDescription = stringResource(
                                if (compactAppMenu) R.string.settings_app_menu_compact else R.string.settings_app_menu_expanded
                            ),
                            tint = accentColor.color,
                            modifier = Modifier.size(16.dp)
                        )
                        Icon(
                            imageVector = Icons.Outlined.ArrowDropDown,
                            contentDescription = stringResource(R.string.settings_app_menu_options),
                            tint = primaryTextColor.color.copy(alpha = 0.7f),
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    AppDropdownMenu(
                        expanded = appMenuExpanded,
                        onDismissRequest = { appMenuExpanded = false },
                        shape = RoundedCornerShape(14.dp),
                        containerColor = popupTheme.solidBackgroundColor,
                        border = BorderStroke(1.dp, popupTheme.borderColor),
                        shadowElevation = 8.dp
                    ) {
                        DropdownMenuItem(
                            text = {
                                TouchMarqueeText(
                                    text = stringResource(R.string.settings_app_menu_expanded),
                                    color = if (!compactAppMenu) accentColor.color else popupTheme.contentColor,
                                    fontWeight = if (!compactAppMenu) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 14.sp
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.ViewList,
                                    contentDescription = null,
                                    tint = if (!compactAppMenu) accentColor.color else popupTheme.contentColor.copy(alpha = 0.7f),
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            trailingIcon = if (!compactAppMenu) {
                                {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = null,
                                        tint = accentColor.color,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            } else null,
                            onClick = {
                                onCompactAppMenuChange(false)
                                appMenuExpanded = false
                            }
                        )

                        DropdownMenuItem(
                            text = {
                                TouchMarqueeText(
                                    text = stringResource(R.string.settings_app_menu_compact),
                                    color = if (compactAppMenu) accentColor.color else popupTheme.contentColor,
                                    fontWeight = if (compactAppMenu) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 14.sp
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.ViewColumn,
                                    contentDescription = null,
                                    tint = if (compactAppMenu) accentColor.color else popupTheme.contentColor.copy(alpha = 0.7f),
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            trailingIcon = if (compactAppMenu) {
                                {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = null,
                                        tint = accentColor.color,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            } else null,
                            onClick = {
                                onCompactAppMenuChange(true)
                                appMenuExpanded = false
                            }
                        )
                    }
                }
            }
        }

        // Row 4: Haptics | Language
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TouchMarqueeText(
                    text = stringResource(R.string.settings_haptics),
                    color = primaryTextColor.color,
                    style = TextStyle(shadow = shadow, fontSize = 13.5.sp),
                    modifier = Modifier.weight(1f, fill = false)
                )
                Switch(
                    checked = hapticFeedbackEnabled,
                    onCheckedChange = onHapticFeedbackChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = accentColor.color,
                        checkedTrackColor = accentColor.color.copy(alpha = 0.45f),
                        checkedBorderColor = accentColor.color.copy(alpha = 0.80f),
                        uncheckedThumbColor = accentColor.color.copy(alpha = 0.65f),
                        uncheckedTrackColor = accentColor.color.copy(alpha = 0.12f),
                        uncheckedBorderColor = accentColor.color.copy(alpha = 0.35f)
                    )
                )
            }

            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ShadowedIcon(
                        imageVector = Icons.Outlined.Translate,
                        tint = primaryTextColor.color,
                        size = 16.dp,
                        showShadows = showShadows,
                        primaryTextColor = primaryTextColor,
                        shadowColorOverride = shadowColorOverride
                    )
                    TouchMarqueeText(
                        text = stringResource(R.string.settings_language),
                        color = primaryTextColor.color,
                        style = TextStyle(shadow = shadow, fontSize = 13.5.sp),
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }

                val context = LocalContext.current
                val configuration = LocalConfiguration.current
                var languageExpanded by remember { mutableStateOf(false) }
                var currentLangCode by remember(context, configuration) {
                    mutableStateOf(LocaleUtils.getCurrentLanguageCode(context))
                }
                val currentLang = remember(currentLangCode) {
                    LocaleUtils.SUPPORTED_LANGUAGES.find { it.code == currentLangCode }
                        ?: LocaleUtils.SUPPORTED_LANGUAGES.first()
                }

                Box {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(primaryTextColor.capsuleColor(0.08f, isNested = true))
                            .border(1.dp, primaryTextColor.capsuleBorderColor(0.18f), RoundedCornerShape(8.dp))
                            .clickable { languageExpanded = true }
                            .padding(horizontal = 7.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TouchMarqueeText(
                            text = if (currentLang.code.isBlank()) stringResource(currentLang.labelRes) else currentLang.nativeName,
                            color = accentColor.color,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            style = TextStyle(shadow = shadow)
                        )
                        Icon(
                            imageVector = Icons.Outlined.ArrowDropDown,
                            contentDescription = stringResource(R.string.settings_select_language),
                            tint = primaryTextColor.color.copy(alpha = 0.7f),
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    AppDropdownMenu(
                        expanded = languageExpanded,
                        onDismissRequest = { languageExpanded = false },
                        shape = RoundedCornerShape(14.dp),
                        containerColor = popupTheme.solidBackgroundColor,
                        border = BorderStroke(1.dp, popupTheme.borderColor),
                        shadowElevation = 8.dp
                    ) {
                        LocaleUtils.SUPPORTED_LANGUAGES.forEach { lang ->
                            val isSelected = lang.code == currentLangCode
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        TouchMarqueeText(
                                            text = if (lang.code.isBlank()) stringResource(lang.labelRes) else lang.englishName,
                                            color = if (isSelected) accentColor.color else popupTheme.contentColor,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            fontSize = 14.sp
                                        )
                                        if (lang.nativeName.isNotBlank() && lang.code.isNotBlank()) {
                                            TouchMarqueeText(
                                                text = lang.nativeName,
                                                color = popupTheme.secondaryContentColor,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                },
                                trailingIcon = if (isSelected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Outlined.Check,
                                            contentDescription = null,
                                            tint = accentColor.color,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                } else null,
                                onClick = {
                                    currentLangCode = lang.code
                                    LocaleUtils.setAppLanguage(context, lang.code)
                                    languageExpanded = false
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Section for Character Mapping configuration and Icon Pack selection.
 */
@Composable
private fun MappingAndIconPackSection(
    customCharMappings: Map<String, Char>,
    selectedIconPack: String?,
    installedIconPacks: List<IconPackInfo>,
    systemIconPackPackage: String?,
    accentColor: AccentColor,
    primaryTextColor: PrimaryTextColor,
    showShadows: Boolean,
    shadowColorOverride: PrimaryTextColor?,
    shadow: Shadow?,
    onOpenCharacterMapping: () -> Unit,
    onOpenIconPackDialog: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val context = LocalContext.current
        val configuration = LocalConfiguration.current
        val charMappingSummary = remember(customCharMappings, context, configuration) {
            getCharMappingSummary(context, customCharMappings)
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ShadowedIcon(
                    imageVector = Icons.Outlined.TextFields,
                    tint = primaryTextColor.color,
                    size = 16.dp,
                    showShadows = showShadows,
                    primaryTextColor = primaryTextColor,
                    shadowColorOverride = shadowColorOverride
                )
                TouchMarqueeText(
                    text = stringResource(R.string.settings_mapping),
                    color = primaryTextColor.color,
                    style = TextStyle(shadow = shadow, fontSize = 13.5.sp)
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(primaryTextColor.capsuleColor(0.08f, isNested = true))
                    .border(1.dp, primaryTextColor.capsuleBorderColor(0.18f), RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenCharacterMapping)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TouchMarqueeText(
                    text = charMappingSummary,
                    color = accentColor.color,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = TextStyle(shadow = shadow),
                    modifier = Modifier.weight(1f, fill = false)
                )
                ShadowedIcon(
                    imageVector = Icons.Outlined.Tune,
                    contentDescription = stringResource(R.string.settings_mapping_configure),
                    tint = accentColor.color,
                    size = 16.dp,
                    showShadows = showShadows,
                    primaryTextColor = primaryTextColor,
                    shadowColorOverride = shadowColorOverride
                )
            }
        }

        val activePack = remember(selectedIconPack, installedIconPacks, systemIconPackPackage) {
            if (selectedIconPack != null) {
                installedIconPacks.find { it.packageName == selectedIconPack }
            } else if (systemIconPackPackage != null) {
                installedIconPacks.find { it.packageName == systemIconPackPackage }
            } else {
                null
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TouchMarqueeText(
                text = stringResource(R.string.settings_icon_pack),
                color = primaryTextColor.color,
                style = TextStyle(shadow = shadow, fontSize = 13.5.sp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(primaryTextColor.capsuleColor(0.08f, isNested = true))
                    .border(1.dp, primaryTextColor.capsuleBorderColor(0.18f), RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenIconPackDialog)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (activePack != null) {
                    Image(
                        painter = rememberAppIconPainter(activePack.packageName, 20),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(20.dp).clip(CircleShape)
                    )
                } else {
                    ShadowedIcon(
                        imageVector = Icons.Outlined.Apps,
                        contentDescription = stringResource(R.string.settings_icon_pack_select),
                        tint = accentColor.color,
                        size = 20.dp,
                        showShadows = showShadows,
                        primaryTextColor = primaryTextColor,
                        shadowColorOverride = shadowColorOverride
                    )
                }
            }
        }
    }
}

/**
 * Section for theme colors (Accent, Adaptive shadows, Main color, Button text, Popup theme, and auto-match).
 */
@Composable
private fun ThemeAndColorsSection(
    accentColor: AccentColor,
    primaryTextColor: PrimaryTextColor,
    buttonTextColor: PrimaryTextColor,
    shadowColorOverride: PrimaryTextColor?,
    popupTheme: PopupTheme,
    showShadows: Boolean,
    isWpDark: Boolean,
    animationsEnabled: Boolean,
    shadow: Shadow?,
    screenScrimAlpha: Float,
    screenScrimIsDark: Boolean,
    capsuleAlpha: Float,
    capsuleIsDark: Boolean,
    popupAlpha: Float,
    onScrimAlphaChange: (Float, Boolean) -> Unit,
    onScrimIsDarkChange: (Boolean) -> Unit,
    onCapsuleAlphaChange: (Float, Boolean) -> Unit,
    onCapsuleIsDarkChange: (Boolean) -> Unit,
    onPopupAlphaChange: (Float, Boolean) -> Unit,
    onOpenAccentColorDialog: () -> Unit,
    onShadowsChange: (Boolean) -> Unit,
    onShadowColorChange: (PrimaryTextColor) -> Unit,
    onPrimaryTextColorChange: (PrimaryTextColor) -> Unit,
    onButtonTextColorChange: (PrimaryTextColor) -> Unit,
    onPopupThemeChange: (PopupTheme) -> Unit,
    onAutoMatchColors: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ShadowedIcon(
                    imageVector = Icons.Outlined.Palette,
                    tint = primaryTextColor.color,
                    size = 16.dp,
                    showShadows = showShadows,
                    primaryTextColor = primaryTextColor,
                    shadowColorOverride = shadowColorOverride
                )
                TouchMarqueeText(
                    text = stringResource(R.string.settings_accent),
                    color = primaryTextColor.color,
                    style = TextStyle(shadow = shadow, fontSize = 15.sp)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            AccentColorDropdown(accentColor, primaryTextColor, onOpenAccentColorDialog)
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TouchMarqueeText(
                    text = stringResource(R.string.settings_adaptive_shadows),
                    color = primaryTextColor.color,
                    style = TextStyle(shadow = shadow, fontSize = 15.sp)
                )
                ShadowedIcon(
                    imageVector = Icons.Outlined.Tonality,
                    tint = primaryTextColor.color,
                    size = 16.dp,
                    showShadows = showShadows,
                    primaryTextColor = primaryTextColor,
                    shadowColorOverride = shadowColorOverride
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Switch(
                    checked = showShadows,
                    onCheckedChange = onShadowsChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = accentColor.color,
                        checkedTrackColor = accentColor.color.copy(alpha = 0.45f),
                        checkedBorderColor = accentColor.color.copy(alpha = 0.80f),
                        uncheckedThumbColor = accentColor.color.copy(alpha = 0.65f),
                        uncheckedTrackColor = accentColor.color.copy(alpha = 0.12f),
                        uncheckedBorderColor = accentColor.color.copy(alpha = 0.35f)
                    )
                )
                Box(modifier = Modifier.weight(1f)) {
                    MainColorSelector(
                        selectedColor = shadowColorOverride,
                        accentColor = accentColor,
                        onSelect = onShadowColorChange
                    )
                }
            }
        }
    }

    var isContrastExpanded by remember { mutableStateOf(false) }
    var selectedLayer by remember { mutableIntStateOf(0) }

    val arrowRotation by animateFloatAsState(
        targetValue = if (isContrastExpanded) 180f else 0f,
        animationSpec = if (animationsEnabled) spring(stiffness = Spring.StiffnessMediumLow) else snap(),
        label = "ContrastArrowRotation"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(primaryTextColor.capsuleColor(0.06f, isNested = true))
            .border(1.dp, primaryTextColor.capsuleBorderColor(0.18f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable { isContrastExpanded = !isContrastExpanded }
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.settings_contrast_and_scrim_title),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = primaryTextColor.color,
                    style = TextStyle(shadow = shadow)
                )
                Text(
                    text = stringResource(
                        R.string.settings_contrast_summary_format,
                        (screenScrimAlpha * 100).toInt(),
                        (capsuleAlpha * 100).toInt(),
                        (popupAlpha * 100).toInt()
                    ),
                    fontSize = 11.sp,
                    color = primaryTextColor.color.copy(alpha = 0.65f),
                    style = TextStyle(shadow = shadow)
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ThreeColorCapsuleIndicator(
                    bgColor = if (screenScrimIsDark) Color.Black else Color.White,
                    capsuleColor = if (capsuleIsDark) Color.Black else Color.White,
                    popupColor = if (popupTheme == PopupTheme.DARK) Color.Black else Color.White,
                    accentColor = accentColor
                )

                Icon(
                    imageVector = Icons.Outlined.KeyboardArrowDown,
                    contentDescription = null,
                    tint = accentColor.color,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(arrowRotation)
                )
            }
        }

        AnimatedVisibility(
            visible = isContrastExpanded,
            enter = if (animationsEnabled) expandVertically() + fadeIn() else androidx.compose.animation.EnterTransition.None,
            exit = if (animationsEnabled) shrinkVertically() + fadeOut() else androidx.compose.animation.ExitTransition.None
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    val tabs = listOf(
                        Triple(
                            "${stringResource(R.string.settings_layer_background)} (${(screenScrimAlpha * 100).toInt()}%)",
                            screenScrimIsDark,
                            { onScrimIsDarkChange(!screenScrimIsDark) }
                        ),
                        Triple(
                            "${stringResource(R.string.settings_layer_capsules)} (${(capsuleAlpha * 100).toInt()}%)",
                            capsuleIsDark,
                            { onCapsuleIsDarkChange(!capsuleIsDark) }
                        ),
                        Triple(
                            "${stringResource(R.string.settings_layer_popup)} (${(popupAlpha * 100).toInt()}%)",
                            popupTheme == PopupTheme.DARK,
                            { onPopupThemeChange(if (popupTheme == PopupTheme.DARK) PopupTheme.LIGHT else PopupTheme.DARK) }
                        )
                    )

                    tabs.forEachIndexed { index, (label, isDark, onToggle) ->
                        val isSelected = selectedLayer == index
                        Column(
                            modifier = Modifier.weight(1f)
                        ) {
                            if (isSelected) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .border(
                                            1.dp,
                                            accentColor.color.copy(alpha = 0.45f),
                                            RoundedCornerShape(8.dp)
                                        )
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(accentColor.color.copy(alpha = 0.25f))
                                            .clickable { onToggle() }
                                            .padding(horizontal = 2.dp, vertical = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = accentColor.color,
                                            maxLines = 1,
                                            style = TextStyle(shadow = shadow)
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(0.5.dp)
                                            .background(accentColor.color.copy(alpha = 0.35f))
                                    )

                                    BlackWhiteEdgeToggle(
                                        isFirstSelected = isDark,
                                        cornerRadius = 8.dp,
                                        onToggle = onToggle
                                    )
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(primaryTextColor.capsuleColor(0.08f, isNested = true))
                                        .border(1.dp, primaryTextColor.capsuleBorderColor(0.15f), RoundedCornerShape(8.dp))
                                        .clickable { selectedLayer = index }
                                        .padding(horizontal = 2.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Normal,
                                        color = primaryTextColor.color,
                                        maxLines = 1,
                                        style = TextStyle(shadow = shadow)
                                    )
                                }
                            }
                        }
                    }
                }

                val currentAlpha = when (selectedLayer) {
                    0 -> screenScrimAlpha
                    1 -> capsuleAlpha
                    else -> popupAlpha
                }
                var pendingPersistAlpha by remember(selectedLayer) { mutableFloatStateOf(currentAlpha) }
                Slider(
                    value = currentAlpha,
                    onValueChange = { nextValue ->
                        pendingPersistAlpha = nextValue
                        when (selectedLayer) {
                            0 -> onScrimAlphaChange(nextValue, false)
                            1 -> onCapsuleAlphaChange(nextValue, false)
                            else -> onPopupAlphaChange(nextValue, false)
                        }
                    },
                    onValueChangeFinished = {
                        when (selectedLayer) {
                            0 -> onScrimAlphaChange(pendingPersistAlpha, true)
                            1 -> onCapsuleAlphaChange(pendingPersistAlpha, true)
                            else -> onPopupAlphaChange(pendingPersistAlpha, true)
                        }
                    },
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = accentColor.color,
                        activeTrackColor = accentColor.color,
                        inactiveTrackColor = primaryTextColor.color.copy(alpha = 0.18f)
                    )
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(8.dp))

    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            TouchMarqueeText(
                text = stringResource(R.string.settings_main_color),
                color = primaryTextColor.color,
                style = TextStyle(shadow = shadow, fontSize = 13.sp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            MainColorSelector(
                selectedColor = primaryTextColor,
                accentColor = accentColor,
                onSelect = onPrimaryTextColorChange
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            TouchMarqueeText(
                text = stringResource(R.string.settings_button_text),
                color = primaryTextColor.color,
                style = TextStyle(shadow = shadow, fontSize = 13.sp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            MainColorSelector(
                selectedColor = buttonTextColor,
                accentColor = accentColor,
                onSelect = onButtonTextColorChange
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Spacer(modifier = Modifier.height(24.dp))
            val isLightAccent = accentColor.color.luminance() > 0.5f
            val recommendedMainColor =
                if (isWpDark) PrimaryTextColor.WHITE else PrimaryTextColor.BLACK
            val recommendedShadowColor =
                if (recommendedMainColor == PrimaryTextColor.BLACK) PrimaryTextColor.WHITE else PrimaryTextColor.BLACK
            val recommendedBtnText =
                if (isLightAccent) PrimaryTextColor.BLACK else PrimaryTextColor.WHITE
            val recommendedPopupTheme =
                if (recommendedBtnText == PrimaryTextColor.BLACK) PopupTheme.DARK else PopupTheme.LIGHT

            val isAutoMatched = (primaryTextColor == recommendedMainColor) &&
                    (shadowColorOverride == recommendedShadowColor) &&
                    (buttonTextColor == recommendedBtnText) &&
                    (popupTheme == recommendedPopupTheme) &&
                    (screenScrimIsDark == (recommendedMainColor != PrimaryTextColor.BLACK)) &&
                    (capsuleIsDark == (recommendedMainColor != PrimaryTextColor.BLACK))

            val haptic = LocalHapticFeedback.current
            CircleActionButton(
                icon = if (isAutoMatched) Icons.Filled.AutoFixHigh else Icons.Outlined.AutoFixHigh,
                isSelected = isAutoMatched,
                contentDescription = stringResource(R.string.settings_auto_colors),
                accentColor = accentColor,
                primaryTextColor = primaryTextColor,
                selectedIconTint = if (isLightAccent) Color.Black else Color.White,
                showShadows = showShadows,
                animationsEnabled = animationsEnabled,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onAutoMatchColors()
                }
            )
        }
    }
}

/**
 * Section for tags backup (export/import) and AI Tags screen launch.
 */
@Composable
private fun BackupAndTagsSection(
    accentColor: AccentColor,
    primaryTextColor: PrimaryTextColor,
    showShadows: Boolean,
    shadowColorOverride: PrimaryTextColor?,
    shadow: Shadow?,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onOpenAutoTags: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            modifier = Modifier
                .weight(1f)
                .height(46.dp),
            shape = RoundedCornerShape(12.dp),
            color = primaryTextColor.capsuleColor(0.07f),
            border = BorderStroke(1.dp, accentColor.color.copy(alpha = 0.35f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                TouchMarqueeText(
                    text = stringResource(R.string.settings_backup),
                    color = primaryTextColor.color,
                    style = TextStyle(shadow = shadow, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                )
                Spacer(modifier = Modifier.width(6.dp))
                IconButton(
                    onClick = onExportBackup,
                    modifier = Modifier.size(36.dp)
                ) {
                    ShadowedIcon(
                        imageVector = Icons.Outlined.Upload,
                        contentDescription = stringResource(R.string.settings_export_backup),
                        tint = accentColor.color,
                        size = 22.dp,
                        showShadows = showShadows,
                        primaryTextColor = primaryTextColor,
                        shadowColorOverride = shadowColorOverride
                    )
                }
                IconButton(
                    onClick = onImportBackup,
                    modifier = Modifier.size(36.dp)
                ) {
                    ShadowedIcon(
                        imageVector = Icons.Outlined.Download,
                        contentDescription = stringResource(R.string.settings_import_backup),
                        tint = accentColor.color,
                        size = 22.dp,
                        showShadows = showShadows,
                        primaryTextColor = primaryTextColor,
                        shadowColorOverride = shadowColorOverride
                    )
                }
            }
        }

        Surface(
            onClick = onOpenAutoTags,
            modifier = Modifier
                .weight(1f)
                .height(46.dp),
            shape = RoundedCornerShape(12.dp),
            color = primaryTextColor.capsuleColor(0.07f),
            border = BorderStroke(1.dp, accentColor.color.copy(alpha = 0.35f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                ShadowedIcon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    tint = accentColor.color,
                    size = 20.dp,
                    showShadows = showShadows,
                    primaryTextColor = primaryTextColor,
                    shadowColorOverride = shadowColorOverride
                )
                Spacer(modifier = Modifier.width(8.dp))
                TouchMarqueeText(
                    text = stringResource(R.string.settings_ai_tags),
                    color = primaryTextColor.color,
                    style = TextStyle(shadow = shadow, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                )
            }
        }
    }
}

/**
 * Section for Support & Community buttons (GitHub, Discord, Contributors, Tribute).
 */
@Composable
private fun SupportAndCommunitySection(
    accentColor: AccentColor,
    primaryTextColor: PrimaryTextColor,
    showShadows: Boolean,
    shadowColorOverride: PrimaryTextColor?,
    shadow: Shadow?,
    onGitHubClick: () -> Unit,
    onDiscordClick: () -> Unit,
    onContributorsClick: () -> Unit,
    onSupportClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ShadowedIcon(
                imageVector = Icons.Outlined.Favorite,
                tint = accentColor.color,
                size = 18.dp,
                showShadows = showShadows,
                primaryTextColor = primaryTextColor,
                shadowColorOverride = shadowColorOverride
            )
            TouchMarqueeText(
                text = stringResource(R.string.settings_support_and_community),
                color = primaryTextColor.color,
                style = TextStyle(
                    shadow = shadow,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CommunityButton(
                title = stringResource(R.string.settings_github),
                subtitle = stringResource(R.string.settings_github_subtitle),
                icon = Icons.Outlined.Code,
                accentColor = accentColor,
                primaryTextColor = primaryTextColor,
                shadow = shadow,
                showShadows = showShadows,
                shadowColorOverride = shadowColorOverride,
                isHighlight = false,
                onClick = onGitHubClick,
                modifier = Modifier.weight(1f)
            )

            CommunityButton(
                title = stringResource(R.string.settings_discord),
                subtitle = stringResource(R.string.settings_discord_subtitle),
                icon = Icons.AutoMirrored.Outlined.Chat,
                accentColor = accentColor,
                primaryTextColor = primaryTextColor,
                shadow = shadow,
                showShadows = showShadows,
                shadowColorOverride = shadowColorOverride,
                isHighlight = false,
                onClick = onDiscordClick,
                modifier = Modifier.weight(1f)
            )

            CommunityButton(
                title = stringResource(R.string.settings_contributors),
                subtitle = stringResource(R.string.settings_contributors_subtitle),
                icon = Icons.Outlined.Groups,
                accentColor = accentColor,
                primaryTextColor = primaryTextColor,
                shadow = shadow,
                showShadows = showShadows,
                shadowColorOverride = shadowColorOverride,
                isHighlight = false,
                onClick = onContributorsClick,
                modifier = Modifier.weight(1f)
            )

            CommunityButton(
                title = stringResource(R.string.settings_tribute),
                subtitle = stringResource(R.string.settings_tribute_subtitle),
                icon = Icons.Outlined.VolunteerActivism,
                accentColor = accentColor,
                primaryTextColor = primaryTextColor,
                shadow = shadow,
                showShadows = showShadows,
                shadowColorOverride = shadowColorOverride,
                isHighlight = true,
                onClick = onSupportClick,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * Display app version text with fallback.
 */
@Composable
private fun SettingsVersionText(
    primaryTextColor: PrimaryTextColor,
    shadow: Shadow?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val versionName = remember {
        try {
            val pm = context.packageManager
            val pi = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, android.content.pm.PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            pi.versionName ?: "1.0"
        } catch (e: Exception) {
            "1.0"
        }
    }
    TouchMarqueeText(
        text = stringResource(R.string.settings_version, versionName),
        color = primaryTextColor.color.copy(alpha = 0.4f),
        style = TextStyle(shadow = shadow, fontSize = 14.sp),
        modifier = modifier
    )
}

/**
 * Interactive card button for Support & Community links.
 */
@Composable
private fun CommunityButton(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: AccentColor,
    primaryTextColor: PrimaryTextColor,
    shadow: Shadow?,
    showShadows: Boolean = false,
    shadowColorOverride: PrimaryTextColor? = null,
    isHighlight: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerBg = if (isHighlight) {
        accentColor.color.copy(alpha = 0.16f)
    } else {
        primaryTextColor.capsuleColor(0.05f)
    }

    val borderColor = if (isHighlight) {
        accentColor.color.copy(alpha = 0.45f)
    } else {
        primaryTextColor.color.copy(alpha = 0.12f)
    }

    val iconTint = if (isHighlight) accentColor.color else primaryTextColor.color.copy(alpha = 0.85f)
    val titleColor = if (isHighlight) accentColor.color else primaryTextColor.color

    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(containerBg)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(vertical = 10.dp, horizontal = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(
                        if (isHighlight) accentColor.color.copy(alpha = 0.2f) else primaryTextColor.color.copy(
                            alpha = 0.08f
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                ShadowedIcon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = iconTint,
                    size = 17.dp,
                    showShadows = showShadows,
                    primaryTextColor = primaryTextColor,
                    shadowColorOverride = shadowColorOverride
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            TouchMarqueeText(
                text = title,
                color = titleColor,
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp,
                style = TextStyle(shadow = shadow),
                textAlign = TextAlign.Center,
                interactionSource = interactionSource
            )

            Spacer(modifier = Modifier.height(2.dp))

            TouchMarqueeText(
                text = subtitle,
                color = primaryTextColor.color.copy(alpha = if (isHighlight) 0.85f else 0.55f),
                fontSize = 10.sp,
                style = TextStyle(shadow = shadow),
                textAlign = TextAlign.Center,
                interactionSource = interactionSource
            )
        }
    }
}

/**
 * Selector button and dialog for picking the theme accent color.
 * Supports preset pairs, dynamic Material You wallpaper color, and custom color picker.
 */
@Composable
private fun AccentColorDropdown(
    selectedColor: AccentColor,
    primaryTextColor: PrimaryTextColor = PrimaryTextColor.WHITE,
    onOpenDialog: () -> Unit
) {
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(primaryTextColor.capsuleColor(0.08f, isNested = true))
                .border(1.dp, primaryTextColor.capsuleBorderColor(0.18f), RoundedCornerShape(8.dp))
                .clickable(onClick = onOpenDialog)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(selectedColor.color)
                    .border(1.dp, primaryTextColor.color.copy(alpha = 0.2f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (selectedColor.isDynamicWallpaper) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = if (selectedColor.color.luminance() > 0.5f) Color.Black else Color.White,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
            val shadowSettings = dev.msbs.cyclauncher.ui.theme.LocalShadowSettings.current
            ShadowedIcon(
                imageVector = Icons.Outlined.KeyboardArrowDown,
                tint = selectedColor.color,
                size = 20.dp,
                showShadows = shadowSettings.showShadows,
                primaryTextColor = primaryTextColor,
                shadowColorOverride = shadowSettings.shadowColorOverride
            )
        }
    }
}

/**
 * Modal dialog for selecting theme accent: Material You, curated presets, or interactive color picker.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccentColorDialog(
    selectedColor: AccentColor,
    popupTheme: PopupTheme,
    isWallpaperDark: Boolean = false,
    onDismiss: () -> Unit,
    onSelect: (AccentColor) -> Unit
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(if (selectedColor.isCustom) 1 else 0) }
    val isWpDark = isWallpaperDark
    val wallpaperColor by produceState(
        initialValue = AccentColor.getCachedWallpaperTheme()?.accentColor
            ?: AccentColor.loadPersistedWallpaperTheme(context)?.accentColor
            ?: if (selectedColor.isDynamicWallpaper) selectedColor.color else AccentColor.ECHO_BLUE_LIGHT.color,
        key1 = context,
        key2 = isWpDark,
        key3 = selectedColor.color
    ) {
        val appContext = context.applicationContext ?: context
        value = withContext(Dispatchers.IO) {
            AccentColor.resolveWallpaperTheme(appContext).accentColor
        }
    }

    val initialHsv = remember(selectedColor) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(selectedColor.color.toArgb(), hsv)
        hsv
    }
    var currentHue by remember(selectedColor) { mutableFloatStateOf(initialHsv[0]) }
    var currentSat by remember(selectedColor) { mutableFloatStateOf(initialHsv[1]) }
    var currentVal by remember(selectedColor) { mutableFloatStateOf(initialHsv[2]) }

    val customPickedColor = remember(currentHue, currentSat, currentVal) {
        val hsv = floatArrayOf(currentHue, currentSat, currentVal)
        Color(android.graphics.Color.HSVToColor(hsv))
    }

    var hexInputText by remember(selectedColor) {
        val argb = selectedColor.color.toArgb()
        mutableStateOf(String.format("%06X", 0xFFFFFF and argb))
    }

    val dialogShape = RoundedCornerShape(20.dp)
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.border(1.dp, popupTheme.borderColor, dialogShape),
        tonalElevation = 0.dp,
        containerColor = popupTheme.solidBackgroundColor,
        shape = dialogShape,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TouchMarqueeText(
                    text = stringResource(R.string.settings_theme_accent_title),
                    color = popupTheme.contentColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    modifier = Modifier.weight(1f, fill = false)
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.common_close),
                        tint = popupTheme.secondaryContentColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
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
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        TouchMarqueeText(
                            text = stringResource(R.string.settings_tab_presets_wallpaper),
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
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        TouchMarqueeText(
                            text = stringResource(R.string.settings_tab_custom_color),
                            fontSize = 12.sp,
                            fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Normal,
                            color = if (selectedTab == 1) popupTheme.contentColor else popupTheme.secondaryContentColor
                        )
                    }
                }

                if (selectedTab == 0) {
                    TouchMarqueeText(
                        text = stringResource(R.string.settings_adaptive_wallpaper_accent),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = popupTheme.secondaryContentColor
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selectedColor.isDynamicWallpaper) wallpaperColor.copy(alpha = 0.18f)
                                else popupTheme.contentColor.copy(alpha = 0.06f)
                            )
                            .border(
                                width = if (selectedColor.isDynamicWallpaper) 1.5.dp else 1.dp,
                                color = if (selectedColor.isDynamicWallpaper) wallpaperColor else popupTheme.contentColor.copy(
                                    alpha = 0.12f
                                ),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                onSelect(AccentColor.wallpaperFromColor(wallpaperColor))
                            }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(wallpaperColor)
                                    .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AutoAwesome,
                                    contentDescription = null,
                                    tint = if (wallpaperColor.luminance() > 0.5f) Color.Black else Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column {
                                TouchMarqueeText(
                                    text = stringResource(R.string.settings_hue_angle_shift),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = popupTheme.contentColor
                                )
                                TouchMarqueeText(
                                    text = if (isWpDark) stringResource(R.string.settings_luminous_highlight)
                                    else stringResource(R.string.settings_deep_dark_shade),
                                    fontSize = 11.sp,
                                    color = popupTheme.secondaryContentColor
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    TouchMarqueeText(
                        text = stringResource(R.string.settings_echo_presets),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = popupTheme.secondaryContentColor
                    )

                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AccentColor.PRESET_PAIRS.forEach { (light, dark) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                PresetColorChip(
                                    accent = light,
                                    isSelected = selectedColor == light,
                                    modifier = Modifier.weight(1f),
                                    popupTheme = popupTheme,
                                    onClick = { onSelect(light) }
                                )
                                PresetColorChip(
                                    accent = dark,
                                    isSelected = selectedColor == dark,
                                    modifier = Modifier.weight(1f),
                                    popupTheme = popupTheme,
                                    onClick = { onSelect(dark) }
                                )
                            }
                        }
                    }
                } else {
                    TouchMarqueeText(
                        text = stringResource(R.string.settings_interactive_picker),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = popupTheme.secondaryContentColor
                    )

                    val quickSwatches = remember {
                        listOf(
                            Color(0xFFF44336), Color(0xFFE91E63), Color(0xFF9C27B0), Color(0xFF673AB7),
                            Color(0xFF3F51B5), Color(0xFF2196F3), Color(0xFF03A9F4), Color(0xFF00BCD4),
                            Color(0xFF009688), Color(0xFF4CAF50), Color(0xFF8BC34A), Color(0xFFCDDC39),
                            Color(0xFFFFEB3B), Color(0xFFFFC107), Color(0xFFFF9800), Color(0xFFFF5722)
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        TouchMarqueeText(
                            text = stringResource(R.string.settings_quick_swatches),
                            fontSize = 11.sp,
                            color = popupTheme.secondaryContentColor
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            quickSwatches.forEach { swatch ->
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(swatch)
                                        .border(
                                            width = if (customPickedColor == swatch) 2.dp else 1.dp,
                                            color = if (customPickedColor == swatch) popupTheme.contentColor else Color.Black.copy(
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
                                        }
                                )
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                stringResource(R.string.settings_hue_format, currentHue.toInt()),
                                fontSize = 11.sp,
                                color = popupTheme.secondaryContentColor
                            )
                        }
                        HueSlider(
                            hue = currentHue,
                            onHueChange = {
                                currentHue = it
                                val hsv = floatArrayOf(currentHue, currentSat, currentVal)
                                val col = Color(android.graphics.Color.HSVToColor(hsv))
                                hexInputText = String.format("%06X", 0xFFFFFF and col.toArgb())
                            }
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(R.string.settings_saturation_format, (currentSat * 100).toInt()),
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
                            },
                            valueRange = 0f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = customPickedColor,
                                activeTrackColor = customPickedColor,
                                inactiveTrackColor = popupTheme.contentColor.copy(alpha = 0.15f)
                            )
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(R.string.settings_brightness_format, (currentVal * 100).toInt()),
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
                            },
                            valueRange = 0f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = customPickedColor,
                                activeTrackColor = customPickedColor,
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
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(customPickedColor)
                                .border(1.5.dp, popupTheme.contentColor.copy(alpha = 0.3f), CircleShape)
                        )
                        dev.msbs.cyclauncher.ui.components.AppOutlinedTextField(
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
                                    } catch (_: Exception) {
                                    }
                                }
                            },
                            prefix = { Text("#", color = popupTheme.contentColor, fontWeight = FontWeight.Bold) },
                            singleLine = true,
                            label = { Text(stringResource(R.string.settings_hex_code), color = popupTheme.secondaryContentColor) },
                            textStyle = TextStyle(color = popupTheme.contentColor, fontSize = 15.sp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = customPickedColor,
                                unfocusedBorderColor = popupTheme.contentColor.copy(alpha = 0.2f),
                                focusedTextColor = popupTheme.contentColor,
                                unfocusedTextColor = popupTheme.contentColor
                            ),
                            cursorColor = customPickedColor,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    val applyColorSource = remember { MutableInteractionSource() }
                    Button(
                        onClick = {
                            onSelect(AccentColor.custom(customPickedColor))
                        },
                        interactionSource = applyColorSource,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = customPickedColor),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        TouchMarqueeText(
                            text = stringResource(R.string.settings_apply_custom_color),
                            fontWeight = FontWeight.Bold,
                            color = if (customPickedColor.luminance() > 0.5f) Color.Black else Color.White,
                            interactionSource = applyColorSource
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {}
    )
}

@Composable
private fun HueSlider(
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
                brush = androidx.compose.ui.graphics.Brush.horizontalGradient(hueColors),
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

@Composable
private fun PresetColorChip(
    accent: AccentColor,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    popupTheme: PopupTheme,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (isSelected) accent.color.copy(alpha = 0.2f) else popupTheme.contentColor.copy(alpha = 0.05f))
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = if (isSelected) accent.color else popupTheme.contentColor.copy(alpha = 0.1f),
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(accent.color)
                .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
        )
        TouchMarqueeText(
            text = accent.displayName,
            fontSize = 12.sp,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
            color = popupTheme.contentColor
        )
    }
}

/**
 * Row presenting default launcher preferences and app relaunch action.
 */
@Composable
private fun DefaultLauncherAndRelaunchRow(
    isDefault: Boolean,
    accentColor: AccentColor,
    primaryTextColor: PrimaryTextColor = PrimaryTextColor.WHITE,
    showShadows: Boolean,
    shadowColorOverride: PrimaryTextColor? = null,
    onDefaultClick: () -> Unit,
    onRelaunchClick: () -> Unit
) {
    val shadow = primaryTextColor.getShadow(showShadows, shadowColorOverride)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(modifier = Modifier.weight(1f)) {
            TouchMarqueeText(
                text = stringResource(R.string.settings_default_launcher),
                color = primaryTextColor.color,
                style = TextStyle(shadow = shadow, fontWeight = FontWeight.Medium, fontSize = 15.sp)
            )
            Spacer(modifier = Modifier.height(2.dp))
            TouchMarqueeText(
                text = if (isDefault) stringResource(R.string.settings_default_launcher_set_status) else stringResource(R.string.settings_default_launcher_not_set),
                color = if (isDefault) Color.Green else accentColor.color.copy(alpha = 0.69f),
                fontSize = 12.sp,
                style = TextStyle(shadow = shadow)
            )
            Spacer(modifier = Modifier.height(8.dp))
            val defaultBtnSource = remember { MutableInteractionSource() }
            Button(
                onClick = onDefaultClick,
                interactionSource = defaultBtnSource,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isDefault) Color.Transparent else primaryTextColor.capsuleColor(0.1f)
                ),
                border = if (isDefault) BorderStroke(1.dp, Color.Green.copy(alpha = 0.5f)) else null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 8.dp)
            ) {
                TouchMarqueeText(
                    text = if (isDefault) stringResource(R.string.settings_default_launcher_change) else stringResource(R.string.settings_default_launcher_set),
                    color = if (isDefault) Color.Green else primaryTextColor.color,
                    style = TextStyle(shadow = shadow, fontWeight = FontWeight.Bold),
                    interactionSource = defaultBtnSource
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            TouchMarqueeText(
                text = stringResource(R.string.settings_relaunch_app),
                color = primaryTextColor.color,
                style = TextStyle(shadow = shadow, fontWeight = FontWeight.Medium, fontSize = 15.sp)
            )
            Spacer(modifier = Modifier.height(2.dp))
            TouchMarqueeText(
                text = stringResource(R.string.settings_relaunch_subtitle),
                color = accentColor.color.copy(alpha = 0.69f),
                fontSize = 12.sp,
                style = TextStyle(shadow = shadow)
            )
            Spacer(modifier = Modifier.height(8.dp))
            val relaunchBtnSource = remember { MutableInteractionSource() }
            Button(
                onClick = onRelaunchClick,
                interactionSource = relaunchBtnSource,
                colors = ButtonDefaults.buttonColors(containerColor = primaryTextColor.capsuleColor(0.07f)),
                border = BorderStroke(1.dp, accentColor.color.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 8.dp)
            ) {
                TouchMarqueeText(
                    text = stringResource(R.string.settings_relaunch_action),
                    color = accentColor.color,
                    style = TextStyle(shadow = shadow, fontWeight = FontWeight.Bold),
                    interactionSource = relaunchBtnSource
                )
            }
        }
    }
}

@Composable
private fun HandArrowButton(
    icon: ImageVector,
    isSelected: Boolean,
    contentDescription: String,
    accentColor: AccentColor,
    primaryTextColor: PrimaryTextColor,
    buttonTextColor: PrimaryTextColor,
    showShadows: Boolean,
    animationsEnabled: Boolean,
    onClick: () -> Unit
) {
    CircleActionButton(
        icon = icon,
        isSelected = isSelected,
        contentDescription = contentDescription,
        accentColor = accentColor,
        primaryTextColor = primaryTextColor,
        selectedIconTint = buttonTextColor.color,
        showShadows = showShadows,
        animationsEnabled = animationsEnabled,
        onClick = onClick
    )
}

@Composable
private fun SearchMethodIconOption(
    isHorizontal: Boolean,
    isSelected: Boolean,
    accentColor: AccentColor,
    primaryTextColor: PrimaryTextColor,
    handSide: HandSide = HandSide.LEFT,
    onClick: () -> Unit
) {
    val boxWidth = if (isHorizontal) 36.dp else 22.dp
    val boxHeight = if (isHorizontal) 22.dp else 36.dp

    val bgColor = if (isSelected) accentColor.color.copy(alpha = 0.25f) else primaryTextColor.capsuleColor(0.08f, isNested = true)
    val borderColor = if (isSelected) accentColor.color else primaryTextColor.capsuleBorderColor(0.15f)

    Box(
        modifier = Modifier
            .size(width = boxWidth, height = boxHeight)
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .border(if (isSelected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(6.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        if (isHorizontal) {
            Box(
                modifier = Modifier
                    .width(20.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (isSelected) accentColor.color else primaryTextColor.color.copy(alpha = 0.6f))
            )
        } else {
            Row(
                modifier = Modifier.fillMaxSize().padding(3.dp),
                horizontalArrangement = if (handSide == HandSide.RIGHT) Arrangement.End else Arrangement.Start
            ) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (isSelected) accentColor.color else primaryTextColor.color.copy(alpha = 0.6f))
                )
            }
        }
    }
}


/**
 * Edge-to-edge split black/white capsule toggle with animated thumb.
 * Occupies the full capsule area with an accent-colored border.
 */
@Composable
private fun BlackWhiteCapsuleToggle(
    isFirstSelected: Boolean,
    accentColor: AccentColor,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(8.dp),
    height: Dp = 26.dp,
    onToggle: () -> Unit
) {
    val animationsEnabled = LocalAnimationsEnabled.current
    val thumbOffset by animateFloatAsState(
        targetValue = if (isFirstSelected) 0f else 1f,
        animationSpec = if (animationsEnabled) spring(stiffness = Spring.StiffnessMediumLow) else snap(),
        label = "thumbOffset"
    )
    val thumbColor by animateColorAsState(
        targetValue = if (isFirstSelected) Color.White else Color.Black,
        animationSpec = if (animationsEnabled) spring() else snap(),
        label = "thumbColor"
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .border(1.dp, accentColor.color, shape)
            .clickable(onClick = onToggle)
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(Color.Black)
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(Color.White)
            )
        }

        val thumbSize = 8.5.dp
        val startOffset = (maxWidth * 0.25f) - (thumbSize / 2)
        val endOffset = (maxWidth * 0.75f) - (thumbSize / 2)
        val currentOffset = startOffset + (endOffset - startOffset) * thumbOffset

        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset(x = currentOffset)
                .size(thumbSize)
                .clip(CircleShape)
                .background(thumbColor)
        )
    }
}

/**
 * Edge-to-edge split black/white toggle whose bottom corners match [cornerRadius]
 * and top corners are square (0.dp), perfectly seamless when fused under a tab.
 */
@Composable
private fun BlackWhiteEdgeToggle(
    isFirstSelected: Boolean,
    cornerRadius: Dp = 8.dp,
    onToggle: () -> Unit
) {
    val animationsEnabled = LocalAnimationsEnabled.current
    val thumbOffset by animateFloatAsState(
        targetValue = if (isFirstSelected) 0f else 1f,
        animationSpec = if (animationsEnabled) spring(stiffness = Spring.StiffnessMediumLow) else snap(),
        label = "thumbOffset"
    )
    val thumbColor by animateColorAsState(
        targetValue = if (isFirstSelected) Color.White else Color.Black,
        animationSpec = if (animationsEnabled) spring() else snap(),
        label = "thumbColor"
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(18.dp)
            .clip(
                RoundedCornerShape(
                    topStart = 0.dp,
                    topEnd = 0.dp,
                    bottomStart = cornerRadius,
                    bottomEnd = cornerRadius
                )
            )
            .clickable(onClick = onToggle)
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(
                        Color.Black,
                        RoundedCornerShape(
                            topStart = 0.dp,
                            topEnd = 0.dp,
                            bottomStart = cornerRadius,
                            bottomEnd = 0.dp
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(
                        Color.White,
                        RoundedCornerShape(
                            topStart = 0.dp,
                            topEnd = 0.dp,
                            bottomStart = 0.dp,
                            bottomEnd = cornerRadius
                        )
                    )
            )
        }

        val thumbSize = 7.dp
        val startOffset = (maxWidth * 0.25f) - (thumbSize / 2)
        val endOffset = (maxWidth * 0.75f) - (thumbSize / 2)
        val currentOffset = startOffset + (endOffset - startOffset) * thumbOffset

        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset(x = currentOffset)
                .size(thumbSize)
                .clip(CircleShape)
                .background(thumbColor)
        )
    }
}

/**
 * 3-segment capsule indicator displaying Background, Capsule, and Pop-up colors (Black/White).
 * Outlined with accent color.
 * Displays a thin vertical divider of the opposite color between matching adjacent colors.
 * When adjacent colors differ, no divider is rendered.
 */
@Composable
private fun ThreeColorCapsuleIndicator(
    bgColor: Color,
    capsuleColor: Color,
    popupColor: Color,
    accentColor: AccentColor,
    modifier: Modifier = Modifier
) {
    val colors = listOf(bgColor, capsuleColor, popupColor)
    val pillShape = RoundedCornerShape(5.dp)

    Row(
        modifier = modifier
            .clip(pillShape)
            .border(1.dp, accentColor.color, pillShape)
            .height(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        colors.forEachIndexed { index, color ->
            Box(
                modifier = Modifier
                    .width(13.dp)
                    .fillMaxHeight()
                    .background(color)
            )
            if (index < colors.size - 1) {
                val nextColor = colors[index + 1]
                if (color == nextColor) {
                    val dividerColor = if (color == Color.Black) Color.White else Color.Black
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(dividerColor)
                    )
                }
            }
        }
    }
}

/**
 * Selector for Primary Text Color (Main Color) using a split black/white capsule design.
 */
@Composable
private fun MainColorSelector(
    selectedColor: PrimaryTextColor?,
    accentColor: AccentColor,
    modifier: Modifier = Modifier,
    height: Dp = 26.dp,
    onSelect: (PrimaryTextColor) -> Unit
) {
    BlackWhiteCapsuleToggle(
        isFirstSelected = selectedColor == PrimaryTextColor.BLACK,
        accentColor = accentColor,
        modifier = modifier,
        height = height,
        onToggle = { onSelect(if (selectedColor == PrimaryTextColor.BLACK) PrimaryTextColor.WHITE else PrimaryTextColor.BLACK) }
    )
}

/**
 * Dialog prompting user to choose from installed icon packs or system default.
 */
@Composable
private fun IconPackSelectionDialog(
    installedIconPacks: List<IconPackInfo>,
    selectedPackageName: String?,
    systemPackPkg: String?,
    accentColor: AccentColor,
    popupTheme: PopupTheme = PopupTheme.DARK,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val dialogShape = RoundedCornerShape(20.dp)
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.border(1.dp, popupTheme.borderColor, dialogShape),
        tonalElevation = 0.dp,
        title = {
            TouchMarqueeText(
                text = stringResource(R.string.settings_icon_pack_title),
                color = accentColor.color,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Option 1: Default (System)
                val isDefaultSelected = selectedPackageName == null
                val systemPackName = remember(systemPackPkg, installedIconPacks) {
                    if (systemPackPkg != null) {
                        installedIconPacks.find { it.packageName == systemPackPkg }?.name ?: systemPackPkg
                    } else null
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isDefaultSelected) accentColor.color.copy(alpha = 0.15f) else Color.Transparent)
                        .clickable {
                            onSelect(null)
                            onDismiss()
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(accentColor.color.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Apps,
                                contentDescription = null,
                                tint = accentColor.color,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            TouchMarqueeText(
                                text = stringResource(R.string.settings_icon_pack_system_default),
                                color = popupTheme.contentColor,
                                fontWeight = if (isDefaultSelected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 15.sp
                            )
                            TouchMarqueeText(
                                text = if (systemPackName != null) stringResource(R.string.settings_icon_pack_system_auto, systemPackName) else stringResource(R.string.settings_icon_pack_system_original),
                                color = popupTheme.secondaryContentColor,
                                fontSize = 12.sp
                            )
                        }
                    }
                    if (isDefaultSelected) {
                        Icon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = null,
                            tint = accentColor.color,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                if (installedIconPacks.isNotEmpty()) {
                    HorizontalDivider(
                        color = popupTheme.contentColor.copy(alpha = 0.1f),
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                } else {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.settings_icon_pack_none_installed),
                        color = popupTheme.secondaryContentColor,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                    )
                }

                // Options 2..N: Installed Icon Packs
                for (pack in installedIconPacks) {
                    val isSelected = selectedPackageName == pack.packageName
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSelected) accentColor.color.copy(alpha = 0.15f) else Color.Transparent)
                            .clickable {
                                onSelect(pack.packageName)
                                onDismiss()
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    painter = rememberAppIconPainter(pack.packageName, 36),
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                            Column {
                                TouchMarqueeText(
                                    text = pack.name,
                                    color = popupTheme.contentColor,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 15.sp
                                )
                                TouchMarqueeText(
                                    text = pack.packageName,
                                    color = popupTheme.secondaryContentColor,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = null,
                                tint = accentColor.color,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            val closeSource = remember { MutableInteractionSource() }
            TextButton(
                onClick = onDismiss,
                interactionSource = closeSource,
                shape = RoundedCornerShape(12.dp)
            ) {
                TouchMarqueeText(
                    text = stringResource(R.string.common_close),
                    color = popupTheme.secondaryContentColor,
                    interactionSource = closeSource
                )
            }
        },
        containerColor = popupTheme.solidBackgroundColor,
        textContentColor = popupTheme.contentColor,
        shape = dialogShape
    )
}

/**
 * Computes a human-readable summary of the currently active custom character mappings.
 */
private fun getCharMappingSummary(context: Context, mappings: Map<String, Char>): String {
    if (mappings.isEmpty()) return context.getString(R.string.settings_char_mapping_default)

    val activeCategories = mutableListOf<String>()
    val keys = mappings.keys

    val hasCyrillic = keys.any { it.any { c -> c in 'А'..'я' || c in "ЁёҐґЄєІіЇїЎў" } }
    val hasEmoji = keys.any { it.any { c -> Character.getType(c) == Character.SURROGATE.toInt() || Character.getType(c) == Character.OTHER_SYMBOL.toInt() || c in "🤗🎮🎵📷💬⚙️🌐🛒📅📁❤️⭐" } }
    val hasUmlauts = keys.any { it.any { c -> c in "ÄäÖöÜüßÅåÆæØø" } }
    val hasArabic = keys.any { it.any { c -> c in '\u0600'..'\u06FF' } }
    val hasRomance = keys.any { it.any { c -> c in "ÀàÂâÉéÈèÊêËëÎîÏïÔôÇçÑñÙù" } }

    if (hasCyrillic) activeCategories.add("Cyrillic")
    if (hasEmoji) activeCategories.add("Emoji")
    if (hasUmlauts) activeCategories.add("German")
    if (hasArabic) activeCategories.add("Arabic")
    if (hasRomance) activeCategories.add("Romance")

    return when {
        activeCategories.size == 1 -> activeCategories[0]
        activeCategories.size == 2 -> "${activeCategories[0]}, ${activeCategories[1]}"
        activeCategories.size > 2 -> "${activeCategories[0]} +${activeCategories.size - 1}"
        else -> context.getString(R.string.settings_char_mapping_active, mappings.size)
    }
}


