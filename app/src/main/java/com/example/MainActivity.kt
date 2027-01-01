package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.DjConsoleScreen
import com.example.ui.DjViewModel
import com.example.ui.theme.DeckLabTheme

class MainActivity : ComponentActivity() {
  private val hideBarsRunnable = Runnable { hideSystemBarsIfVisible() }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
    )

    // Configure immersive system bar behavior before first frame so WindowManager starts
    // the window in the target state instead of triggering a mid-sync relayout.
    WindowCompat.getInsetsController(window, window.decorView).apply {
      systemBarsBehavior =
        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      hide(WindowInsetsCompat.Type.systemBars())
    }

    setContent {
      DeckLabTheme {
        val djViewModel: DjViewModel = viewModel()
        DjConsoleScreen(viewModel = djViewModel)
      }
    }
  }

  override fun onWindowFocusChanged(hasFocus: Boolean) {
    super.onWindowFocusChanged(hasFocus)
    window.decorView.removeCallbacks(hideBarsRunnable)
    if (hasFocus) {
      // Defer past initial SurfaceSyncGroup commit and only hide if bars reappeared.
      window.decorView.postDelayed(hideBarsRunnable, 250L)
    }
  }

  override fun onDestroy() {
    window.decorView.removeCallbacks(hideBarsRunnable)
    super.onDestroy()
  }

  private fun hideSystemBarsIfVisible() {
    if (isFinishing || isDestroyed) return
    val decor = window.decorView
    val insets = ViewCompat.getRootWindowInsets(decor)
    if (insets == null || insets.isVisible(WindowInsetsCompat.Type.systemBars())) {
      WindowCompat.getInsetsController(window, decor).apply {
        systemBarsBehavior =
          WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        hide(WindowInsetsCompat.Type.systemBars())
      }
    }
  }
}
