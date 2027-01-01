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
        val text = rawInput.trim()
        if (text.isEmpty()) return null
        val lower = text.lowercase()

        // 1) 显式打开 / 缩小 / 关闭播放器
        if (lower.contains("打开播放器") || lower.contains("展开播放器") || lower == "打开音乐") {
            return UnifiedMusicController.executeAiAction("open_full")
        }
        if (lower.contains("缩小播放器") || lower.contains("迷你播放器") || lower.contains("小卡播放器") || lower.contains("缩为小卡")) {
            return UnifiedMusicController.executeAiAction("open_mini")
        }
        if (lower.contains("关闭播放器") || lower.contains("收起播放器")) {
            return UnifiedMusicController.executeAiAction("hide")
        }

        // 2) 切换音源
        if (lower.contains("打开网易云") || lower.contains("切到网易云") || lower.contains("切换网易云")) {
            return UnifiedMusicController.executeAiAction("switch_source", "netease")
        }
        if (lower.contains("打开b站") || lower.contains("切到b站") || lower.contains("切换b站") || lower.contains("b站音频")) {
            if (!lower.contains("搜")) {
                return UnifiedMusicController.executeAiAction("switch_source", "bilibili")
            }
        }
        if (lower.contains("打开本地音乐") || lower.contains("切到本地音乐") || lower.contains("切换本地")) {
            return UnifiedMusicController.executeAiAction("switch_source", "local")
        }

        // 3) 播放控制
        if (lower in setOf("下一首", "切歌", "换一首歌", "换首歌", "next") || lower.contains("下一曲") || lower.contains("下一首")) {
            return UnifiedMusicController.executeAiAction("next")
        }
        if (lower in setOf("上一首", "上一曲", "prev") || lower.contains("上一首") || lower.contains("上一曲")) {
            return UnifiedMusicController.executeAiAction("prev")
        }
        if (lower == "暂停" || lower.contains("暂停播放") || lower.contains("暂停音乐") || lower.contains("停止播放")) {
            return UnifiedMusicController.executeAiAction("pause")
        }
        if (lower == "继续播放" || lower == "恢复播放" || lower.contains("继续听歌") || lower.contains("继续放歌")) {
            return UnifiedMusicController.executeAiAction("resume")
        }
        if (lower.contains("单曲循环")) {
            return UnifiedMusicController.executeAiAction("mode_single")
        }
        if (lower.contains("随机播放")) {
            return UnifiedMusicController.executeAiAction("mode_shuffle")
        }
        if (lower.contains("顺序播放") || lower.contains("列表循环") || lower.contains("顺序循环")) {
            return UnifiedMusicController.executeAiAction("mode_order")
        }
        if (lower.contains("收藏这首歌") || lower.contains("喜欢这首歌") || lower.contains("红心") || lower.contains("点赞这首")) {
            return UnifiedMusicController.executeAiAction("like")
        }

        // 4) 歌单直达
        if (lower.contains("每日推荐") || lower.contains("日推")) {
            return UnifiedMusicController.executeAiAction("daily")
        }
        if (lower.contains("我喜欢的音乐") || lower.contains("我的歌单") || lower.contains("红心歌单")) {
            return UnifiedMusicController.executeAiAction("favorites")
        }

        // 5) 搜索并播放
        val biliSearchRegex = Regex("""(?:在)?\s*[bB]站(?:上)?(?:搜|搜索|找|播放|放)(?:一下)?\s*(.+)""")
        biliSearchRegex.find(text)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { kw ->
            val cleaned = kw.removeSuffix("播放").removeSuffix("听听").trim()
            if (cleaned.isNotEmpty()) {
                return UnifiedMusicController.executeAiAction("search_play", "bili::$cleaned")
            }
        }

        val playRegex = Regex("""(?:帮我)?(?:放一首|播放|来一首|来首|听一首|想听|搜一首|搜索歌曲)\s*(.+)""")
        playRegex.find(text)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { kw ->
            val cleaned = kw.removePrefix("歌").removePrefix("歌曲").trim()
            if (cleaned.isNotEmpty() && !cleaned.contains("空调") && !cleaned.contains("360") && !cleaned.contains("车窗")) {
                return UnifiedMusicController.executeAiAction("search_play", cleaned)
            }
        }

        return null
    }
}
