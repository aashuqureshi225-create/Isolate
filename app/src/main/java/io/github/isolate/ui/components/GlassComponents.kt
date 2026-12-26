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
 * Calm, translucent obsidian card over pure AMOLED black with subtle hairline border.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    contentPadding: PaddingValues = PaddingValues(16.dp),
    highlighted: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val borderColor = if (highlighted) {
        Color.White.copy(alpha = 0.16f)
    } else {
        Color.White.copy(alpha = 0.075f)
    }

    val fillColor = if (highlighted) {
        Color(0xFF151518)
    } else {
        GlassBase.copy(alpha = 0.72f)
    }

    Column(
        modifier = modifier
            .clip(shape)
            .background(fillColor)
            .border(width = 0.75.dp, color = borderColor, shape = shape)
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
        targetValue = if (selected) TextPrimary else Color.White.copy(alpha = 0.06f),
        label = "chipBg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) PureBlack else TextSecondary,
        label = "chipFg"
    )

    Surface(
        modifier = modifier.clip(CircleShape),
        shape = CircleShape,
        color = bg,
        border = if (selected) null else BorderStroke(0.5.dp, GlassBorderSubtle),
        onClick = onClick
    ) {
        Text(
            text = text,
            color = fg,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }
}

@Composable
fun GlassIconButton(
    iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    tint: Color = TextPrimary
) {
    Surface(
        modifier = modifier.size(size),
        shape = CircleShape,
        color = Color.White.copy(alpha = 0.06f),
        border = BorderStroke(0.5.dp, GlassBorderStrong.copy(alpha = 0.14f)),
        onClick = onClick
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(17.dp)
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
                label = if (workCount > 0) "Work ($workCount)" else "Work Space",
                iconRes = R.drawable.ic_briefcase,
                selected = selectedTab == ProfileTab.WORK,
                onClick = { onTabSelected(ProfileTab.WORK) },
                modifier = Modifier.weight(1f)
            )
            TabSegment(
                label = "Add Apps",
                iconRes = R.drawable.ic_plus,
                selected = selectedTab == ProfileTab.PERSONAL,
                onClick = { onTabSelected(ProfileTab.PERSONAL) },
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
        targetValue = if (selected) Color.White.copy(alpha = 0.14f) else Color.Transparent,
        label = "tabBg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) TextPrimary else TextSecondary,
        label = "tabFg"
    )

    Row(
        modifier = modifier
            .height(40.dp)
            .clip(CircleShape)
            .background(bg)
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
            .padding(horizontal = 7.dp, vertical = 2.dp),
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
    val subtleTop = remember {
        Brush.verticalGradient(
            colorStops = arrayOf(
                0.0f to Color.White.copy(alpha = 0.035f),
                0.24f to PureBlack,
                1.0f to PureBlack
            )
        )
    }
    Box(
        modifier = Modifier
            .background(PureBlack)
            .background(subtleTop),
        content = content
    )
}
