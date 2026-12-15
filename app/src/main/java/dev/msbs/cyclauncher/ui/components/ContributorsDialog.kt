package dev.msbs.cyclauncher.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.msbs.cyclauncher.R
import dev.msbs.cyclauncher.ui.theme.AccentColor
import dev.msbs.cyclauncher.ui.theme.PopupTheme
import dev.msbs.cyclauncher.ui.theme.PrimaryTextColor

/**
 * Immutable metadata describing a Cyclauncher GitHub contributor and their contributions.
 */
@Immutable
data class ContributorEntry(
    val githubHandle: String,
    @param:StringRes val roleRes: Int,
    @param:StringRes val contributionRes: Int,
    val isCreator: Boolean = false
)

val PROJECT_CONTRIBUTORS: List<ContributorEntry> = listOf(
    ContributorEntry(
        githubHandle = "msbluesnow",
        roleRes = R.string.contributor_role_creator,
        contributionRes = R.string.contributor_msbluesnow_desc,
        isCreator = true
    ),
    ContributorEntry(
        githubHandle = "alanpoulain",
        roleRes = R.string.contributor_role_contributor,
        contributionRes = R.string.contributor_alanpoulain_desc
    )
)

/**
 * Themed modal dialog showcasing project contributors with their GitHub handles and contribution summaries.
 */
@Composable
fun ContributorsDialog(
    popupTheme: PopupTheme,
    accentColor: AccentColor,
    buttonTextColor: PrimaryTextColor = PrimaryTextColor.BLACK,
    onOpenProfile: (String) -> Unit,
    onOpenContribute: () -> Unit,
    onDismiss: () -> Unit
) {
    AppModalDialog(
        onDismissRequest = onDismiss,
        usePlatformDefaultWidth = false
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .heightIn(max = 580.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(popupTheme.solidBackgroundColor)
                .border(1.dp, popupTheme.borderColor, RoundedCornerShape(24.dp))
                .padding(20.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(accentColor.color.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Groups,
                        contentDescription = null,
                        tint = accentColor.color,
                        modifier = Modifier.size(26.dp)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = stringResource(R.string.contributors_dialog_title),
                    color = popupTheme.contentColor,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = stringResource(R.string.contributors_dialog_subtitle),
                    color = popupTheme.secondaryContentColor,
                    fontSize = 12.5.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(14.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PROJECT_CONTRIBUTORS.forEach { entry ->
                        ContributorCard(
                            entry = entry,
                            popupTheme = popupTheme,
                            accentColor = accentColor,
                            onClick = { onOpenProfile(entry.githubHandle) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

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
                        border = BorderStroke(1.dp, popupTheme.borderColor),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = popupTheme.contentColor)
                    ) {
                        TouchMarqueeText(
                            text = stringResource(R.string.common_close),
                            fontSize = 13.sp,
                            interactionSource = closeSource
                        )
                    }

                    val contributeSource = remember { MutableInteractionSource() }
                    Button(
                        onClick = {
                            onOpenContribute()
                            onDismiss()
                        },
                        interactionSource = contributeSource,
                        modifier = Modifier
                            .weight(1.25f)
                            .heightIn(min = 42.dp),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accentColor.color,
                            contentColor = buttonTextColor.color
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Code,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        TouchMarqueeText(
                            text = stringResource(R.string.contributors_contribute_button),
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            interactionSource = contributeSource
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ContributorCard(
    entry: ContributorEntry,
    popupTheme: PopupTheme,
    accentColor: AccentColor,
    onClick: () -> Unit
) {
    val badgeInitial = remember(entry.githubHandle) {
        entry.githubHandle.firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = popupTheme.backgroundColor,
        border = BorderStroke(
            width = 1.dp,
            color = if (entry.isCreator) accentColor.color.copy(alpha = 0.4f) else popupTheme.borderColor
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(accentColor.color.copy(alpha = if (entry.isCreator) 0.22f else 0.12f))
                        .border(1.dp, accentColor.color.copy(alpha = 0.35f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = badgeInitial,
                        color = accentColor.color,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "@${entry.githubHandle}",
                        color = popupTheme.contentColor,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(entry.roleRes),
                        color = accentColor.color,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                    contentDescription = stringResource(R.string.contributors_open_github_desc, entry.githubHandle),
                    tint = popupTheme.secondaryContentColor,
                    modifier = Modifier.size(16.dp)
                )
            }

            HorizontalDivider(
                color = popupTheme.dividerColor,
                modifier = Modifier.padding(vertical = 8.dp)
            )

            Text(
                text = stringResource(entry.contributionRes),
                color = popupTheme.secondaryContentColor,
                fontSize = 12.5.sp,
                lineHeight = 17.sp
            )
        }
    }
}
