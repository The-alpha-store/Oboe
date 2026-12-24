package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.Bg
import com.example.ui.Key
import com.example.ui.Muted

/** Full-screen sheet shared by every secondary screen: same header, same close button. */
@Composable
internal fun Sheet(
  visible: Boolean,
  title: String,
  accent: Color,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
  content: @Composable ColumnScope.() -> Unit,
) {
  BackHandler(enabled = visible, onBack = onDismiss)
  AnimatedVisibility(
    visible = visible,
    enter = slideInVertically { it },
    exit = slideOutVertically { it },
    modifier = modifier,
  ) {
    Column(
      Modifier.fillMaxSize()
        .background(Bg)
        .clickable(remember { MutableInteractionSource() }, indication = null) {}
        .padding(8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = accent, fontSize = 17.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
        Key("CLOSE", Muted, false, Modifier.width(80.dp).fillMaxHeight(), onClick = onDismiss)
      }
      content()
    }
  }
}
