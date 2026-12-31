package com.mohammedsamir.halaqati.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiEmphasizedDecelerate
import com.mohammedsamir.halaqati.ui.theme.HalaqatiSpatialSpring
import com.mohammedsamir.halaqati.ui.theme.LocalReducedMotion

/**
 * RC75: the top of the teacher / admin home. One rich emerald card instead of a plain white note plus a grey button:
 * the day's message with its icon, the numbers that matter (present, waiting), and one clear start button.
 * While data is loading the button says so (it never claims "day off"), and a day off is shown in plain words.
 */
@Composable
fun TodayHeroCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    loaded: Boolean,
    offDay: Boolean,
    waitingForSession: Boolean,
    present: Int,
    waiting: Int,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
    greeting: String = "",
    verse: String = "",
    verseSource: String = "",
    photo: String? = null,
    photoName: String = "",
    heard: Int = 0,
    refreshing: Boolean = false,
    recitationsPending: Boolean = false,
) {
    val reduced = LocalReducedMotion.current
    val antiqueGold = HalaqatiDesignColors.AntiqueGold
    val heroSubtitleColor = lerp(Color.White, MaterialTheme.colorScheme.primary, 0.10f)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (verse.isNotBlank() || greeting.isNotBlank()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 1.5.dp,
                border = androidx.compose.foundation.BorderStroke(1.dp, antiqueGold.copy(alpha = 0.50f)),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (greeting.isNotBlank()) {
                        Text(
                            greeting,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    androidx.compose.foundation.Image(
                        painter = androidx.compose.ui.res.painterResource(id = com.mohammedsamir.halaqati.R.drawable.hq_divider_gold),
                        contentDescription = null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth(0.45f).height(8.dp),
                    )
                    if (verse.isNotBlank()) {
                        Text(
                            verse,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (verseSource.isNotBlank()) {
                        Text(
                            verseSource,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(
                    animationSpec = if (reduced) snap() else spring(dampingRatio = 0.78f, stiffness = 420f),
                ),
            shape = RoundedCornerShape(24.dp),
            color = Color.Transparent,
            shadowElevation = 2.dp,
            border = androidx.compose.foundation.BorderStroke(1.dp, antiqueGold.copy(alpha = 0.55f)),
        ) {
            Box(Modifier.fillMaxWidth().nourHeroFill(MaterialTheme.colorScheme.primary)) {
                Column(
                    Modifier.fillMaxWidth().padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        HalaqatiGradientIconMedallion(
                            gradientColors = listOf(HalaqatiDesignColors.Gold, antiqueGold),
                            ringColor = antiqueGold,
                            iconTint = HalaqatiDesignColors.GoldCtaInk,
                            iconVector = icon,
                            sizeDp = 50.dp,
                            iconSizeDp = 26.dp,
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(title, modifier = Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (loaded && refreshing) {
                                    Icon(
                                        imageVector = Icons.Default.Sync,
                                        contentDescription = "جارٍ تحديث بيانات اليوم",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp).halaqatiSpin(active = true),
                                    )
                                }
                            }
                            if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = heroSubtitleColor, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (loaded && !offDay) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HeroNumber("حاضر اليوم", present, Modifier.weight(1f))
                        HeroNumber("بانتظارك", waiting, Modifier.weight(1f), pending = recitationsPending)
                        HeroRing(heard, present, pending = recitationsPending)
                    }
                    Button(
                        onClick = onStart,
                        enabled = loaded && !offDay,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = HalaqatiDesignColors.GoldCtaBg,
                            contentColor = HalaqatiDesignColors.GoldCtaInk,
                            disabledContainerColor = Color.White.copy(alpha = .85f),
                            disabledContentColor = Color(com.mohammedsamir.halaqati.ui.theme.HalaqatiPalette.LIGHT.onSurfaceVariant),
                        ),
                    ) {
                        if (!loaded) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.5.dp, color = Color(com.mohammedsamir.halaqati.ui.theme.HalaqatiPalette.LIGHT.onSurfaceVariant))
                        else Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            when {
                                !loaded -> "جارٍ تجهيز بيانات اليوم…"
                                offDay -> "اليوم إجازة"
                                waitingForSession -> "ابدأ جلسة اليوم"
                                else -> "فتح جلسة اليوم"
                            },
                            fontWeight = FontWeight.ExtraBold,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroNumber(label: String, value: Int, modifier: Modifier = Modifier, pending: Boolean = false) {
    val reduced = LocalReducedMotion.current
    Surface(modifier, shape = RoundedCornerShape(16.dp), color = Color.White.copy(alpha = .16f)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (pending) {
                Text(
                    "—",
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontFamily = com.mohammedsamir.halaqati.ui.theme.CairoFamily,
                        fontFeatureSettings = "tnum",
                    ),
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false,
                )
            } else if (reduced) {
                Text(
                    animatedCountText(value.toString()),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontFamily = com.mohammedsamir.halaqati.ui.theme.CairoFamily,
                        fontFeatureSettings = "tnum",
                    ),
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false,
                )
            } else {
                AnimatedContent(
                    targetState = value,
                    transitionSpec = {
                        val direction = if (targetState >= initialState) 1 else -1
                        (slideInVertically(tween(220, easing = HalaqatiEmphasizedDecelerate)) { height -> direction * height } +
                            fadeIn(tween(180, easing = HalaqatiEmphasizedDecelerate)))
                            .togetherWith(
                                slideOutVertically(tween(190, easing = HalaqatiEmphasizedDecelerate)) { height -> -direction * height } +
                                    fadeOut(tween(130, easing = HalaqatiEmphasizedDecelerate)),
                            ) using SizeTransform(clip = true)
                    },
                    label = "hero-counter-roll",
                ) { current ->
                    Text(
                        animatedCountText(current.toString()),
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontFamily = com.mohammedsamir.halaqati.ui.theme.CairoFamily,
                            fontFeatureSettings = "tnum",
                        ),
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** RC90: how much of today's present students already recited (a thin white ring with the percentage). */
@Composable
private fun HeroRing(done: Int, total: Int, modifier: Modifier = Modifier, pending: Boolean = false) {
    val reduced = LocalReducedMotion.current
    val target = if (!pending && total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
    val p by animateFloatAsState(
        targetValue = target,
        animationSpec = if (reduced) snap() else HalaqatiSpatialSpring,
        label = "hero-ring-progress",
    )
    Box(modifier.size(52.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round)
            val inset = 3.dp.toPx()
            val topLeft = Offset(inset, inset)
            val area = Size(size.width - inset * 2, size.height - inset * 2)
            drawArc(Color.White.copy(alpha = .25f), 0f, 360f, false, topLeft, area, style = stroke)
            if (!pending) drawArc(Color.White, -90f, 360f * p, false, topLeft, area, style = stroke)
        }
        Text(
            if (pending) "—" else "${(target * 100).toInt()}%",
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.ExtraBold,
            color = Color.White,
            maxLines = 1,
            softWrap = false,
        )
    }
}
