package com.android.abdullah.voicerecorder.mp3.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Stable
class TvNavFocusRefs {
    val header: FocusRequester = FocusRequester()
    val moreOptions: FocusRequester = FocusRequester()
    val recordTab: FocusRequester = FocusRequester()
    val libraryTab: FocusRequester = FocusRequester()
    val recordTitle: FocusRequester = FocusRequester()
    val recordButton: FocusRequester = FocusRequester()
    val centerTransportButton: FocusRequester = FocusRequester()
    val discardButton: FocusRequester = FocusRequester()
    val saveButton: FocusRequester = FocusRequester()
    val libraryFirstTarget: FocusRequester = FocusRequester()
}

@Composable
fun rememberTvNavFocusRefs(): TvNavFocusRefs = remember { TvNavFocusRefs() }

fun Modifier.tvFocusHighlight(
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(16.dp),
    borderWidth: Dp = 2.5.dp,
    focusedScale: Float = 1.03f,
    focusColor: Color? = null
): Modifier = if (!enabled) {
    this
} else {
    composed {
        var isFocused by remember { mutableStateOf(false) }
        val resolvedColor = focusColor ?: MaterialTheme.colorScheme.primary
        this
            .onFocusChanged { state -> isFocused = state.isFocused }
            .then(
                if (isFocused) {
                    Modifier
                        .scale(focusedScale)
                        .border(width = borderWidth, color = resolvedColor, shape = shape)
                } else {
                    Modifier
                }
            )
    }
}
