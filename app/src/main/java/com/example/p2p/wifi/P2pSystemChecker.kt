package com.example.p2p.wifi

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.example.p2p.model.SupportInfo

object P2pSystemChecker {
  fun requiredPermissions(sdkInt: Int = Build.VERSION.SDK_INT): List<String> {
    return if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
      listOf(Manifest.permission.NEARBY_WIFI_DEVICES)
    } else {
      listOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }
  }

  fun checkSupport(context: Context, p2pEnabled: Boolean? = null): SupportInfo {
    val pm = context.packageManager
    val wifiDirectSupported = pm.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)

    val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    val wifiEnabled = wifiManager?.isWifiEnabled == true

    val required = requiredPermissions(Build.VERSION.SDK_INT)
    val missing =
      required.filter { permission ->
        ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED
      }

    val locationRequired = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
    val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    val locationEnabled =
      locationManager != null && LocationManagerCompat.isLocationEnabled(locationManager)

    return SupportInfo(
      wifiDirectSupported = wifiDirectSupported,
      wifiEnabled = wifiEnabled,
      p2pEnabled = p2pEnabled,
      hasRequiredPermissions = missing.isEmpty(),
      missingPermissions = missing,
      locationRequired = locationRequired,
      locationEnabled = locationEnabled,
      sdkInt = Build.VERSION.SDK_INT,
      targetSdk = context.applicationInfo.targetSdkVersion
    )
  }
}
