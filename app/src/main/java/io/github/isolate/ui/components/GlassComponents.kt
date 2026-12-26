package io.github.isolate.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.isolate.R
import io.github.isolate.data.ProfileTab
import io.github.isolate.ui.theme.GlassBase
import io.github.isolate.ui.theme.GlassBorderStrong
import io.github.isolate.ui.theme.GlassBorderSubtle
import io.github.isolate.ui.theme.PureBlack
import io.github.isolate.ui.theme.TextPrimary
import io.github.isolate.ui.theme.TextSecondary

/**
 * Translucent liquid-glass container over pure AMOLED black with a directional
 * specular edge gradient and subtle top-down light sheen.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    contentPadding: PaddingValues = PaddingValues(16.dp),
    highlighted: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val borderBrush = remember(highlighted) {
        Brush.linearGradient(
            colors = if (highlighted) {
                listOf(
                    Color.White.copy(alpha = 0.28f),
                    Color.White.copy(alpha = 0.10f),
                    Color.White.copy(alpha = 0.04f)
                )
            } else {
                listOf(
                    Color.White.copy(alpha = 0.18f),
                    Color.White.copy(alpha = 0.06f),
                    Color.White.copy(alpha = 0.03f)
                )
            }
        )
    }

    val fillBrush = remember(highlighted) {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (highlighted) 0.09f else 0.065f),
                GlassBase.copy(alpha = 0.78f),
                GlassBase.copy(alpha = 0.65f)
            )
        )
    }

    Column(
        modifier = modifier
            .clip(shape)
            .background(fillBrush)
            .border(width = 0.75.dp, brush = borderBrush, shape = shape)
            .padding(contentPadding),
        content = content
    )
}

@Composable
fun GlassPillChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg by animateColorAsState(
        targetValue = if (selected) TextPrimary else Color.White.copy(alpha = 0.05f),
        label = "chipBg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) PureBlack else TextSecondary,
        label = "chipFg"
    )
    val border = if (selected) {
        BorderStroke(0.75.dp, TextPrimary)
    } else {
        BorderStroke(0.75.dp, GlassBorderSubtle)
    }

    Surface(
        modifier = modifier.clip(CircleShape),
        shape = CircleShape,
        color = bg,
        border = border,
        onClick = onClick
    ) {
        Text(
            text = text,
            color = fg,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
        )
    }
}

@Composable
fun GlassIconButton(
    iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    tint: Color = TextPrimary
) {
    Surface(
        modifier = modifier.size(size),
        shape = CircleShape,
        color = Color.White.copy(alpha = 0.06f),
        border = BorderStroke(0.75.dp, GlassBorderStrong.copy(alpha = 0.18f)),
        onClick = onClick
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
fun SegmentedProfileTabs(
    selectedTab: ProfileTab,
    workCount: Int,
    onTabSelected: (ProfileTab) -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        shape = CircleShape,
        contentPadding = PaddingValues(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TabSegment(
                label = "Personal (Main)",
                iconRes = R.drawable.ic_user,
                selected = selectedTab == ProfileTab.PERSONAL,
                onClick = { onTabSelected(ProfileTab.PERSONAL) },
                modifier = Modifier.weight(1f)
            )
            TabSegment(
                label = if (workCount > 0) "Work Space ($workCount)" else "Work Space",
                iconRes = R.drawable.ic_briefcase,
                selected = selectedTab == ProfileTab.WORK,
                onClick = { onTabSelected(ProfileTab.WORK) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun TabSegment(
    label: String,
    iconRes: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg by animateColorAsState(
        targetValue = if (selected) Color.White.copy(alpha = 0.16f) else Color.Transparent,
        label = "tabBg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) TextPrimary else TextSecondary,
        label = "tabFg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) Color.White.copy(alpha = 0.22f) else Color.Transparent,
        label = "tabBorder"
    )

    Row(
        modifier = modifier
            .height(40.dp)
            .clip(CircleShape)
            .background(bg)
            .border(0.75.dp, borderColor, CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier
                .padding(end = 6.dp)
                .size(15.dp)
        )
        Text(
            text = label,
            color = contentColor,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1
        )
    }
}

@Composable
fun MicroTag(
    label: String,
    modifier: Modifier = Modifier,
    containerColor: Color = Color.White.copy(alpha = 0.08f),
    contentColor: Color = TextSecondary
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(containerColor)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = contentColor,
            style = MaterialTheme.typography.labelSmall
        )
    }
}

@Composable
fun AmbientBlackBackdrop(content: @Composable BoxScope.() -> Unit) {
    val ambientGlow = remember {
        Brush.verticalGradient(
            colorStops = arrayOf(
                0.0f to Color.White.copy(alpha = 0.055f),
                0.28f to Color.White.copy(alpha = 0.015f),
                0.55f to PureBlack,
                1.0f to PureBlack
            )
        )
    }
    Box(
        modifier = Modifier
            .background(PureBlack)
            .background(ambientGlow),
        content = content
    )
}
