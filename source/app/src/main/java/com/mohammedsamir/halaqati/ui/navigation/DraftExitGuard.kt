package com.mohammedsamir.halaqati.ui.navigation

import androidx.compose.runtime.*
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.mohammedsamir.halaqati.ui.components.HalaqatiAlertDialog

internal class DraftExitGuard {
    private data class State(val dirty: Boolean, val saving: Boolean)
    private val forms = mutableStateMapOf<Any,State>()
    var pending by mutableStateOf<(() -> Unit)?>(null)
        private set
    var savingNotice by mutableStateOf(false)
        private set
    val hasDraft: Boolean get() = forms.values.any { it.dirty || it.saving }
    fun register(key: Any, dirty: Boolean, saving: Boolean) { forms[key] = State(dirty,saving) }
    fun unregister(key: Any) { forms.remove(key) }
    fun request(action: () -> Unit) {
        if (forms.values.any { it.saving }) { savingNotice = true; return }
        if (forms.values.any { it.dirty }) pending = action else action()
    }
    fun cancel() { pending = null; savingNotice = false }
    fun confirm() {
        val action = pending
        pending = null
        if (forms.values.any { it.saving }) { savingNotice = true; return }
        action?.invoke()
    }
}
internal val LocalDraftExitGuard = staticCompositionLocalOf<DraftExitGuard?> { null }

@Composable
internal fun RegisterDraftExit(dirty: Boolean, saving: Boolean) {
    val guard = LocalDraftExitGuard.current ?: return
    val key = remember { Any() }
    DisposableEffect(guard,key) { onDispose { guard.unregister(key) } }
    SideEffect { guard.register(key,dirty,saving) }
}

@Composable
internal fun DraftExitDialog(guard: DraftExitGuard) {
    if (guard.savingNotice) HalaqatiAlertDialog(
        onDismissRequest = guard::cancel,
        title = { Text("الحفظ جارٍ") },
        text = { Text("انتظر اكتمال عملية الحفظ قبل مغادرة الصفحة.") },
        confirmButton = { TextButton(onClick = guard::cancel) { Text("حسنًا") } }
    ) else if (guard.pending != null) HalaqatiAlertDialog(
        onDismissRequest = guard::cancel,
        title = { Text("تغييرات غير محفوظة") },
        text = { Text("هل تريد مغادرة النموذج دون حفظ التغييرات؟") },
        confirmButton = { TextButton(onClick = guard::confirm) { Text("مغادرة دون حفظ") } },
        dismissButton = { TextButton(onClick = guard::cancel) { Text("متابعة التحرير") } }
    )
}
