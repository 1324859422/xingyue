package com.xingyuel.cockpit.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * V16.5 全 App 统一「顶部悬浮灵动胶囊」交互菜单模型：
 * 状态提示与交互悬浮菜单在 Box 中绝对独立分层定位，互不推挤，0px 位移！
 */
sealed class FloatingCapsuleMenu {
    abstract val autoDismissMs: Long

    data class SeatLevelMenu(
        val title: String,
        val selectedLevel: Int,
        val isHeat: Boolean,
        val onSelect: (Int) -> Unit,
        override val autoDismissMs: Long = 4000L
    ) : FloatingCapsuleMenu()

    data class SeatCalibrateMenu(
        val driverReversed: Map<String, Boolean>,
        val passReversed: Map<String, Boolean>,
        val onToggle: (areaId: Int, axisKey: String) -> Unit,
        override val autoDismissMs: Long = 12000L
    ) : FloatingCapsuleMenu()

    data class DoorDelayMenu(
        val currentSec: Int,
        val onSelectSec: (Int) -> Unit,
        override val autoDismissMs: Long = 8000L
    ) : FloatingCapsuleMenu()

    data class AudioChannelMenu(
        val selectedId: String,
        val options: List<Pair<String, String>>,
        val onSelectId: (String) -> Unit,
        override val autoDismissMs: Long = 6000L
    ) : FloatingCapsuleMenu()

    data class DrivingBarStyleMenu(
        val barStyle: Int,
        val barLabels: List<String>,
        val onSelectBar: (Int) -> Unit,
        val fxStyle: Int,
        val fxLabels: List<String>,
        val onSelectFx: (Int) -> Unit,
        override val autoDismissMs: Long = 10000L
    ) : FloatingCapsuleMenu()

    data class PassengerScreenMenu(
        val selectedMode: com.xingyuel.cockpit.automation.PassengerScreenMode,
        val onSelect: (com.xingyuel.cockpit.automation.PassengerScreenMode) -> Unit,
        override val autoDismissMs: Long = 4500L
    ) : FloatingCapsuleMenu()

    data class DayNightCapsuleMenu(
        val appMode: Int, // 0=白天, 1=黑夜, 2=自动(随车光感)
        val carMode: Int, // 0=浅色, 1=深色, 2=自动
        val onSelectAppMode: (Int) -> Unit,
        val onSelectCarMode: (Int) -> Unit,
        override val autoDismissMs: Long = 5500L
    ) : FloatingCapsuleMenu()

    data class TrunkControlCapsuleMenu(
        val phase: String, // CLOSED, OPENING, OPEN, CLOSING, STOPPED
        val progress: Float, // 0f..1f
        val onAction: (String) -> Unit, // OPEN, CLOSE, STOP
        override val autoDismissMs: Long = 10000L
    ) : FloatingCapsuleMenu()

    data class WiperServiceCapsuleMenu(
        val active: Boolean,
        val onSetActive: (Boolean) -> Unit,
        override val autoDismissMs: Long = 6000L
    ) : FloatingCapsuleMenu()
}

data class FloatingCapsuleMenuState(
    val token: Long = 0L,
    val menu: FloatingCapsuleMenu? = null
)

object FloatingCapsuleBus {
    private val _menuState = MutableStateFlow(FloatingCapsuleMenuState())
    val menuState: StateFlow<FloatingCapsuleMenuState> = _menuState.asStateFlow()
    private var seq = 0L

    fun show(menu: FloatingCapsuleMenu) {
        seq += 1L
        _menuState.value = FloatingCapsuleMenuState(token = seq, menu = menu)
    }

    fun updateIfOpen(transform: (FloatingCapsuleMenu) -> FloatingCapsuleMenu) {
        val cur = _menuState.value.menu ?: return
        seq += 1L
        _menuState.value = FloatingCapsuleMenuState(token = seq, menu = transform(cur))
    }

    fun dismiss() {
        if (_menuState.value.menu != null) {
            _menuState.value = FloatingCapsuleMenuState(token = seq, menu = null)
        }
    }
}

