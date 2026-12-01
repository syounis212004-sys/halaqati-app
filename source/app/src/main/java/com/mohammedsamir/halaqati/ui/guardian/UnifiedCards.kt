package com.mohammedsamir.halaqati.ui.guardian

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.CardColors
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonElevation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape

/** Package-local API preserved; shared implementation is in components/UnifiedCardsImpl.kt. */
@Composable
fun Card(
    modifier: Modifier = Modifier,
    shape: Shape? = null,
    colors: CardColors? = null,
    elevation: androidx.compose.material3.CardElevation? = null,
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit,
) = com.mohammedsamir.halaqati.ui.components.unifiedCard(modifier = modifier, shape = shape, colors = colors, elevation = elevation, border = border, content = content)

@Composable
fun Card(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape? = null,
    colors: CardColors? = null,
    elevation: androidx.compose.material3.CardElevation? = null,
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit,
) = com.mohammedsamir.halaqati.ui.components.unifiedCard(onClick = onClick, enabled = enabled, modifier = modifier, shape = shape, colors = colors, elevation = elevation, border = border, content = content)

@Composable
fun ElevatedCard(
    modifier: Modifier = Modifier,
    shape: Shape? = null,
    colors: CardColors? = null,
    elevation: androidx.compose.material3.CardElevation? = null,
    content: @Composable ColumnScope.() -> Unit,
) = com.mohammedsamir.halaqati.ui.components.unifiedElevatedCard(modifier = modifier, shape = shape, colors = colors, elevation = elevation, content = content)

@Composable
fun ElevatedCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape? = null,
    colors: CardColors? = null,
    elevation: androidx.compose.material3.CardElevation? = null,
    content: @Composable ColumnScope.() -> Unit,
) = com.mohammedsamir.halaqati.ui.components.unifiedElevatedCard(onClick = onClick, enabled = enabled, modifier = modifier, shape = shape, colors = colors, elevation = elevation, content = content)

@Composable
fun OutlinedCard(
    modifier: Modifier = Modifier,
    shape: Shape? = null,
    colors: CardColors? = null,
    elevation: androidx.compose.material3.CardElevation? = null,
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit,
) = com.mohammedsamir.halaqati.ui.components.unifiedOutlinedCard(modifier = modifier, shape = shape, colors = colors, elevation = elevation, border = border, content = content)

@Composable
fun OutlinedCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape? = null,
    colors: CardColors? = null,
    elevation: androidx.compose.material3.CardElevation? = null,
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit,
) = com.mohammedsamir.halaqati.ui.components.unifiedOutlinedCard(onClick = onClick, enabled = enabled, modifier = modifier, shape = shape, colors = colors, elevation = elevation, border = border, content = content)

/** RC98: the filled button with the identity's depth (see NourButton); same signature as the Material one plus nothing else. */
@Composable
fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape,
    colors: ButtonColors? = null,
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) = com.mohammedsamir.halaqati.ui.components.unifiedButton(onClick, modifier, enabled, shape, colors, elevation, border, contentPadding, interactionSource, content)
