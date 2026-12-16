/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.theme.orange

import me.rerere.rikkahub.data.datastore.ChatFontFamily
import me.rerere.rikkahub.data.datastore.DisplaySetting

/**
 * 主题包 v2 应用（选项 B）与"恢复原生默认主题"会清理的**主题外观级单点覆盖**。
 *
 * 只包含"整套视觉风格"类字段：颜色、气泡、聊天背景色、思考链、输入框色、字体选择等。
 * **不触碰**：每个助手单独的背景图/头像/头像框、抽屉/设置页/输入框/头像框的图片路径、
 * 模糊与界面透明度、字号比例、代码块显示设置、聊天显示模式，以及任何与外观无关的设置。
 */
fun DisplaySetting.resetOrangeThemeAppearanceOverrides(): DisplaySetting = copy(
    // 全局/文字色
    primaryColor = null,
    globalTextColor = null,
    chatTextColor = null,
    // 气泡与思考链
    userBubbleColor = null,
    assistantBubbleColor = null,
    thinkingBubbleColor = null,
    chatBubbleTransparency = 0f,
    thinkingChainTransparency = 0f,
    bubbleCornerRadius = 16f,
    userBubbleImagePath = "",
    assistantBubbleImagePath = "",
    bubbleImageOverlayEnabled = false,
    // 聊天背景纯色（助手单独背景图在 Assistant 上，不受影响）
    chatBackgroundColor = null,
    // 输入框
    inputFieldColor = null,
    // 字体（修改后由主题字体接管；未装主题时回到默认字体）
    chatFontFamily = ChatFontFamily.DEFAULT,
    customFontPath = "",
)

/** 供预览/文档展示：会被重置的字段名。 */
val ORANGE_THEME_RESET_FIELDS: List<String> = listOf(
    "primaryColor", "globalTextColor", "chatTextColor",
    "userBubbleColor", "assistantBubbleColor", "thinkingBubbleColor",
    "chatBubbleTransparency", "thinkingChainTransparency", "bubbleCornerRadius",
    "userBubbleImagePath", "assistantBubbleImagePath", "bubbleImageOverlayEnabled",
    "chatBackgroundColor", "inputFieldColor",
    "chatFontFamily", "customFontPath",
)
