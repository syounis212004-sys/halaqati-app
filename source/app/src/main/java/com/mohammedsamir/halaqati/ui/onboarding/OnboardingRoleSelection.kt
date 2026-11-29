package com.mohammedsamir.halaqati.ui.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.SupervisorAccount
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.ui.components.PatternLevel
import com.mohammedsamir.halaqati.ui.components.nourPattern

private val roleIcons: List<ImageVector> = listOf(Icons.Default.School, Icons.Default.SupervisorAccount, Icons.Default.Person, Icons.Default.Groups, Icons.Default.Favorite)

@Composable
internal fun RoleSelection(selected: Int, onSelect: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        roleOrder.forEach { i ->
            val chosen = selected == i
            val tone = when (i) {
                1, 4 -> c.tertiaryContainer to c.onTertiaryContainer
                2 -> c.secondaryContainer to c.onSecondaryContainer
                else -> c.primaryContainer to c.onPrimaryContainer
            }
            Surface(onClick = { onSelect(i) }, modifier = Modifier.fillMaxWidth().heightIn(min = 76.dp)
                .semantics { stateDescription = if (chosen) "محدد" else "غير محدد" },
                shape = RoundedCornerShape(22.dp), color = if (chosen) tone.first else c.surface,
                contentColor = if (chosen) tone.second else c.onSurface,
                border = BorderStroke(if (chosen) 2.dp else 1.dp, if (chosen) c.primary else c.outlineVariant),
                shadowElevation = if (chosen) 3.dp else 1.dp) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(shape = RoundedCornerShape(15.dp), color = tone.first, contentColor = tone.second) {
                        Box(Modifier.size(48.dp).nourPattern(PatternLevel.Tile, tone.second), contentAlignment = Alignment.Center) {
                            Icon(roleIcons[i], contentDescription = null, modifier = Modifier.size(26.dp))
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(roles[i], style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(roleDescriptions[i], style = MaterialTheme.typography.bodySmall)
                    }
                    if (chosen) Text("✓", fontWeight = FontWeight.Bold, color = tone.second)
                }
            }
        }
    }
}
