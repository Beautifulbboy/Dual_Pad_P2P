package com.example.p2p.wired.aoa

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.os.Build

object AoaConstants {
  const val MANUFACTURER = "KingMayDemo"
  const val MODEL = "DualPadWired"
  const val DESCRIPTION = "Dual Pad local test"
  const val VERSION = "1.0"
  const val URI = "https://example.invalid/dualpad"
  const val SERIAL = "DPW-0001"

  const val AOA_VENDOR_ID = 0x18D1
  const val AOA_PID_ACCESSORY = 0x2D00
  const val AOA_PID_ACCESSORY_ADB = 0x2D01
  const val AOA_PID_AUDIO = 0x2D02
  const val AOA_PID_AUDIO_ADB = 0x2D03
  const val AOA_PID_ACCESSORY_AUDIO = 0x2D04
  const val AOA_PID_ACCESSORY_AUDIO_ADB = 0x2D05

  const val AOA_GET_PROTOCOL = 51
  const val AOA_SEND_STRING = 52
  const val AOA_START = 53

  const val USB_REQ_IN_VENDOR = UsbConstants.USB_DIR_IN or UsbConstants.USB_TYPE_VENDOR
  const val USB_REQ_OUT_VENDOR = UsbConstants.USB_DIR_OUT or UsbConstants.USB_TYPE_VENDOR

  const val AOA_PACKET_BUFFER_BYTES = 16 * 1024
  const val AOA_CONTROL_TIMEOUT_MS = 2_000
  const val AOA_REENUM_TIMEOUT_MS = 8_000L

  const val ACTION_USB_PERMISSION_HOST = "com.aistudio.dualpadp2p.USB_PERMISSION_HOST"
  const val ACTION_USB_PERMISSION_ACCESSORY = "com.aistudio.dualpadp2p.USB_PERMISSION_ACCESSORY"

  fun isAoaDevice(device: UsbDevice): Boolean {
    if (device.vendorId != AOA_VENDOR_ID) return false
    return device.productId in AOA_PID_ACCESSORY..AOA_PID_ACCESSORY_AUDIO_ADB
  }

  fun findBulkEndpoints(device: UsbDevice): Triple<UsbInterface, UsbEndpoint, UsbEndpoint>? {
    // Prefer vendor-specific interface (0xFF) used by AOA, then fall back to any bulk pair
    val candidates =
      (0 until device.interfaceCount).map { device.getInterface(it) }.sortedByDescending {
        if (it.interfaceClass == UsbConstants.USB_CLASS_VENDOR_SPEC) 1 else 0
      }
    for (intf in candidates) {
      var inEp: UsbEndpoint? = null
      var outEp: UsbEndpoint? = null
      for (i in 0 until intf.endpointCount) {
        val ep = intf.getEndpoint(i)
        if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
          if (ep.direction == UsbConstants.USB_DIR_IN && inEp == null) inEp = ep
          if (ep.direction == UsbConstants.USB_DIR_OUT && outEp == null) outEp = ep
        }
      }
      if (inEp != null && outEp != null) {
        return Triple(intf, inEp, outEp)
      }
    }
    return null
  }

  fun identityStrings(): List<Pair<Int, String>> =
    listOf(
      0 to MANUFACTURER,
      1 to MODEL,
      2 to DESCRIPTION,
      3 to VERSION,
      4 to URI,
      5 to SERIAL
    )

  fun createPermissionPendingIntent(
    context: Context,
    action: String,
    requestCode: Int
  ): PendingIntent {
    val intent = Intent(action).setPackage(context.packageName)
    val flags =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
      } else {
        PendingIntent.FLAG_UPDATE_CURRENT
      }
    return PendingIntent.getBroadcast(context.applicationContext, requestCode, intent, flags)
  }
}
