package com.mohammedsamir.halaqati.ui.components

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.ui.sessions.EducationScoreRules
import kotlin.math.roundToInt

/** A discrete native slider; the neutral thumb position is not a recorded score. */
@Composable
fun EducationRatingSlider(label: String, score: Int?, enabled: Boolean, onCommit: (Int) -> Unit, modifier: Modifier = Modifier) {
    var draft by remember(score) { mutableFloatStateOf((score ?: 3).toFloat()) }
    var touched by remember(score) { mutableStateOf(false) }
    val visibleScore = if (touched) draft.roundToInt() else score
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    Surface(modifier = modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceVariant,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp)) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
            SpatialScoreText(visibleScore?.let { "$it/5 · ${EducationScoreRules.label(it)}" } ?: "غير مقيّم",
                color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = draft,
            onValueChange = { draft = it; touched = true },
            onValueChangeFinished = { if (touched) {
                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick)
                onCommit(draft.roundToInt().coerceIn(1,5))
            } },
            enabled = enabled,
            valueRange = 1f..5f,
            steps = 3,
            modifier = Modifier.fillMaxWidth().semantics {
                contentDescription = label
                stateDescription = visibleScore?.let { "$it من 5" } ?: "غير مقيّم"
            },
        )
    }
}
}
