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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * V16.3 全 App 统一「顶部悬浮灵动胶囊」交互菜单模型：
 * 所有会推挤页面布局的展开条（车控加热/通风档位、座椅方向校准、音效门未关秒数、AI 播报通道）
 * 全部收口到根布局最顶层 Overlay 居中悬浮弹出，0px 位移，点击外部或静止后自动淡出。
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
 * 1. 状态提示（Toast）单槽位平滑覆盖，禁止叠罗汉
 * 2. 交互式悬浮胶囊（档位/校准/秒数/播报通道）覆盖弹出，下方卡片 0px 位移
 * 3. 手指按住下方座椅或控制按钮时（CockpitBannerBus.interactionHeld == true）暂停自动收起倒计时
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

    // 状态提示自动淡出（手指按住控制按钮时暂停倒计时）
    LaunchedEffect(activeBanner?.id, interactionHeld) {
        val item = activeBanner ?: return@LaunchedEffect
        if (interactionHeld) return@LaunchedEffect
        delay(2400L)
        CockpitBannerBus.dismiss(item.id)
    }

    // 交互胶囊自动淡出（手指按住控制按钮时暂停倒计时）
    LaunchedEffect(menuState.token, activeMenu != null, interactionHeld) {
        val m = activeMenu ?: return@LaunchedEffect
        if (interactionHeld) return@LaunchedEffect
        delay(m.autoDismissMs)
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

    Box(modifier = Modifier.fillMaxSize()) {
        // 交互式胶囊打开时，点击胶囊外任意区域立即收起（不阻挡状态提示）
        if (activeMenu != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (isDark) 0.16f else 0.08f))
                    .noRippleClickable { FloatingCapsuleBus.dismiss() }
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 10.dp, start = 16.dp, end = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 1. 单槽位状态提示胶囊（平滑覆盖，严禁叠罗汉）
            AnimatedVisibility(
                visible = activeBanner != null,
                enter = fadeIn(tween(180)) + slideInVertically(
                    animationSpec = spring(dampingRatio = 0.82f, stiffness = 460f),
                    initialOffsetY = { -it / 2 }
                ) + scaleIn(initialScale = 0.92f, animationSpec = tween(180)),
                exit = fadeOut(tween(180)) + slideOutVertically(
                    animationSpec = tween(180),
                    targetOffsetY = { -it / 2 }
                ) + scaleOut(targetScale = 0.94f, animationSpec = tween(160))
            ) {
                AnimatedContent(
                    targetState = activeBanner,
                    transitionSpec = {
                        (fadeIn(tween(160)) + scaleIn(initialScale = 0.96f, animationSpec = tween(160)))
                            .togetherWith(fadeOut(tween(120)))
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

            // 2. 顶部居中交互式悬浮胶囊（0px 位移）
            AnimatedVisibility(
                visible = activeMenu != null,
                enter = fadeIn(tween(180)) + slideInVertically(
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 460f),
                    initialOffsetY = { -it / 3 }
                ) + scaleIn(initialScale = 0.94f, animationSpec = tween(180)),
                exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.95f, animationSpec = tween(150))
            ) {
                when (val menu = activeMenu) {
                    is FloatingCapsuleMenu.SeatLevelMenu -> {
                        val colorFn = if (menu.isHeat) ::heatLevelColor else ::ventLevelColor
                        val activeAccent = if (menu.selectedLevel > 0) colorFn(menu.selectedLevel) else accent
                        Row(
                            modifier = Modifier
                                .shadow(12.dp, RoundedCornerShape(999.dp))
                                .clip(RoundedCornerShape(999.dp))
                                .background(capsuleBg)
                                .border(1.3.dp, activeAccent.copy(alpha = 0.72f), RoundedCornerShape(999.dp))
                                .clickable(enabled = false) {}
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = menu.title,
                                color = capsuleTextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(end = 4.dp)
                            )
                            listOf(0 to "关", 1 to "1档", 2 to "2档", 3 to "3档").forEach { (lv, lbl) ->
                                val sel = menu.selectedLevel == lv
                                val lvCol = if (lv == 0) Color(0xFF64748B) else colorFn(lv)
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (sel) lvCol else capsulePillBg)
                                        .border(1.dp, if (sel) lvCol else capsuleBorder, RoundedCornerShape(999.dp))
                                        .bubbleClickable {
                                            menu.onSelect(lv)
                                            FloatingCapsuleBus.updateIfOpen { cur ->
                                                if (cur is FloatingCapsuleMenu.SeatLevelMenu) cur.copy(selectedLevel = lv) else cur
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = lbl,
                                        color = if (sel) Color.White else capsuleTextPrimary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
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
                                Text("×", color = capsuleTextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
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
                                .clickable(enabled = false) {}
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
                        Column(
                            modifier = Modifier
                                .shadow(14.dp, RoundedCornerShape(22.dp))
                                .widthIn(min = 310.dp, max = 520.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(capsuleBg)
                                .border(1.3.dp, accent.copy(alpha = 0.72f), RoundedCornerShape(22.dp))
                                .clickable(enabled = false) {}
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("车门未关延迟提醒", color = capsuleTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("${secVal} 秒", color = accent, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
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
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                listOf(3, 5, 8, 10, 15, 30, 60).forEach { s ->
                                    val active = secVal == s
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(30.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(if (active) accent else capsulePillBg)
                                            .border(1.dp, if (active) accent else capsuleBorder, RoundedCornerShape(999.dp))
                                            .bubbleClickable {
                                                secVal = s
                                                menu.onSelectSec(s)
                                                CockpitBannerBus.show("车门未关提醒已设为 ${s} 秒")
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            "${s}s",
                                            color = if (active) Color.White else capsuleTextPrimary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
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
                                )
                            )
                        }
                    }

                    is FloatingCapsuleMenu.AudioChannelMenu -> {
                        Row(
                            modifier = Modifier
                                .shadow(12.dp, RoundedCornerShape(999.dp))
                                .clip(RoundedCornerShape(999.dp))
                                .background(capsuleBg)
                                .border(1.3.dp, accent.copy(alpha = 0.72f), RoundedCornerShape(999.dp))
                                .clickable(enabled = false) {}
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

                    null -> Unit
                }
            }
        }
    }
}
