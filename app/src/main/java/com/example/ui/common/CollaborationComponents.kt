package com.example.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.SyncProblem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.ProjectMemberProfile
import com.example.model.SyncIndicatorState
import kotlin.math.abs

private val avatarPalette = listOf(
    Color(0xFF0B6E66),
    Color(0xFF1F7A6F),
    Color(0xFF2D6A4F),
    Color(0xFF335B57),
    Color(0xFF0F766E),
    Color(0xFF4C6864),
    Color(0xFF3B7A57)
)

fun avatarColorFor(seed: String): Color {
    val index = abs(seed.lowercase().hashCode()) % avatarPalette.size
    return avatarPalette[index]
}

fun avatarInitials(displayName: String, email: String): String {
    val source = displayName.trim().ifBlank { email.substringBefore("@").trim() }
    if (source.isBlank()) return "?"
    val parts = source.split(" ", ".", "_", "-").filter { it.isNotBlank() }
    return when {
        parts.size >= 2 -> "${parts[0].first().uppercaseChar()}${parts[1].first().uppercaseChar()}"
        source.length >= 2 -> source.take(2).uppercase()
        else -> source.uppercase()
    }
}

@Composable
fun SyncStatusPill(
    status: SyncIndicatorState,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val containerColor by animateColorAsState(
        targetValue = when (status) {
            SyncIndicatorState.SAVED_ON_DEVICE -> MaterialTheme.colorScheme.surfaceVariant
            SyncIndicatorState.SYNCED -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f)
            SyncIndicatorState.SYNCING -> MaterialTheme.colorScheme.primaryContainer
            SyncIndicatorState.SYNC_FAILED -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.90f)
        },
        label = "sync_bg"
    )
    val contentColor by animateColorAsState(
        targetValue = when (status) {
            SyncIndicatorState.SAVED_ON_DEVICE -> MaterialTheme.colorScheme.onSurfaceVariant
            SyncIndicatorState.SYNCED -> MaterialTheme.colorScheme.onSecondaryContainer
            SyncIndicatorState.SYNCING -> MaterialTheme.colorScheme.onPrimaryContainer
            SyncIndicatorState.SYNC_FAILED -> MaterialTheme.colorScheme.onErrorContainer
        },
        label = "sync_fg"
    )
    val label = when (status) {
        SyncIndicatorState.SAVED_ON_DEVICE -> stringResource(R.string.sync_saved_on_device)
        SyncIndicatorState.SYNCED -> stringResource(R.string.sync_synced)
        SyncIndicatorState.SYNCING -> stringResource(R.string.sync_syncing)
        SyncIndicatorState.SYNC_FAILED -> stringResource(R.string.sync_failed)
    }
    val icon = when (status) {
        SyncIndicatorState.SAVED_ON_DEVICE -> Icons.Outlined.PhoneAndroid
        SyncIndicatorState.SYNCED -> Icons.Outlined.CloudDone
        SyncIndicatorState.SYNCING -> Icons.Outlined.CloudSync
        SyncIndicatorState.SYNC_FAILED -> Icons.Outlined.SyncProblem
    }

    if (onClick != null) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(999.dp),
            color = containerColor,
            border = BorderStroke(1.dp, contentColor.copy(alpha = 0.2f)),
            modifier = modifier.testTag("sync_status_pill")
        ) {
            SyncPillContent(icon = icon, label = label, contentColor = contentColor)
        }
    } else {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = containerColor,
            border = BorderStroke(1.dp, contentColor.copy(alpha = 0.2f)),
            modifier = modifier.testTag("sync_status_pill")
        ) {
            SyncPillContent(icon = icon, label = label, contentColor = contentColor)
        }
    }
}

@Composable
private fun SyncPillContent(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    contentColor: Color
) {
    Row(
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = contentColor
        )
    }
}

@Composable
fun MemberAvatarCircle(
    displayName: String,
    email: String,
    size: Dp = 32.dp,
    borderColor: Color = MaterialTheme.colorScheme.surface,
    modifier: Modifier = Modifier
) {
    val bgColor = avatarColorFor(email.ifBlank { displayName })
    val initials = avatarInitials(displayName, email)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bgColor)
            .border(1.5.dp, borderColor, CircleShape)
    ) {
        Text(
            text = initials,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.36f).sp,
            maxLines = 1
        )
    }
}

@Composable
fun CollaboratorAvatarStack(
    profiles: List<ProjectMemberProfile>,
    maxVisible: Int = 4,
    avatarSize: Dp = 26.dp,
    modifier: Modifier = Modifier
) {
    if (profiles.isEmpty()) return
    val visible = profiles.take(maxVisible)
    val overflow = (profiles.size - maxVisible).coerceAtLeast(0)
    val overlapStep = avatarSize * 0.68f
    val totalCount = visible.size + if (overflow > 0) 1 else 0
    val totalWidth = avatarSize + overlapStep * (totalCount - 1)

    Box(
        modifier = modifier
            .width(totalWidth)
            .testTag("collaborator_avatar_stack")
    ) {
        visible.forEachIndexed { idx, profile ->
            MemberAvatarCircle(
                displayName = profile.displayName,
                email = profile.email,
                size = avatarSize,
                modifier = Modifier.offset(x = overlapStep * idx)
            )
        }
        if (overflow > 0) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .offset(x = overlapStep * visible.size)
                    .size(avatarSize)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape)
            ) {
                Text(
                    text = "+$overflow",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = (avatarSize.value * 0.34f).sp,
                    maxLines = 1
                )
            }
        }
    }
}
