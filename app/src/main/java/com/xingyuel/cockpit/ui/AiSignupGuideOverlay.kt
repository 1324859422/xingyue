package com.xingyuel.cockpit.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class AiSignupTarget(
    val title: String,
    val subtitle: String,
    val url: String,
    val step1: String,
    val step2: String,
    val step3: String
) {
    DOUBAO(
        title = "豆包方舟 · 申请 API Key",
        subtitle = "火山引擎官方控制台（支持 Seed-2.2 / 豆包1.5 / 方舟 DeepSeek）",
        url = "https://console.volcengine.com/ark",
        step1 = "1. 打开控制台并登录火山引擎账号",
        step2 = "2. 左侧菜单点「API Key 管理」→ 创建 API Key",
        step3 = "3. 复制生成的 Key 粘贴回本页保存即可"
    ),
    DEEPSEEK(
        title = "DeepSeek · 申请 API Key",
        subtitle = "官方开放平台（高性价比 DeepSeek-V3 / R1）",
        url = "https://platform.deepseek.com/api_keys",
        step1 = "1. 登录 DeepSeek 开放平台",
        step2 = "2. 点击「创建 API Key」并起一个名字",
        step3 = "3. 复制 sk- 开头的密钥粘贴回本页保存"
    ),
    QWEN(
        title = "通义千问 · 申请 API Key",
        subtitle = "阿里云百炼 DashScope 控制台",
        url = "https://dashscope.console.aliyun.com/apiKey",
        step1 = "1. 登录阿里云百炼控制台",
        step2 = "2. 点击「创建我的 API-KEY」",
        step3 = "3. 复制 Key 粘贴回本页保存"
    ),
    SILICONFLOW_ASR(
        title = "云端语音识别 · 免费申请 Key",
        subtitle = "硅基流动 SenseVoiceSmall（星越 L 车机必配，免费额度）",
        url = "https://cloud.siliconflow.cn/account/ak",
        step1 = "1. 登录硅基流动（SiliconFlow）",
        step2 = "2. 在「API 密钥」页面新建一个密钥",
        step3 = "3. 复制 Key 填入「语音识别」并保存"
    ),
    DOUBAO_RT(
        title = "豆包实时语音 · 开通指引",
        subtitle = "火山引擎端到端全双工语音大模型（专属 Key）",
        url = "https://console.volcengine.com/speech/app",
        step1 = "1. 登录火山引擎语音控制台",
        step2 = "2. 开通「端到端实时语音大模型」服务",
        step3 = "3. 复制专属 API Key 填入「实时语音」保存"
    ),
    CUSTOM(
        title = "通用 OpenAI 兼容接口",
        subtitle = "支持 Kimi / 智谱 / 硅基流动 / OpenRouter / 自建服务",
        url = "https://platform.moonshot.cn/console/api-keys",
        step1 = "1. 在对应平台申请 API Key（通常 sk- 开头）",
        step2 = "2. 回到本页点选热门预设（会自动填接口地址）",
        step3 = "3. 粘贴密钥并保存即可使用"
    )
}

@Composable
fun AiSignupGuideOverlay(
    target: AiSignupTarget,
    bgPanel: Color,
    border: Color,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .clickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(22.dp))
                .background(bgPanel)
                .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
                .clickable(enabled = false) {}
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(target.title, color = textPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            Text(target.subtitle, color = textSecondary, fontSize = 11.sp, textAlign = TextAlign.Center)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black.copy(alpha = 0.25f))
                    .border(1.dp, border, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(target.step1, color = textPrimary, fontSize = 12.sp)
                Text(target.step2, color = textPrimary, fontSize = 12.sp)
                Text(target.step3, color = textPrimary, fontSize = 12.sp)
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.12f))
                    .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(target.url, color = accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(accent.copy(alpha = 0.18f))
                        .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                        .clickable {
                            runCatching {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("api_url", target.url))
                                CockpitBannerBus.show("已复制申请链接，可发到手机打开")
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("复制申请链接", color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(accent)
                        .clickable {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target.url)))
                            }.onFailure {
                                CockpitBannerBus.show("当前设备无法直接打开浏览器，请复制链接", CockpitBannerTone.INFO)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("浏览器打开", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                }
            }

            Text(
                "关闭",
                color = textSecondary,
                fontSize = 11.5.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable { onDismiss() }
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }
    }
}
