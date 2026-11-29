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

class OnboardingStoryboardProvider : PreviewParameterProvider<StoryboardPage> {
    override val values = storyboardPages.asSequence()
}
@Preview(name = "Storyboard light", showBackground = true, widthDp = 360, heightDp = 780)
@Preview(name = "Storyboard dark", showBackground = true, widthDp = 360, heightDp = 780, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun OnboardingStoryboardPreview(@PreviewParameter(OnboardingStoryboardProvider::class) page: StoryboardPage) {
    HalaqatiTheme {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(page.title, style = MaterialTheme.typography.headlineMedium)
                Text(page.subtitle)
                OnboardingScene(page)
            }
        }
    }
}
