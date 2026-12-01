package com.example.p2p.model

enum class SystemLockMode(
  val wireValue: String,
  val labelZh: String
) {
  NONE("NONE", "未锁定"),
  APP_ONLY("APP_ONLY", "应用内锁定（等待/未开启系统固定）"),
  PINNED("PINNED", "系统屏幕固定已锁定"),
  LOCKED("LOCKED", "设备独占锁定 (Kiosk)");

  companion object {
    fun fromWire(raw: String?): SystemLockMode =
      entries.firstOrNull { it.wireValue.equals(raw?.trim(), ignoreCase = true) } ?: NONE
  }
}

enum class LockSyncStatus(val labelZh: String) {
  UNLOCKED("展示端未锁定"),
  LOCKING("正在锁定展示端…"),
  UNLOCKING("正在解锁展示端…"),
  LOCKED_APP_ONLY("展示端已应用内锁定"),
  LOCKED_SYSTEM("展示端已锁定（禁止退出软件）"),
  FAILED("锁定指令发送失败")
}

data class ControllerDisplayLockState(
  val desiredLocked: Boolean = false,
  val displayConfirmedLocked: Boolean = false,
  val systemLockMode: SystemLockMode = SystemLockMode.NONE,
  val status: LockSyncStatus = LockSyncStatus.UNLOCKED,
  val activeSeq: Long = 0L
)

data class DisplayLockState(
  val isLocked: Boolean = false,
  val systemLockMode: SystemLockMode = SystemLockMode.NONE,
  val lastCommandSeq: Long = 0L,
  val lastUpdatedAtMs: Long = 0L
)
