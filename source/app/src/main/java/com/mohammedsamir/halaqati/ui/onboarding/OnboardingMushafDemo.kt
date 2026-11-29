package com.mohammedsamir.halaqati.ui.onboarding

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mohammedsamir.halaqati.quran.MushafEngine
import com.mohammedsamir.halaqati.quran.TilawahMark
import com.mohammedsamir.halaqati.ui.screens.MushafScreenContent

/** Uses exactly the shipped DigitalKhatt renderer and production tools, with a disposable in-memory ledger. */
@Composable
internal fun OnboardingMushafDemo() {
    var mode by remember { mutableIntStateOf(0) }
    Surface(Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("جرّب المصحف الحقيقي", style = MaterialTheme.typography.titleLarge)
            Text("صفحة الفاتحة من المصحف المعتمد، دون اتصال أو حفظ في الحساب.")
            Button(onClick = { mode = 1 }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("تجربة علامات الحفظ")
            }
            OutlinedButton(onClick = { mode = 2 }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("تجربة التلاوة والتجويد")
            }
            Text("خطأ وتلقين وتراجع • لحن جلي وخفي وتصحيح", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (mode != 0) key(mode) {
        DemoMushafDialog(tilawah = mode == 2, onDismiss = { mode = 0 })
    }
}

@Composable
private fun DemoMushafDialog(tilawah: Boolean, onDismiss: () -> Unit) {
    val session = remember { MushafEngine.Session(1) }
    var counts by remember { mutableStateOf(0 to 0) }
    var marks by remember { mutableStateOf<List<TilawahMark>>(emptyList()) }
    val displayedCounts = if (tilawah) marks.filter { it.category.major }.sumOf { it.occurrences } to 0 else counts
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        MushafScreenContent(
            session = session, rangeStartPage = 1,
            counters = { displayedCounts }, score = { null },
            inRange = { _, _, page -> page == 1 },
            onMark = { error, prompt -> counts = (counts.first + error) to (counts.second + prompt) },
            onDismiss = onDismiss, rangeEndPage = 1,
            tilawahMarks = if (tilawah) marks else null, demoMode = true,
            onTilawahMarksChange = { next -> marks = next },
        )
    }
}
