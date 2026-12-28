package dev.msbs.cyclauncher.ui.components

import dev.msbs.cyclauncher.ui.theme.AccentColor
import dev.msbs.cyclauncher.ui.theme.PopupTheme
import dev.msbs.cyclauncher.ui.theme.PrimaryTextColor
import dev.msbs.cyclauncher.ui.theme.LocalShadowSettings
import dev.msbs.cyclauncher.R
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val WarningRed = Color(0xFFD32F2F)

/**
 * Information card for the "Keep Android Open" initiative.
 */
@Composable
fun KeepAndroidOpenBanner(
    accentColor: AccentColor,
    primaryTextColor: PrimaryTextColor,
    popupTheme: PopupTheme,
    showShadows: Boolean,
    onLearnMoreClick: () -> Unit,
    onWebsiteClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shadowSettings = LocalShadowSettings.current
    val shadow = primaryTextColor.getShadow(showShadows, shadowSettings.shadowColorOverride)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        popupTheme.solidBackgroundColor,
                        WarningRed.copy(alpha = 0.08f)
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        WarningRed.copy(alpha = 0.45f),
                        popupTheme.borderColor,
                        accentColor.color.copy(alpha = 0.35f)
                    )
                ),
                shape = RoundedCornerShape(16.dp)
            )
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(WarningRed.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = null,
                        tint = WarningRed,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    TouchMarqueeText(
                        text = stringResource(R.string.kao_title),
                        color = primaryTextColor.color,
                        style = TextStyle(
                            shadow = shadow,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    TouchMarqueeText(
                        text = stringResource(R.string.kao_subtitle),
                        color = primaryTextColor.color.copy(alpha = 0.65f),
                        style = TextStyle(shadow = shadow, fontSize = 11.sp, lineHeight = 14.sp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = stringResource(R.string.kao_banner_summary),
                color = primaryTextColor.color.copy(alpha = 0.85f),
                style = TextStyle(shadow = shadow, fontSize = 12.sp, lineHeight = 16.sp)
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val learnMoreSource = remember { MutableInteractionSource() }
                Button(
                    onClick = onLearnMoreClick,
                    interactionSource = learnMoreSource,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor.color.copy(alpha = 0.20f),
                        contentColor = accentColor.color
                    ),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    TouchMarqueeText(
                        text = stringResource(R.string.kao_learn_more),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp,
                        interactionSource = learnMoreSource
                    )
                }

                val websiteSource = remember { MutableInteractionSource() }
                Button(
                    onClick = onWebsiteClick,
                    interactionSource = websiteSource,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = WarningRed,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    TouchMarqueeText(
                        text = stringResource(R.string.kao_petition),
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        interactionSource = websiteSource
                    )
                }
            }
        }
    }
}

/**
 * Detailed modal dialog explaining the Keep Android Open movement.
 */
@Composable
fun KeepAndroidOpenDialog(
    popupTheme: PopupTheme,
    accentColor: AccentColor,
    onDismiss: () -> Unit,
    onOpenWebsite: () -> Unit
) {

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(24.dp))
                .background(popupTheme.solidBackgroundColor)
                .border(1.dp, popupTheme.borderColor, RoundedCornerShape(24.dp))
                .padding(20.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(WarningRed.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.LockOpen,
                        contentDescription = null,
                        tint = WarningRed,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = stringResource(R.string.kao_title),
                    color = popupTheme.contentColor,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = stringResource(R.string.kao_subtitle_dot),
                    color = WarningRed,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(14.dp))

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = popupTheme.backgroundColor,
                    border = androidx.compose.foundation.BorderStroke(1.dp, popupTheme.borderColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = stringResource(R.string.kao_what_is_happening),
                            color = popupTheme.contentColor,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.kao_dialog_explanation),
                            color = popupTheme.secondaryContentColor,
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    InitiativeFeatureItem(
                        icon = Icons.Outlined.VisibilityOff,
                        title = stringResource(R.string.kao_feat_privacy_title),
                        desc = stringResource(R.string.kao_feat_privacy_desc),
                        popupTheme = popupTheme,
                        accentColor = accentColor
                    )
                    InitiativeFeatureItem(
                        icon = Icons.Outlined.InstallMobile,
                        title = stringResource(R.string.kao_feat_sideload_title),
                        desc = stringResource(R.string.kao_feat_sideload_desc),
                        popupTheme = popupTheme,
                        accentColor = accentColor
                    )
                    InitiativeFeatureItem(
                        icon = Icons.Outlined.Code,
                        title = stringResource(R.string.kao_feat_foss_title),
                        desc = stringResource(R.string.kao_feat_foss_desc),
                        popupTheme = popupTheme,
                        accentColor = accentColor
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = stringResource(R.string.kao_alternatives),
                    color = popupTheme.secondaryContentColor,
                    fontSize = 11.5.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val closeSource = remember { MutableInteractionSource() }
                    OutlinedButton(
                        onClick = onDismiss,
                        interactionSource = closeSource,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 42.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, popupTheme.borderColor),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = popupTheme.contentColor)
                    ) {
                        TouchMarqueeText(
                            text = stringResource(R.string.common_close),
                            fontSize = 13.sp,
                            interactionSource = closeSource
                        )
                    }

                    val actionSource = remember { MutableInteractionSource() }
                    Button(
                        onClick = {
                            onOpenWebsite()
                            onDismiss()
                        },
                        interactionSource = actionSource,
                        modifier = Modifier
                            .weight(1.3f)
                            .heightIn(min = 42.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = WarningRed,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Outlined.Public, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        TouchMarqueeText(
                            text = stringResource(R.string.kao_take_action),
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            interactionSource = actionSource
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InitiativeFeatureItem(
    icon: ImageVector,
    title: String,
    desc: String,
    popupTheme: PopupTheme,
    accentColor: AccentColor
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(popupTheme.backgroundColor)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accentColor.color,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = popupTheme.contentColor,
                fontWeight = FontWeight.Bold,
                fontSize = 12.5.sp
            )
            Text(
                text = desc,
                color = popupTheme.secondaryContentColor,
                fontSize = 11.5.sp,
                lineHeight = 15.sp
            )
        }
    }
}
