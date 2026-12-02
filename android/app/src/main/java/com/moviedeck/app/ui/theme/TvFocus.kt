package com.moviedeck.app.ui.theme

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.focus.onFocusChanged

/**
 * Android TV / D-pad focus treatment: an accent ring + gentle scale-in whenever
 * this element receives keyboard focus. Apply alongside `.clickable { }`.
 */
fun Modifier.tvFocused(
    shape: Shape = RoundedCornerShape(14.dp),
    focusColor: Color? = null,
    scale: Float = 1.04f
): Modifier = composed {
    val palette = LocalDeckPalette.current
    val ringColor = focusColor ?: palette.accent
    var isFocused by remember { mutableStateOf(false) }
    val scaleAnim by animateFloatAsState(
        targetValue = if (isFocused) scale else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "tvFocusScale"
    )
    this
        .zIndex(if (isFocused) 1f else 0f)
        .scale(scaleAnim)
        .clip(shape)
        .border(
            width = if (isFocused) 2.5.dp else 0.dp,
            color = if (isFocused) ringColor else Color.Transparent,
            shape = shape
        )
        .padding(0.dp)
        .onFocusChanged { isFocused = it.isFocused }
}
