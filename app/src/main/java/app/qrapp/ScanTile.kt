package app.qrapp

import android.app.Activity
import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class ScanTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = "扫一扫"
            if (Build.VERSION.SDK_INT >= 29) subtitle = "QRapp"
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun { openScanner() } else openScanner()
    }

    // The PendingIntent overload does not exist on API 26–33.
    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun openScanner() {
        val intent = Intent(this, MainActivity::class.java)
            .setAction(ACTION_SCAN)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(
                this, 10, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            ))
        } else {
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        const val ACTION_SCAN = "app.qrapp.SCAN"
        const val GUIDE = "从屏幕右上角下滑，展开控制中心 → 编辑快捷开关。将「扫一扫 · QRapp」拖到常用区域并保存。"

        fun request(activity: Activity, show: (String) -> Unit) {
            if (Build.VERSION.SDK_INT < 33) return show(GUIDE)
            val manager = activity.getSystemService(StatusBarManager::class.java) ?: return show(GUIDE)
            try {
                manager.requestAddTileService(
                    ComponentName(activity, ScanTile::class.java), "扫一扫",
                    Icon.createWithResource(activity, R.drawable.ic_scan), activity.mainExecutor
                ) { result ->
                    show(when (result) {
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "「扫一扫」已添加"
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "「扫一扫」已在控制中心"
                        else -> GUIDE
                    })
                }
            } catch (_: RuntimeException) {
                show(GUIDE)
            }
        }
    }
}
