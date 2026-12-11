package ir.thepoo7an.north.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.thepoo7an.north.ui.theme.NorthColors

/**
 * The control language: translucent "glass" capsules and circles floating over the image,
 * a cream fill on whatever is selected, and one amber accent. Everything is sized for a
 * thumb and returns a real content description so TalkBack has something to say.
 */

/** Capsule label, e.g. "4:3" or "Natural". [selected] turns it into a solid cream chip. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun GlassPill(
    text: String,
    selected: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    Text(
        text,
        color = if (selected) NorthColors.Black else NorthColors.Cream,
        style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) NorthColors.Cream else NorthColors.Glass)
            .border(1.dp, if (selected) Color.Transparent else NorthColors.Stroke, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .then(
                if (onLongClick != null)
                    Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
                else Modifier,
            )
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

/** Circular glass icon button, used for the toggles that overlay the viewfinder. */
@Composable
fun GlassIcon(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    selected: Boolean = false,
    size: Dp = 38.dp,
    modifier: Modifier = Modifier,
    badge: String? = null,
) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(if (selected) NorthColors.Cream else NorthColors.Glass)
            .border(1.dp, if (selected) Color.Transparent else NorthColors.Stroke, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = if (selected) NorthColors.Black else NorthColors.Cream,
            modifier = Modifier.size(size * 0.5f))
        // Tiny state read-out (flash mode, EV value) in the corner of the button.
        if (badge != null) {
            Text(badge, color = NorthColors.Amber, fontSize = 8.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 3.dp, bottom = 1.dp))
        }
    }
}

/** Large round action next to the shutter (adjust, library). */
@Composable
fun RoundAction(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    selected: Boolean = false,
    busy: Boolean = false,
    size: Dp = 52.dp,
) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(if (selected) NorthColors.Cream else NorthColors.SurfaceHigh)
            .clickable(enabled = !busy, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(size * 0.4f), color = NorthColors.Cream, strokeWidth = 2.dp)
        } else {
            Icon(icon, description, tint = if (selected) NorthColors.Black else NorthColors.Cream,
                modifier = Modifier.size(size * 0.44f))
        }
    }
}

/**
 * Shutter: a ring with a filled centre. Video mode tints the ring red; while recording the
 * centre becomes a rounded square and a live timer sits above the ring.
 */
@Composable
fun ShutterButton(
    video: Boolean,
    recording: Boolean,
    busy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    countdown: Int = 0,
) {
    val ring = if (video) NorthColors.Record else NorthColors.Cream
    val centre = when {
        video && recording -> NorthColors.Record
        video -> NorthColors.Record
        else -> NorthColors.Cream
    }
    Box(
        modifier
            .size(78.dp)
            .clip(CircleShape)
            .border(3.dp, ring, CircleShape)
            .padding(7.dp)
            .clip(if (recording) RoundedCornerShape(10.dp) else CircleShape)
            .background(if (busy) NorthColors.TextFaint else centre)
            .clickable(enabled = !busy, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        when {
            countdown > 0 -> Text("$countdown", color = NorthColors.Black, fontSize = 26.sp,
                fontWeight = FontWeight.SemiBold)
            busy -> CircularProgressIndicator(Modifier.size(22.dp), color = NorthColors.Black, strokeWidth = 2.dp)
        }
    }
}

/**
 * Slider in the style of the reference app: label on the left, the value while dragging,
 * a fat rounded track, and the label doubles as a reset button.
 */
@Composable
fun NorthSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                color = NorthColors.TextDim,
                style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onReset)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
            Spacer(Modifier.weight(1f))
            Text(
                formatValue(value),
                color = NorthColors.Cream.copy(alpha = 0.9f),
                style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
            )
        }
        androidx.compose.material3.Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = androidx.compose.material3.SliderDefaults.colors(
                thumbColor = NorthColors.Cream,
                activeTrackColor = NorthColors.Cream,
                inactiveTrackColor = NorthColors.Stroke,
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent,
            ),
            modifier = Modifier.fillMaxWidth().height(28.dp),
        )
    }
}

private fun formatValue(v: Float): String {
    val rounded = (v * 100).toInt() / 100f
    return if (rounded > 0) "+$rounded" else rounded.toString()
}

/** Small translucent grabber at the top of the bottom sheet. */
@Composable
fun Grabber(modifier: Modifier = Modifier) {
    Box(
        modifier
            .padding(top = 8.dp, bottom = 8.dp)
            .size(width = 36.dp, height = 4.dp)
            .clip(RoundedCornerShape(50))
            .background(NorthColors.TextFaint),
    )
}

/** Two-way switch in the sheet header (Presets / Layers). */
@Composable
fun SegmentedTabs(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(NorthColors.SurfaceHigh)
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labels.forEachIndexed { i, label ->
            val active = i == selected
            Text(
                label,
                color = if (active) NorthColors.Black else NorthColors.TextDim,
                fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                fontSize = 12.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (active) NorthColors.Cream else Color.Transparent)
                    .clickable { onSelect(i) }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
    }
}

/** Three-by-three rule-of-thirds overlay. */
@Composable
fun GridOverlay(color: Color = NorthColors.TextFaint) {
    Canvas(Modifier.fillMaxSize()) {
        for (k in 1..2) {
            val x = size.width * k / 3f
            val y = size.height * k / 3f
            drawLine(color, Offset(x, 0f), Offset(x, size.height), 1f)
            drawLine(color, Offset(0f, y), Offset(size.width, y), 1f)
        }
    }
}

/** Numbered badge used for layer chips ("1", "2", …). */
@Composable
fun NumberBadge(n: Int, active: Boolean) {
    Box(
        Modifier
            .size(18.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(if (active) NorthColors.Amber else NorthColors.Stroke),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "$n",
            color = if (active) NorthColors.Black else NorthColors.Cream,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
