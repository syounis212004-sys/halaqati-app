package com.mohammedsamir.halaqati.ui.onboarding

import android.content.res.Configuration
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.ui.theme.HalaqatiTheme
import com.mohammedsamir.halaqati.data.UiPreferences
import com.mohammedsamir.halaqati.data.MotionLevel
import com.mohammedsamir.halaqati.data.ThemeMode

class OnboardingStoryboardProvider : PreviewParameterProvider<StoryboardPage> {
    override val values = storyboardPages.asSequence()
}
@Preview(name = "Compact light", showBackground = true, widthDp = 360, heightDp = 640)
@Preview(name = "Phone dark", showBackground = true, widthDp = 411, heightDp = 900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Tablet", showBackground = true, widthDp = 800, heightDp = 1024)
@Composable
fun OnboardingStoryboardPreview(@PreviewParameter(OnboardingStoryboardProvider::class) page: StoryboardPage) {
    val (role, chapter) = previewRoute(storyboardPages.indexOf(page))
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    HalaqatiTheme(UiPreferences.defaults().copy(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, motion = MotionLevel.REDUCED)) {
        OnboardingScreen({}, {}, initialRole = role, initialPage = chapter)
    }
}
