package com.example.p2p

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.p2p.model.SystemLockMode

/**
 * Applies Android LockTask / Screen Pinning + sticky immersive system-bar hiding
 * on the Display Activity without requiring prohibited accessibility or overlay permissions.
 */
object DisplayLockController {

  fun getSystemLockMode(context: Context): SystemLockMode {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
      ?: return SystemLockMode.NONE
    return when (am.lockTaskModeState) {
      ActivityManager.LOCK_TASK_MODE_LOCKED -> SystemLockMode.LOCKED
      ActivityManager.LOCK_TASK_MODE_PINNED -> SystemLockMode.PINNED
      else -> SystemLockMode.NONE
    }
  }

  fun applySystemBarsVisibility(activity: ComponentActivity, hidden: Boolean) {
    val window = activity.window ?: return
    val decorView = window.decorView
    WindowCompat.setDecorFitsSystemWindows(window, false)
    val controller = WindowCompat.getInsetsController(window, decorView)
    if (hidden) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        window.attributes =
          window.attributes.apply {
            layoutInDisplayCutoutMode =
              WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
          }
      } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        window.attributes =
          window.attributes.apply {
            layoutInDisplayCutoutMode =
              WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
          }
      }
      controller.systemBarsBehavior =
        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      controller.hide(WindowInsetsCompat.Type.systemBars())
      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
        @Suppress("DEPRECATION")
        decorView.systemUiVisibility =
          View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
      }
      decorView.post {
        if (!activity.isDestroyed && !activity.isFinishing) {
          WindowCompat.getInsetsController(window, decorView)
            .hide(WindowInsetsCompat.Type.systemBars())
        }
      }
    } else {
      controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
      controller.show(WindowInsetsCompat.Type.systemBars())
      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
        @Suppress("DEPRECATION")
        decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
      }
      decorView.post {
        if (!activity.isDestroyed && !activity.isFinishing) {
          WindowCompat.getInsetsController(window, decorView)
            .show(WindowInsetsCompat.Type.systemBars())
        }
      }
    }
  }

  fun enforceSystemBarsHiddenIfVisible(activity: ComponentActivity) {
    val decorView = activity.window?.decorView ?: return
    val insets = ViewCompat.getRootWindowInsets(decorView)
    val navVisible = insets?.isVisible(WindowInsetsCompat.Type.navigationBars()) ?: true
    val statusVisible = insets?.isVisible(WindowInsetsCompat.Type.statusBars()) ?: true
    val captionVisible = insets?.isVisible(WindowInsetsCompat.Type.captionBar()) ?: false
    if (navVisible || statusVisible || captionVisible) {
      applySystemBarsVisibility(activity, hidden = true)
    }
  }

  fun applySystemLock(activity: ComponentActivity, locked: Boolean): SystemLockMode {
    if (locked) {
      applySystemBarsVisibility(activity, hidden = true)
      if (getSystemLockMode(activity) == SystemLockMode.NONE) {
        runCatching { activity.startLockTask() }
      }
      applySystemBarsVisibility(activity, hidden = true)
      val modeAfter = getSystemLockMode(activity)
      return if (modeAfter == SystemLockMode.NONE) SystemLockMode.APP_ONLY else modeAfter
    } else {
      if (getSystemLockMode(activity) != SystemLockMode.NONE) {
        runCatching { activity.stopLockTask() }
      }
      applySystemBarsVisibility(activity, hidden = false)
      return SystemLockMode.NONE
    }
  }
}
