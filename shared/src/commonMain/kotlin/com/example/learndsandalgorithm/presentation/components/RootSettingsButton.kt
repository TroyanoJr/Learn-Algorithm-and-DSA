package com.example.learndsandalgorithm.presentation.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.learndsandalgorithm.presentation.theme.AppIconSize
import com.example.learndsandalgorithm.presentation.theme.AppTouchTarget
import com.example.learndsandalgorithm.presentation.theme.AppTypography

/** Same existing Home gear, shared by all three root screens. */
@Composable
internal fun RootSettingsButton(onOpenSettings: () -> Unit) {
    val orange = Color(0xFFFA6E13)
    Box(Modifier.size(AppTouchTarget.minimum).semantics { contentDescription = "Open settings" }
        .clickable(role = Role.Button, onClick = onOpenSettings), contentAlignment = Alignment.Center) {
        Box(Modifier.size(AppIconSize.boxMedium).clip(CircleShape).background(Color(0xFF262632))
            .border(BorderStroke(1.dp, orange), CircleShape), contentAlignment = Alignment.Center) {
            Text("⚙", style = AppTypography.bodySecondary.copy(fontWeight = FontWeight.Bold), color = orange)
        }
    }
}
