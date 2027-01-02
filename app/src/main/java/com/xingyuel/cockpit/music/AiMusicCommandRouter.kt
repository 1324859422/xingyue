package com.xingyuel.cockpit.music

/**
 * AI 助手本地音乐指令路由（0ms 本地拦截，无需等待云端 LLM）
 * 覆盖规范第五节全部工具动作：
 * - control_music(action): next / prev / pause / resume / mode_single / mode_shuffle / mode_order / like
 * - play_playlist(target): daily / favorites
 * - search_and_play(keyword, source?)
 * - switch_music_source(source): netease / bilibili / local / qq / external
 * - navigate_page(page): player / player_mini
 */
object AiMusicCommandRouter {

    /**
     * 若用户输入命中音乐/播放器指令，立即执行并返回中文反馈；否则返回 null 交给云端 AI 处理
     */
    fun tryHandleLocal(rawInput: String): String? {
        val text = rawInput.trim().trimEnd('。', '！', '!', '，').trimEnd()
        if (text.isEmpty() || text.length > 36) return null
        val lower = text.lowercase()

        // 排除明显闲聊句式（如“我觉得昨天那首歌挺好听的”）
        if (lower.startsWith("我觉得") || lower.startsWith("我认为") || lower.contains("挺好听") || lower.contains("不好听")) {
            return null
        }

        return runCatching {
            // 1) 显式打开 / 缩小 / 关闭播放器
            if (lower in setOf("打开播放器", "展开播放器", "打开音乐", "帮我打开播放器")) {
                return@runCatching UnifiedMusicController.executeAiAction("open_full")
            }
            if (lower in setOf("缩小播放器", "迷你播放器", "小卡播放器", "缩为小卡")) {
                return@runCatching UnifiedMusicController.executeAiAction("open_mini")
            }
            if (lower in setOf("关闭播放器", "收起播放器", "关掉播放器")) {
                return@runCatching UnifiedMusicController.executeAiAction("hide")
            }

            // 2) 切换音源
            if (lower in setOf("打开网易云", "切到网易云", "切换网易云", "打开网易云音乐")) {
                return@runCatching UnifiedMusicController.executeAiAction("switch_source", "netease")
            }
            if (lower in setOf("打开b站", "切到b站", "切换b站", "打开b站音频", "切到b站音频")) {
                return@runCatching UnifiedMusicController.executeAiAction("switch_source", "bilibili")
            }
            if (lower in setOf("打开本地音乐", "切到本地音乐", "切换本地", "切换本地音乐")) {
                return@runCatching UnifiedMusicController.executeAiAction("switch_source", "local")
            }

            // 3) 播放控制（严格短指令匹配，避免闲聊误触）
            if (lower in setOf("下一首", "下一曲", "切歌", "换一首歌", "换首歌", "换一首", "next")) {
                return@runCatching UnifiedMusicController.executeAiAction("next")
            }
            if (lower in setOf("上一首", "上一曲", "prev")) {
                return@runCatching UnifiedMusicController.executeAiAction("prev")
            }
            if (lower in setOf("暂停", "暂停播放", "暂停音乐", "停止播放", "别放了")) {
                return@runCatching UnifiedMusicController.executeAiAction("pause")
            }
            if (lower in setOf("继续播放", "恢复播放", "继续听歌", "继续放歌", "播放")) {
                return@runCatching UnifiedMusicController.executeAiAction("resume")
            }
            if (lower in setOf("单曲循环", "切换单曲循环", "开单曲循环")) {
                return@runCatching UnifiedMusicController.executeAiAction("mode_single")
            }
            if (lower in setOf("随机播放", "切换随机播放", "开随机播放")) {
                return@runCatching UnifiedMusicController.executeAiAction("mode_shuffle")
            }
            if (lower in setOf("顺序播放", "列表循环", "顺序循环")) {
                return@runCatching UnifiedMusicController.executeAiAction("mode_order")
            }
            if (lower in setOf("收藏这首歌", "喜欢这首歌", "红心这首", "点赞这首")) {
                return@runCatching UnifiedMusicController.executeAiAction("like")
            }

            // 4) 歌单直达
            if (lower in setOf("每日推荐", "打开每日推荐", "打开日推", "放日推")) {
                return@runCatching UnifiedMusicController.executeAiAction("daily")
            }
            if (lower in setOf("我喜欢的音乐", "打开我的歌单", "我的歌单", "红心歌单")) {
                return@runCatching UnifiedMusicController.executeAiAction("favorites")
            }

            // 5) 搜索并播放（要求明确动词开头）
            val biliSearchRegex = Regex("""^(?:帮我)?(?:在)?\s*[bB]站(?:上)?(?:搜索|搜|找|播放|放)(?:一下)?\s*(.+)""")
            biliSearchRegex.find(text)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { kw ->
                val cleaned = kw.removeSuffix("播放").removeSuffix("听听").trim()
                if (cleaned.isNotEmpty()) {
                    return@runCatching UnifiedMusicController.executeAiAction("search_play", "bili::$cleaned")
                }
            }

            val playRegex = Regex("""^(?:帮我|给我)?(?:放一首|播放|来一首|来首|听一首|搜一首|搜索歌曲)\s*(.+)""")
            playRegex.find(text)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { kw ->
                val cleaned = kw.removePrefix("歌曲").trim()
                if (cleaned in setOf("器", "器设置", "速度", "列表", "模式") || cleaned.startsWith("器的")) return@runCatching null
                if (cleaned.isNotEmpty() && !cleaned.contains("空调") && !cleaned.contains("360") && !cleaned.contains("车窗")) {
                    return@runCatching UnifiedMusicController.executeAiAction("search_play", cleaned)
                }
            }

            null
        }.getOrNull()
    }
}