/**
 * 根布局最顶层统一的「顶部悬浮灵动胶囊」Overlay：
 * - 层 1（点击外部遮罩）：仅在交互菜单展开时显示（档位/副驾屏/昼夜快捷胶囊不拦截下方点击，支持连点原地刷新）
 * - 层 2（交互悬浮菜单）：固定锚定 top = 58.dp，绝不受上方状态提示出现/消失影响（0px 位移）
 * - 层 3（单槽位状态提示胶囊）：固定锚定 top = 10.dp，新消息平滑覆盖，禁止叠罗汉
 */
@Composable
fun GlobalFloatingCapsuleOverlay(
    accent: Color,
    isDark: Boolean
) {
    val bannerItems by CockpitBannerBus.items.collectAsState()
    val interactionHeld by CockpitBannerBus.interactionHeld.collectAsState()
    val menuState by FloatingCapsuleBus.menuState.collectAsState()
    val activeBanner = bannerItems.firstOrNull()
    val activeMenu = menuState.menu

    LaunchedEffect(activeBanner?.id, interactionHeld) {
        val item = activeBanner ?: return@LaunchedEffect
        if (interactionHeld) return@LaunchedEffect
        delay(2400L)
        CockpitBannerBus.dismiss(item.id)
    }

    LaunchedEffect(menuState.token, activeMenu, interactionHeld) {
        val m = activeMenu ?: return@LaunchedEffect
        if (interactionHeld) return@LaunchedEffect
        if (m is FloatingCapsuleMenu.TrunkControlCapsuleMenu && (m.phase == "OPENING" || m.phase == "OPEN")) {
            return@LaunchedEffect
        }
        val waitMs = when {
            m is FloatingCapsuleMenu.TrunkControlCapsuleMenu && m.phase == "CLOSED" -> 1200L
            m is FloatingCapsuleMenu.WiperServiceCapsuleMenu && !m.active -> 1200L
            else -> m.autoDismissMs
        }
        delay(waitMs)
        FloatingCapsuleBus.dismiss()
    }

    val capsuleBg = if (isDark) {
        Brush.horizontalGradient(listOf(Color(0xF50B1324), Color(0xF515243D)))
    } else {
        Brush.horizontalGradient(listOf(Color(0xFAFFFFFF), Color(0xFAF1F5F9)))
    }
    val capsuleTextPrimary = if (isDark) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val capsuleTextSecondary = if (isDark) Color(0xFF94A3B8) else Color(0xFF475569)
    val capsulePillBg = if (isDark) Color(0xFF1E293B) else Color(0xFFE2E8F0)
    val capsuleBorder = if (isDark) Color(0xFF334155) else Color(0xFFCBD5E1)

    val blocksOutsideTouch = activeMenu != null &&
        activeMenu !is FloatingCapsuleMenu.SeatLevelMenu &&
        activeMenu !is FloatingCapsuleMenu.PassengerScreenMenu &&
        activeMenu !is FloatingCapsuleMenu.DayNightCapsuleMenu &&
        activeMenu !is FloatingCapsuleMenu.TrunkControlCapsuleMenu

    Box(modifier = Modifier.fillMaxSize()) {
        // 层 1：点击外部收起交互式悬浮胶囊（档位/副驾屏快捷胶囊不遮挡不拦截，可连续点底栏原地换挡）
        if (blocksOutsideTouch) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (isDark) 0.08f else 0.03f))
                    .noRippleClickable { FloatingCapsuleBus.dismiss() }
            )
        }

        // 层 2：交互式悬浮胶囊（固定锚定 top = 58.dp，绝不被上方状态胶囊往下顶！）
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 58.dp, start = 16.dp, end = 16.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            AnimatedVisibility(
                visible = activeMenu != null,
                enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.96f, animationSpec = tween(150)),
                exit = fadeOut(tween(130)) + scaleOut(targetScale = 0.97f, animationSpec = tween(130))
            ) {
                when (val menu = activeMenu) {
                    is FloatingCapsuleMenu.SeatLevelMenu -> {
                        val colorFn = if (menu.isHeat) ::heatLevelColor else ::ventLevelColor
                        val targetAccent = if (menu.selectedLevel > 0) colorFn(menu.selectedLevel) else accent
                        val activeAccent by androidx.compose.animation.animateColorAsState(
                            targetValue = targetAccent,
                            animationSpec = tween(200),
                            label = "capsule_seat_accent"
                        )
                        Row(
                            modifier = Modifier
                                .shadow(14.dp, RoundedCornerShape(999.dp))
                                .clip(RoundedCornerShape(999.dp))
                                .background(capsuleBg)
                                .border(1.4.dp, activeAccent.copy(alpha = 0.78f), RoundedCornerShape(999.dp))
                                .noRippleClickable {}
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = menu.title,
                                color = capsuleTextPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(end = 6.dp)
                            )
                            listOf(0 to "关", 1 to "1档", 2 to "2档", 3 to "3档").forEach { (lv, lbl) ->
                                val sel = menu.selectedLevel == lv
                                val lvCol = if (lv == 0) Color(0xFF64748B) else colorFn(lv)
                                val pillBg by androidx.compose.animation.animateColorAsState(
                                    targetValue = if (sel) lvCol else capsulePillBg,
                                    animationSpec = tween(180),
                                    label = "seat_lv_bg_$lv"
                                )
                                val pillBorder by androidx.compose.animation.animateColorAsState(
                                    targetValue = if (sel) lvCol else capsuleBorder,
                                    animationSpec = tween(180),
                                    label = "seat_lv_bd_$lv"
                                )
                                val pillText by androidx.compose.animation.animateColorAsState(
                                    targetValue = if (sel) Color.White else capsuleTextPrimary,
                                    animationSpec = tween(180),
                                    label = "seat_lv_tx_$lv"
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(pillBg)
                                        .border(1.dp, pillBorder, RoundedCornerShape(999.dp))
                                        .bubbleClickable {
                                            menu.onSelect(lv)
                                            FloatingCapsuleBus.updateIfOpen { cur ->
                                                if (cur is FloatingCapsuleMenu.SeatLevelMenu) cur.copy(selectedLevel = lv) else cur
                                            }
                                        }
                                        .padding(horizontal = 16.dp, vertical = 9.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = lbl,
                                        color = pillText,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(capsulePillBg)
                                    .noRippleClickable { FloatingCapsuleBus.dismiss() },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("×", color = capsuleTextSecondary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    is FloatingCapsuleMenu.PassengerScreenMenu -> {
                        val modeColor: (com.xingyuel.cockpit.automation.PassengerScreenMode) -> Color = { m ->
                            when (m) {
                                com.xingyuel.cockpit.automation.PassengerScreenMode.ALWAYS_ON -> Color(0xFFF97316)
                                com.xingyuel.cockpit.automation.PassengerScreenMode.ALWAYS_OFF -> Color(0xFF64748B)
                                com.xingyuel.cockpit.automation.PassengerScreenMode.DEFAULT -> accent
                            }
                        }
                        val activeAccent by androidx.compose.animation.animateColorAsState(
                            targetValue = modeColor(menu.selectedMode),
                            animationSpec = tween(200),
                            label = "capsule_pass_accent"
                        )
                        Row(
                            modifier = Modifier
                                .shadow(14.dp, RoundedCornerShape(999.dp))
                                .clip(RoundedCornerShape(999.dp))
                                .background(capsuleBg)
                                .border(1.4.dp, activeAccent.copy(alpha = 0.78f), RoundedCornerShape(999.dp))
                                .noRippleClickable {}
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "副驾屏",
                                color = capsuleTextPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(end = 6.dp)
                            )
                            listOf(
                                com.xingyuel.cockpit.automation.PassengerScreenMode.DEFAULT to "默认",
                                com.xingyuel.cockpit.automation.PassengerScreenMode.ALWAYS_ON to "开",
                                com.xingyuel.cockpit.automation.PassengerScreenMode.ALWAYS_OFF to "关"
                            ).forEach { (mode, lbl) ->
                                val sel = menu.selectedMode == mode
                                val col = modeColor(mode)
                                val pillBg by androidx.compose.animation.animateColorAsState(
                                    targetValue = if (sel) col else capsulePillBg,
                                    animationSpec = tween(180),
                                    label = "pass_mode_bg_${mode.name}"
                                )
                                val pillBorder by androidx.compose.animation.animateColorAsState(
                                    targetValue = if (sel) col else capsuleBorder,
                                    animationSpec = tween(180),
                                    label = "pass_mode_bd_${mode.name}"
                                )
                                val pillText by androidx.compose.animation.animateColorAsState(
                                    targetValue = if (sel) Color.White else capsuleTextPrimary,
                                    animationSpec = tween(180),
                                    label = "pass_mode_tx_${mode.name}"
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(pillBg)
                                        .border(1.dp, pillBorder, RoundedCornerShape(999.dp))
                                        .bubbleClickable {
                                            menu.onSelect(mode)
                                            FloatingCapsuleBus.updateIfOpen { cur ->
                                                if (cur is FloatingCapsuleMenu.PassengerScreenMenu) cur.copy(selectedMode = mode) else cur
                                            }
                                        }
                                        .padding(horizontal = 18.dp, vertical = 9.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = lbl,
                                        color = pillText,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(capsulePillBg)
                                    .noRippleClickable { FloatingCapsuleBus.dismiss() },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("×", color = capsuleTextSecondary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    is FloatingCapsuleMenu.DayNightCapsuleMenu -> {
                        val activeAccent by androidx.compose.animation.animateColorAsState(
                            targetValue = when (menu.appMode) {
                                0 -> Color(0xFFF59E0B)
                                1 -> Color(0xFF6366F1)
                                else -> accent
                            },
                            animationSpec = tween(200),
                            label = "capsule_dn_accent"
                        )
                        Column(
                            modifier = Modifier
                                .shadow(16.dp, RoundedCornerShape(24.dp))
                                .clip(RoundedCornerShape(24.dp))
                                .background(capsuleBg)
                                .border(1.4.dp, activeAccent.copy(alpha = 0.72f), RoundedCornerShape(24.dp))
                                .noRippleClickable {}
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "软件",
                                    color = capsuleTextSecondary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(end = 2.dp)
                                )
                                listOf(
                                    0 to "☀ 白天",
                                    1 to "☾ 黑夜",
                                    2 to "◐ 自动"
                                ).forEach { (mode, lbl) ->
                                    val sel = menu.appMode == mode
                                    val col = when (mode) {
                                        0 -> Color(0xFFF59E0B)
                                        1 -> Color(0xFF6366F1)
                                        else -> accent
                                    }
                                    val pillBg by androidx.compose.animation.animateColorAsState(
                                        targetValue = if (sel) col else capsulePillBg,
                                        animationSpec = tween(180),
                                        label = "dn_app_bg_$mode"
                                    )
                                    val pillText by androidx.compose.animation.animateColorAsState(
                                        targetValue = if (sel) Color.White else capsuleTextPrimary,
                                        animationSpec = tween(180),
                                        label = "dn_app_tx_$mode"
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(pillBg)
                                            .border(1.dp, if (sel) col else capsuleBorder, RoundedCornerShape(999.dp))
                                            .bubbleClickable {
                                                menu.onSelectAppMode(mode)
                                                FloatingCapsuleBus.updateIfOpen { cur ->
                                                    if (cur is FloatingCapsuleMenu.DayNightCapsuleMenu) {
                                                        cur.copy(
                                                            appMode = mode,
                                                            carMode = if (mode == 2) 2 else cur.carMode
                                                        )
                                                    } else cur
                                                }
                                            }
                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(lbl, color = pillText, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(capsulePillBg)
                                        .noRippleClickable { FloatingCapsuleBus.dismiss() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("×", color = capsuleTextSecondary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "中控",
                                    color = capsuleTextSecondary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(end = 2.dp)
                                )
                                listOf(
                                    0 to "浅色",
                                    1 to "深色",
                                    2 to "自动"
                                ).forEach { (cm, lbl) ->
                                    val sel = menu.carMode == cm
                                    val col = when (cm) {
                                        0 -> Color(0xFF0EA5E9)
                                        1 -> Color(0xFF475569)
                                        else -> Color(0xFF10B981)
                                    }
                                    val pillBg by androidx.compose.animation.animateColorAsState(
                                        targetValue = if (sel) col else capsulePillBg,
                                        animationSpec = tween(180),
                                        label = "dn_car_bg_$cm"
                                    )
                                    val pillText by androidx.compose.animation.animateColorAsState(
                                        targetValue = if (sel) Color.White else capsuleTextPrimary,
                                        animationSpec = tween(180),
                                        label = "dn_car_tx_$cm"
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(pillBg)
                                            .border(1.dp, if (sel) col else capsuleBorder, RoundedCornerShape(999.dp))
                                            .bubbleClickable {
                                                menu.onSelectCarMode(cm)
                                                FloatingCapsuleBus.updateIfOpen { cur ->
                                                    if (cur is FloatingCapsuleMenu.DayNightCapsuleMenu) cur.copy(carMode = cm) else cur
                                                }
                                            }
                                            .padding(horizontal = 18.dp, vertical = 7.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(lbl, color = pillText, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }
                    }

                    is FloatingCapsuleMenu.TrunkControlCapsuleMenu -> {
                        val isMoving = menu.phase == "OPENING" || menu.phase == "CLOSING"
                        val phaseLabel = when (menu.phase) {
                            "OPENING" -> "打开中 ${(menu.progress.coerceIn(0f, 1f) * 100f).toInt()}%"
                            "CLOSING" -> "关闭中 ${(menu.progress.coerceIn(0f, 1f) * 100f).toInt()}%"
                            "OPEN" -> "已全开"
                            "STOPPED" -> "已急停"
                            else -> "已关闭"
                        }
                        val phaseColor = when (menu.phase) {
                            "OPENING" -> Color(0xFF0EA5E9)
                            "CLOSING" -> Color(0xFFF59E0B)
                            "OPEN" -> Color(0xFF10B981)
                            "STOPPED" -> Color(0xFFEF4444)
                            else -> accent
                        }
                        val animPhaseCol by androidx.compose.animation.animateColorAsState(
                            targetValue = phaseColor,
                            animationSpec = tween(240),
                            label = "trunk_capsule_col"
                        )
                        val animProg by androidx.compose.animation.core.animateFloatAsState(
                            targetValue = if (menu.phase == "CLOSED") 0f else menu.progress.coerceIn(0f, 1f),
                            animationSpec = tween(240),
                            label = "trunk_capsule_prog"
                        )
                        Column(
                            modifier = Modifier
                                .width(264.dp)
                                .shadow(14.dp, RoundedCornerShape(22.dp))
                                .clip(RoundedCornerShape(22.dp))
                                .background(capsuleBg)
                                .border(1.2.dp, animPhaseCol.copy(alpha = 0.8f), RoundedCornerShape(22.dp))
                                .noRippleClickable {}
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(
                                modifier = Modifier.width(236.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text("电动后备箱", color = capsuleTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(animPhaseCol.copy(alpha = 0.18f))
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            phaseLabel,
                                            color = animPhaseCol,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(capsulePillBg)
                                        .noRippleClickable { FloatingCapsuleBus.dismiss() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("×", color = capsuleTextSecondary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            androidx.compose.animation.AnimatedContent(
                                targetState = isMoving,
                                transitionSpec = {
                                    (fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.95f)) togetherWith
                                        (fadeOut(tween(180)) + scaleOut(tween(180), targetScale = 0.95f))
                                },
                                label = "trunk_btn_morph"
                            ) { moving ->
                                if (moving) {
                                    Box(
                                        modifier = Modifier
                                            .width(236.dp)
                                            .height(38.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(Color(0xFFEF4444))
                                            .border(1.2.dp, Color(0xFFFCA5A5).copy(alpha = 0.7f), RoundedCornerShape(999.dp))
                                            .bubbleClickable { menu.onAction("STOP") },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            "■  急停",
                                            color = Color.White,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            letterSpacing = 0.8.sp,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier.width(236.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        listOf(
                                            Triple("OPEN", "开启", Color(0xFF0EA5E9)),
                                            Triple("CLOSE", "关闭", Color(0xFF64748B))
                                        ).forEach { (act, lbl, col) ->
                                            val highlight = (act == "OPEN" && menu.phase == "OPEN")
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(38.dp)
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(if (highlight) Color(0xFF10B981) else if (act == "OPEN") col else capsulePillBg)
                                                    .border(
                                                        1.dp,
                                                        if (highlight) Color(0xFF6EE7B7) else col.copy(alpha = 0.7f),
                                                        RoundedCornerShape(999.dp)
                                                    )
                                                    .bubbleClickable { menu.onAction(act) },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    lbl,
                                                    color = if (highlight || act == "OPEN") Color.White else capsuleTextPrimary,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            // 进度条固定放在按钮下方预留 5dp 槽位中，永不挤压上方按钮、零跳动
                            val barAlpha by androidx.compose.animation.core.animateFloatAsState(
                                targetValue = if (menu.phase == "CLOSED") 0f else 1f,
                                animationSpec = tween(220),
                                label = "trunk_bar_alpha"
                            )
                            Box(
                                modifier = Modifier
                                    .width(236.dp)
                                    .height(5.dp)
                                    .graphicsLayer { alpha = barAlpha }
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(capsulePillBg)
                            ) {
                                if (animProg > 0.01f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(animProg.coerceAtLeast(0.05f))
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(animPhaseCol)
                                    )
                                }
                            }
                        }
                    }

                    is FloatingCapsuleMenu.WiperServiceCapsuleMenu -> {
                        val activeCol = if (menu.active) Color(0xFF0EA5E9) else accent
                        Column(
                            modifier = Modifier
                                .width(264.dp)
                                .shadow(14.dp, RoundedCornerShape(22.dp))
                                .clip(RoundedCornerShape(22.dp))
                                .background(capsuleBg)
                                .border(1.2.dp, activeCol.copy(alpha = 0.8f), RoundedCornerShape(22.dp))
                                .noRippleClickable {}
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(9.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(
                                modifier = Modifier.width(236.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text("雨刮维修", color = capsuleTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(activeCol.copy(alpha = 0.18f))
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            if (menu.active) "已竖起" else "仅P挡",
                                            color = activeCol,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(capsulePillBg)
                                        .noRippleClickable { FloatingCapsuleBus.dismiss() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("×", color = capsuleTextSecondary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Row(
                                modifier = Modifier.width(236.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(true to "开启维修", false to "复位归位").forEach { (target, lbl) ->
                                    val sel = menu.active == target
                                    val col = if (target) Color(0xFF0EA5E9) else Color(0xFF64748B)
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(38.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(if (sel) col else capsulePillBg)
                                            .border(1.dp, if (sel) col else capsuleBorder, RoundedCornerShape(999.dp))
                                            .bubbleClickable {
                                                menu.onSetActive(target)
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            lbl,
                                            color = if (sel) Color.White else capsuleTextPrimary,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    }

                    is FloatingCapsuleMenu.SeatCalibrateMenu -> {
                        val driverAxes = listOf("slide" to "前后", "height" to "高低", "recline" to "靠背", "cushion" to "坐垫")
                        val passAxes = listOf("slide" to "前后", "height" to "高低", "recline" to "靠背")
                        Column(
                            modifier = Modifier
                                .shadow(14.dp, RoundedCornerShape(22.dp))
                                .widthIn(min = 300.dp, max = 560.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(capsuleBg)
                                .border(1.3.dp, Color(0xFFF59E0B).copy(alpha = 0.72f), RoundedCornerShape(22.dp))
                                .noRippleClickable {}
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "座椅方向校准（如某轴方向相反，点一下反转）",
                                    color = capsuleTextPrimary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(capsulePillBg)
                                        .noRippleClickable { FloatingCapsuleBus.dismiss() }
                                        .padding(horizontal = 10.dp, vertical = 3.dp)
                                ) {
                                    Text("完成", color = capsuleTextPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("主驾", color = capsuleTextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(30.dp))
                                driverAxes.forEach { (k, lbl) ->
                                    val rev = menu.driverReversed[k] == true
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(30.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(if (rev) Color(0x33F59E0B) else capsulePillBg)
                                            .border(1.dp, if (rev) Color(0xFFF59E0B) else capsuleBorder, RoundedCornerShape(999.dp))
                                            .bubbleClickable {
                                                menu.onToggle(1, k)
                                                FloatingCapsuleBus.updateIfOpen { cur ->
                                                    if (cur is FloatingCapsuleMenu.SeatCalibrateMenu) {
                                                        val nm = cur.driverReversed.toMutableMap()
                                                        nm[k] = !(nm[k] == true)
                                                        cur.copy(driverReversed = nm)
                                                    } else cur
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            "$lbl${if (rev) "·反" else ""}",
                                            color = if (rev) Color(0xFFF59E0B) else capsuleTextPrimary,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("副驾", color = capsuleTextSecondary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(30.dp))
                                passAxes.forEach { (k, lbl) ->
                                    val rev = menu.passReversed[k] == true
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(30.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(if (rev) Color(0x33F59E0B) else capsulePillBg)
                                            .border(1.dp, if (rev) Color(0xFFF59E0B) else capsuleBorder, RoundedCornerShape(999.dp))
                                            .bubbleClickable {
                                                menu.onToggle(4, k)
                                                FloatingCapsuleBus.updateIfOpen { cur ->
                                                    if (cur is FloatingCapsuleMenu.SeatCalibrateMenu) {
                                                        val nm = cur.passReversed.toMutableMap()
                                                        nm[k] = !(nm[k] == true)
                                                        cur.copy(passReversed = nm)
                                                    } else cur
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            "$lbl${if (rev) "·反" else ""}",
                                            color = if (rev) Color(0xFFF59E0B) else capsuleTextPrimary,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    }

                    is FloatingCapsuleMenu.DoorDelayMenu -> {
                        var secVal by remember(menuState.token) { mutableIntStateOf(menu.currentSec) }
                        val ticks = remember { listOf(3, 5, 8, 10, 15, 30, 60) }
                        Column(
                            modifier = Modifier
                                .shadow(14.dp, RoundedCornerShape(22.dp))
                                .widthIn(min = 320.dp, max = 500.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(capsuleBg)
                                .border(1.3.dp, accent.copy(alpha = 0.72f), RoundedCornerShape(22.dp))
                                .noRippleClickable {}
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("车门未关延迟提醒", color = capsuleTextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("${secVal} 秒", color = accent, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(accent.copy(alpha = 0.14f))
                                            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                                            .noRippleClickable { FloatingCapsuleBus.dismiss() }
                                            .padding(horizontal = 11.dp, vertical = 4.dp)
                                    ) {
                                        Text("完成", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            Slider(
                                value = secVal.toFloat(),
                                onValueChange = {
                                    val next = it.toInt().coerceIn(3, 60)
                                    secVal = next
                                    menu.onSelectSec(next)
                                },
                                valueRange = 3f..60f,
                                colors = SliderDefaults.colors(
                                    thumbColor = accent,
                                    activeTrackColor = accent,
                                    inactiveTrackColor = capsuleBorder
                                ),
                                modifier = Modifier.fillMaxWidth().height(28.dp)
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ticks.forEach { s ->
                                    val active = secVal == s
                                    Column(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .bubbleClickable {
                                                secVal = s
                                                menu.onSelectSec(s)
                                                CockpitBannerBus.show("车门未关提醒已设为 ${s} 秒")
                                            }
                                            .padding(horizontal = 5.dp, vertical = 2.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(if (active) 7.dp else 4.dp)
                                                .clip(CircleShape)
                                                .background(if (active) accent else capsuleTextSecondary.copy(alpha = 0.45f))
                                        )
                                        Text(
                                            "${s}s",
                                            color = if (active) accent else capsuleTextSecondary,
                                            fontSize = 10.5.sp,
                                            fontWeight = if (active) FontWeight.ExtraBold else FontWeight.Medium,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }

                    is FloatingCapsuleMenu.AudioChannelMenu -> {
                        Row(
                            modifier = Modifier
                                .shadow(12.dp, RoundedCornerShape(999.dp))
                                .clip(RoundedCornerShape(999.dp))
                                .background(capsuleBg)
                                .border(1.3.dp, accent.copy(alpha = 0.72f), RoundedCornerShape(999.dp))
                                .noRippleClickable {}
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                "播报通道",
                                color = capsuleTextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(end = 2.dp)
                            )
                            menu.options.forEach { (id, label) ->
                                val sel = menu.selectedId == id
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (sel) accent else capsulePillBg)
                                        .border(1.dp, if (sel) accent else capsuleBorder, RoundedCornerShape(999.dp))
                                        .bubbleClickable {
                                            menu.onSelectId(id)
                                            FloatingCapsuleBus.dismiss()
                                        }
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        label,
                                        color = if (sel) Color.White else capsuleTextPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }

                    is FloatingCapsuleMenu.DrivingBarStyleMenu -> {
                        val onAccentText = if (accent.red * 0.299f + accent.green * 0.587f + accent.blue * 0.114f > 0.58f) {
                            Color(0xFF0F172A)
                        } else {
                            Color.White
                        }
                        Column(
                            modifier = Modifier
                                .shadow(14.dp, RoundedCornerShape(22.dp))
                                .widthIn(min = 310.dp, max = 560.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(capsuleBg)
                                .border(1.3.dp, accent.copy(alpha = 0.65f), RoundedCornerShape(22.dp))
                                .noRippleClickable {}
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "进度条外观与动效（点击即刻切换）",
                                    color = capsuleTextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(capsulePillBg)
                                        .noRippleClickable { FloatingCapsuleBus.dismiss() }
                                        .padding(horizontal = 10.dp, vertical = 3.dp)
                                ) {
                                    Text("完成", color = capsuleTextPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text("条形样式", color = capsuleTextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                menu.barLabels.chunked(3).forEachIndexed { rowIdx, chunk ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        chunk.forEachIndexed { colIdx, lbl ->
                                            val realIdx = rowIdx * 3 + colIdx
                                            val sel = menu.barStyle == realIdx
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(32.dp)
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(if (sel) accent else capsulePillBg)
                                                    .border(1.dp, if (sel) accent else capsuleBorder, RoundedCornerShape(999.dp))
                                                    .bubbleClickable {
                                                        menu.onSelectBar(realIdx)
                                                        FloatingCapsuleBus.updateIfOpen { cur ->
                                                            if (cur is FloatingCapsuleMenu.DrivingBarStyleMenu) cur.copy(barStyle = realIdx) else cur
                                                        }
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    lbl,
                                                    color = if (sel) onAccentText else capsuleTextPrimary,
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                        if (chunk.size < 3) {
                                            repeat(3 - chunk.size) { Spacer(modifier = Modifier.weight(1f)) }
                                        }
                                    }
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text("动态效果（全部条形均生效）", color = capsuleTextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    menu.fxLabels.forEachIndexed { fxIdx, lbl ->
                                        val sel = menu.fxStyle == fxIdx
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(30.dp)
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(if (sel) accent.copy(alpha = 0.22f) else capsulePillBg)
                                                .border(1.dp, if (sel) accent else capsuleBorder, RoundedCornerShape(999.dp))
                                                .bubbleClickable {
                                                    menu.onSelectFx(fxIdx)
                                                    FloatingCapsuleBus.updateIfOpen { cur ->
                                                        if (cur is FloatingCapsuleMenu.DrivingBarStyleMenu) cur.copy(fxStyle = fxIdx) else cur
                                                    }
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                lbl,
                                                color = if (sel) accent else capsuleTextPrimary,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    null -> Unit
                }
            }
        }

        // 层 3：单槽位状态提示胶囊（固定锚定 top = 10.dp，完全独立于下方交互悬浮弹窗，绝不推挤）
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 10.dp, start = 16.dp, end = 16.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            AnimatedVisibility(
                visible = activeBanner != null,
                enter = fadeIn(tween(160)) + slideInVertically(
                    animationSpec = spring(dampingRatio = 0.82f, stiffness = 460f),
                    initialOffsetY = { -it / 2 }
                ) + scaleIn(initialScale = 0.94f, animationSpec = tween(160)),
                exit = fadeOut(tween(160)) + slideOutVertically(
                    animationSpec = tween(160),
                    targetOffsetY = { -it / 2 }
                ) + scaleOut(targetScale = 0.95f, animationSpec = tween(150))
            ) {
                AnimatedContent(
                    targetState = activeBanner,
                    transitionSpec = {
                        (fadeIn(tween(150)) + scaleIn(initialScale = 0.96f, animationSpec = tween(150)))
                            .togetherWith(fadeOut(tween(110)))
                    },
                    label = "single_banner_slot"
                ) { msg ->
                    if (msg != null) {
                        val dotColor = when (msg.tone) {
                            CockpitBannerTone.SUCCESS -> Color(0xFF22C55E)
                            CockpitBannerTone.INFO -> Color(0xFFF59E0B)
                            CockpitBannerTone.ERROR -> Color(0xFFEF4444)
                        }
                        Row(
                            modifier = Modifier
                                .shadow(if (isDark) 10.dp else 8.dp, RoundedCornerShape(999.dp))
                                .widthIn(min = 160.dp, max = 560.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(capsuleBg)
                                .border(1.2.dp, dotColor.copy(alpha = 0.72f), RoundedCornerShape(999.dp))
                                .noRippleClickable { CockpitBannerBus.dismiss(msg.id) }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Text(
                                text = msg.text,
                                color = capsuleTextPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
