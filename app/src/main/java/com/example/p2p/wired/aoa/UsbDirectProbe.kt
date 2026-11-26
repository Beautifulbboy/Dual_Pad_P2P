package com.example.p2p.wired.aoa

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import com.example.p2p.wired.ProbedUsbAccessory
import com.example.p2p.wired.ProbedUsbDevice
import com.example.p2p.wired.UsbProbeReport

/**
 * Inspects Android USB Host / Accessory hardware features, enumerated UsbDevices,
 * and UsbAccessories without triggering hidden APIs or assuming physical role.
 */
object UsbDirectProbe {
  fun inspect(context: Context): UsbProbeReport {
    val appCtx = context.applicationContext
    val pm = appCtx.packageManager
    val hasHost = pm.hasSystemFeature(PackageManager.FEATURE_USB_HOST)
    val hasAccessory = pm.hasSystemFeature(PackageManager.FEATURE_USB_ACCESSORY)
    val usbManager = appCtx.getSystemService(Context.USB_SERVICE) as? UsbManager

    val devices =
      if (usbManager != null) {
        runCatching { usbManager.deviceList.values.map { toProbedDevice(usbManager, it) } }
          .getOrDefault(emptyList())
      } else {
        emptyList()
      }

    val accessories =
      if (usbManager != null) {
        runCatching { usbManager.accessoryList?.map { toProbedAccessory(usbManager, it) } ?: emptyList() }
          .getOrDefault(emptyList())
      } else {
        emptyList()
      }

    return UsbProbeReport(
      hasUsbHostFeature = hasHost,
      hasUsbAccessoryFeature = hasAccessory,
      devices = devices,
      accessories = accessories,
      timestampMs = System.currentTimeMillis()
    )
  }

  private fun toProbedDevice(usbManager: UsbManager, device: UsbDevice): ProbedUsbDevice {
    val hasPerm = runCatching { usbManager.hasPermission(device) }.getOrDefault(false)
    val product = runCatching { device.productName }.getOrNull()
    val manufacturer = runCatching { device.manufacturerName }.getOrNull()
    val hasBulk = AoaConstants.findBulkEndpoints(device) != null
    return ProbedUsbDevice(
      deviceName = device.deviceName,
      vendorId = device.vendorId,
      productId = device.productId,
      productName = product,
      manufacturerName = manufacturer,
      deviceClass = device.deviceClass,
      interfaceCount = device.interfaceCount,
      hasBulkEndpoints = hasBulk,
      isAoaDevice = AoaConstants.isAoaDevice(device),
      hasPermission = hasPerm
    )
  }

  fun accessoryKey(accessory: UsbAccessory): String =
    "${accessory.manufacturer ?: "?"}/${accessory.model ?: "?"}/${accessory.version ?: "?"}"

  private fun toProbedAccessory(usbManager: UsbManager, accessory: UsbAccessory): ProbedUsbAccessory {
    val hasPerm = runCatching { usbManager.hasPermission(accessory) }.getOrDefault(false)
    val matches =
      accessory.manufacturer == AoaConstants.MANUFACTURER &&
        accessory.model == AoaConstants.MODEL
    return ProbedUsbAccessory(
      key = accessoryKey(accessory),
      manufacturer = accessory.manufacturer,
      model = accessory.model,
      description = accessory.description,
      version = accessory.version,
      matchesAppFilter = matches,
      hasPermission = hasPerm
    )
  }
}
