package com.example

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import com.example.p2p.wifi.P2pSystemChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read app name from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Dual Pad P2P Demo", appName)
  }

  @Test
  fun `verify P2P required permissions by Android SDK version`() {
    val perms33Plus = P2pSystemChecker.requiredPermissions(Build.VERSION_CODES.TIRAMISU)
    assertEquals(listOf(Manifest.permission.NEARBY_WIFI_DEVICES), perms33Plus)

    val perms32Below = P2pSystemChecker.requiredPermissions(Build.VERSION_CODES.S)
    assertEquals(listOf(Manifest.permission.ACCESS_FINE_LOCATION), perms32Below)
  }

  @Test
  fun `verify bundled test stimulus drawables exist`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertTrue(context.resources.getDrawable(R.drawable.img_test_a, null) != null)
    assertTrue(context.resources.getDrawable(R.drawable.img_test_b, null) != null)
    assertTrue(context.resources.getDrawable(R.drawable.img_test_c, null) != null)
  }
}
