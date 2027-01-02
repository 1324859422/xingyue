package com.xingyuel.cockpit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xingyuel.cockpit.automation.AutomationPrefs
import com.xingyuel.cockpit.music.UnifiedMusicController

/** 仅在应用自己的窗口内绘制，不创建覆盖原车摄像头的系统浮窗。 */
@Composable
internal fun AvmDriveStrip(palette: CockpitPalette, gear: String, speed: Int?, carConnected: Boolean) {
    val open by AvmSideDockController.isAvmWindowOpen.collectAsState()
    val visible = open && carConnected
    DisposableEffect(visible) {
        UnifiedMusicController.setSceneDuck(visible)
        onDispose { if (visible) UnifiedMusicController.setSceneDuck(false) }
    }
    if (!visible) return

    val config by AutomationPrefs.config.collectAsState()
    val systemDensity = LocalContext.current.resources.displayMetrics.density
    // 按原车系统 dp 测量，避免再套用主界面的 1.75 倍密度。
    CompositionLocalProvider(LocalDensity provides Density(systemDensity, 1f)) {
        Box(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.width(config.avmLeftStripWidthDp.coerceIn(72, 80).dp)
                    .fillMaxHeight().background(palette.bgPanel.copy(alpha = 1f))
                    .noRippleClickable {}.padding(horizontal = 5.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
            ) {
                Text("360°", color = palette.textSecondary, fontSize = 14.sp)
                Text(gear.ifBlank { "—" }, color = palette.accent, fontSize = 24.sp,
                    fontWeight = FontWeight.Bold, maxLines = 1,
                    modifier = Modifier.background(palette.accentSoft, RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(speed?.takeIf { it in 0..300 }?.toString() ?: "—",
                        color = palette.textPrimary, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                    Text("km/h", color = palette.textSecondary, fontSize = 12.sp)
                }
            }
        }
    }
}
