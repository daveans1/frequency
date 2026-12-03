package com.daveans.frequency.core.design.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.daveans.frequency.core.design.theme.FrequencyDimens
import com.daveans.frequency.core.design.theme.FrequencyTheme

/**
 * An icon-only button. It always has a screen-reader name, shows that name as a tooltip on
 * long press, and has a 48 dp touch area whatever the icon size.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FrequencyIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = FrequencyTheme.colors.text,
    enabled: Boolean = true,
    iconSize: Dp = 24.dp,
    buttonSize: Dp = FrequencyDimens.MinTouchTarget,
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(contentDescription) } },
        state = rememberTooltipState(),
        modifier = modifier,
    ) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.size(buttonSize),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) tint else tint.copy(alpha = 0.38f),
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

/**
 * The account photo, top right of every tab. Signed out (all of phase 0) it shows a generic
 * person icon.
 */
@Composable
fun AccountAvatarButton(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconButton(onClick = onClick, modifier = modifier.size(FrequencyDimens.MinTouchTarget)) {
        val photo = LocalAccountPhoto.current
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(FrequencyTheme.colors.surface)
                .semantics { this.contentDescription = contentDescription },
            contentAlignment = Alignment.Center,
        ) {
            if (photo != null) {
                Cover(resizeThumbnail(photo, 102), size = 34.dp, shape = CircleShape)
            } else {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = null,
                    tint = FrequencyTheme.colors.textSecondary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

/** The signed-in YouTube Music account's photo, shown on the account button on every tab. */
val LocalAccountPhoto = staticCompositionLocalOf<String?> { null }
