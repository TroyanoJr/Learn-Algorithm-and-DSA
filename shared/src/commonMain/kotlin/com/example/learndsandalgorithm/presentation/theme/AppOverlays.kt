package com.example.learndsandalgorithm.presentation.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal object AppOverlayColors {
    val Surface = Color(0xFF181820)
    val Border = Color(0xFF262634)
    val PrimaryText = Color.White
    val SecondaryText = Color(0xFFB8BAC4)
    val Accent = Color(0xFFFA6E13)
    val Destructive = Color(0xFFF87171)
    val Selected = Color(0xFF392416)
}

@Composable
internal fun AppOverlayTheme(content: @Composable () -> Unit) {
    val c = AppOverlayColors
    val scheme = darkColorScheme(
        primary = c.Accent, onPrimary = c.Surface,
        primaryContainer = c.Selected, onPrimaryContainer = c.Accent,
        secondary = c.SecondaryText, onSecondary = c.Surface,
        error = c.Destructive, onError = c.Surface,
        background = c.Surface, onBackground = c.PrimaryText,
        surface = c.Surface, onSurface = c.PrimaryText,
        surfaceVariant = c.Surface, onSurfaceVariant = c.SecondaryText,
        surfaceTint = Color.Transparent, outline = c.Border, outlineVariant = c.Border,
        surfaceContainer = c.Surface, surfaceContainerHigh = c.Surface,
        surfaceContainerHighest = c.Surface, surfaceContainerLow = c.Surface,
        surfaceContainerLowest = c.Surface
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
internal fun AppOverlayAlertDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    destructiveConfirm: Boolean = false
) {
    val c = AppOverlayColors
    val shape = RoundedCornerShape(AppCornerRadius.cardLarge)
    AppOverlayTheme {
        val scheme = MaterialTheme.colorScheme
        AlertDialog(
            onDismissRequest = onDismissRequest,
            modifier = Modifier.testTag("app-overlay-dialog").border(1.dp, c.Border, shape),
            shape = shape,
            containerColor = c.Surface,
            titleContentColor = c.PrimaryText,
            textContentColor = c.SecondaryText,
            title = { ProvideTextStyle(AppTypography.headerTitle, title) },
            text = {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    ProvideTextStyle(AppTypography.bodyPrimary, text)
                }
            },
            confirmButton = {
                MaterialTheme(colorScheme = scheme.copy(primary = if (destructiveConfirm) c.Destructive else c.Accent)) {
                    confirmButton()
                }
            },
            dismissButton = if (dismissButton == null) null else {
                { MaterialTheme(colorScheme = scheme.copy(primary = c.SecondaryText)) { dismissButton() } }
            }
        )
    }
}

// Public only because the Android debug application also uses this selector style.
@Composable
fun AppOverlayMenu(expanded: Boolean, onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    AppOverlayTheme {
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            modifier = Modifier.testTag("app-overlay-menu"),
            shape = RoundedCornerShape(AppCornerRadius.card),
            containerColor = AppOverlayColors.Surface,
            tonalElevation = 0.dp,
            border = BorderStroke(1.dp, AppOverlayColors.Border),
            content = content
        )
    }
}

@Composable
fun AppOverlayMenuItem(isSelected: Boolean, text: @Composable () -> Unit, onClick: () -> Unit) {
    val c = AppOverlayColors
    DropdownMenuItem(
        text = { ProvideTextStyle(AppTypography.bodyPrimary, text) },
        onClick = onClick,
        modifier = Modifier.background(if (isSelected) c.Selected else Color.Transparent)
            .semantics { selected = isSelected },
        trailingIcon = if (isSelected) ({ Text("✓", color = c.Accent) }) else null,
        colors = MenuDefaults.itemColors(textColor = if (isSelected) c.Accent else c.PrimaryText)
    )
}

@Composable
internal fun AppOverlayChoiceRow(label: String, isSelected: Boolean, onClick: () -> Unit) {
    val c = AppOverlayColors
    Row(
        Modifier.fillMaxWidth().heightIn(min = AppTouchTarget.minimum)
            .background(if (isSelected) c.Selected else Color.Transparent, RoundedCornerShape(AppCornerRadius.compact))
            .semantics { selected = isSelected }.clickable(role = Role.RadioButton, onClick = onClick)
            .padding(AppCardPadding.standard),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.small),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, Modifier.weight(1f), color = if (isSelected) c.Accent else c.PrimaryText, style = AppTypography.bodyPrimary)
        if (isSelected) Text("✓", color = c.Accent, style = AppTypography.bodyPrimary)
    }
}
