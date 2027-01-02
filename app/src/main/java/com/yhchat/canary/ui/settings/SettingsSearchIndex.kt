package com.yhchat.canary.ui.settings

import android.content.Context
import com.yhchat.canary.ui.share.ExternalShareManagerActivity

/**
 * 设置项的可搜索索引。
 *
 * 搜索结果由 [SettingsEntry.category] 定位到分类页中的对应行；更深层的独立设置页仍通过
 * [SettingsEntry.page] 直接打开原 Activity。
 *
 * ## 维护约定
 *
 * 往设置里加条目时，顺手在这里补一条。字段含义：
 *   - `title`     —— 条目上显示的文字（搜索主要匹配它）
 *   - `keywords`  —— 同义词、拼音、简称。用户不会记得原文怎么写，
 *                    所以「音量」要能搜到「语速」，「暗色」要能搜到「主题模式」
 *   - `section`   —— 新分类名称，显示在搜索结果副标题里
 *   - `page`      —— 更深层独立页面；非空时继续直达原 Activity
 *   - `category`  —— 分类页中的分类；page为空时搜索点击会打开分类并定位到此项
 */
internal enum class SettingsPage(val label: String) {
    Layout("布局设置"),
    ChatEffects("聊天背景与模糊"),
    Navigation("底部导航栏设置"),
    Html("HTML设置"),
    Translation("翻译 AI 设置"),
    OnlineDevices("在线设备"),
    AppInfo("应用详情"),
    SavedAudios("已保存的语音"),
    Share("外部分享"),
    LocalApi("本地 API"),
    AvatarFrames("头像框设置"),
}

internal const val SettingsHighlightExtra = "settings_highlight_title"
internal const val SettingsHighlightSectionExtra = "settings_highlight_section"

/**
 * @param title 条目文字
 * @param section 归属分类，搜索结果第二行显示它
 * @param page 打开后落到哪个更深层 Activity；非空时优先直达该页面
 * @param keywords 额外匹配词（同义词 / 简称 / 拼音）
 * @param category 所属设置分类，用于搜索定位分类页中的条目
 * @param highlightSection 目标设置所在的页内分组，用于精确滚动和高亮
 */
internal data class SettingsEntry(
    val title: String,
    val section: String,
    val page: SettingsPage?,
    val keywords: List<String>,
    val category: SettingsCategory? = null,
    val highlightSection: String? = defaultSettingsHighlightSection(title, page),
    val pluginPageId: String? = null
)

/**
 * Page section labels are also used by the corresponding SettingsGroup/Card, so the same value
 * can disambiguate duplicate titles and reveal the exact destination in search results.
 */
private fun defaultSettingsHighlightSection(title: String, page: SettingsPage?): String? = when (page) {
    SettingsPage.Layout -> when (title) {
        "头像显示", "搜索框", "加号按钮" -> "会话列表 - TopAppBar"
        "添加用户/群聊/机器人", "创建群聊/机器人", "扫一扫" -> "会话列表 - 加号菜单"
        "显示置顶会话", "布局方式", "显示折叠/展开按钮", "显示内容", "平铺对齐方式" -> "会话列表 - 置顶设置"
        "会话排序", "置顶会话自由排序" -> "会话列表 - 排序"
        "未读消息红点", "会话列表" -> "会话列表 - 显示项"
        "社区 Tab 标签", "热门", "全部", "关注", "更多" -> "社区 - Tab标签"
        "我的文章", "查看推荐文章", "我的收藏", "被屏蔽的用户", "新建分区", "我管理的分区" -> "社区 - 更多Tab项目"
        "申请/邀请列表", "好友", "我加入的群聊", "机器人", "我创建的机器人" -> "通讯录"
        "机器人列表", "发现群聊" -> "发现"
        "Banner轮播" -> "机器人商店"
        "用户ID", "VIP标识", "内测标识" -> "我的 - 基本信息"
        "个人信息", "手机号", "邮箱", "金币", "VIP到期时间", "邀请码" -> "我的 - 详细信息"
        "强制关闭大屏模式", "隐藏TopAppBar", "大屏下隐藏返回键", "TTS语音按钮", "刷新按钮" -> "聊天界面 - TopAppBar"
        "群主标识", "管理员标识", "成员标签" -> "聊天界面 - 成员标识"
        "麦克风按钮", "指令按钮", "表情按钮" -> "聊天界面 - 输入框按钮"
        "输入框背景模糊", "输入框圆角条不透明度", "输入框内模糊", "输入框内模糊程度", "输入框渐变式模糊", "输入框模糊程度" -> "聊天界面 - 输入框模糊"
        "顶栏背景渐变", "顶栏背景渐变强度", "输入框背景渐变", "输入框背景渐变强度" -> "聊天界面 - 背景渐变"
        "文字自适应壁纸", "文字自适应强度", "壁纸文字衬底", "文字衬底不透明度" -> "聊天界面 - 壁纸文字"
        "圆角条渐进模糊映射", "输入区渐进模糊映射" -> "聊天界面 - 输入框模糊"
        "壁纸渐进模糊映射" -> "聊天界面 - 壁纸效果"
        "顶栏渐进模糊映射", "启用顶栏渐变式模糊" -> "聊天界面 - 顶栏模糊"
        "壁纸模糊", "壁纸渐变式模糊", "反转壁纸模糊方向", "壁纸莫奈取色", "壁纸模糊程度", "壁纸模糊范围" -> "聊天界面 - 壁纸效果"
        "显示机器人看板", "显示菜单按钮栏" -> "聊天界面 - 其他显示"
        else -> null
    }
    SettingsPage.ChatEffects -> chatEffectSection(title)
    SettingsPage.Html -> when (title) {
        "启用JavaScript", "允许缩放", "加载图片" -> "基本设置"
        "缓存模式", "User Agent" -> "高级设置"
        "HTML 渲染器测试" -> "渲染器测试"
        else -> null
    }
    SettingsPage.Translation, SettingsPage.Navigation, SettingsPage.LocalApi, SettingsPage.Share, SettingsPage.AvatarFrames -> null
    SettingsPage.AppInfo -> "应用信息"
    else -> when (title) {
        "布局设置", "底部导航栏设置" -> "布局与导航"
        "聊天界面动画", "消息列表拖拽动画", "聊天消息下拉菜单", "消息单击下拉菜单", "消息滑动操作", "滑动动作", "消息滑动方向" -> "聊天与交互"
        "在线设备", "切换账号", "修改密码", "黑名单", "网易云账号" -> "账户"
        "退出登录" -> "账户管理"
        "HTML设置", "上传原图", "允许发送空文本消息" -> "内容"
        "外部分享" -> "分享"
        "Murexide 插件", "本地 API" -> "高级"
        "云湖工具箱" -> "云湖工具"
        "耗电设置设为无限制", "消息推送常驻服务", "通知权限设置", "强制关闭音乐通知" -> "通知"
        "ntfy 通知", "获取 ntfy 密钥", "自定义 ntfy 服务器", "发送测试通知" -> "外部推送 (ntfy)"
        "显示内联表情", "选择表情后自动收回", "长按发送自动发 Markdown" -> "输入与表情"
        "字体大小", "组件大小", "显示头像框", "头像框设置", "底部导航栏自动收起", "预见性返回动画", "动画反转", "会话消息预览行数" -> "显示与动画"
        "内存阈值自动清理", "缓存自动清理", "省流量模式", "禁用 WebSocket" -> "网络与性能"
        "WebP压缩质量", "HTML消息显示原文", "Markdown消息显示原文", "A2UI消息显示原文", "长文自动折叠" -> "消息渲染与图片"
        "主题模式" -> "主题设置"
        "聊天背景", "主题颜色" -> "个性化"
        "启用TTS功能", "语速", "音调" -> "文字转语音 (TTS)"
        "应用详情" -> "关于"
        "非 VIP 分块上传", "分块上传协议", "分块大小" -> "大文件发送"
        else -> null
    }
}

/**
 * 全量索引。
 *
 * 顺序按「用户最可能找的」排，不按页面顺序 —— 搜索结果的排序会参考这个顺序
 * （见 [SettingsSearch]），越靠前越优先。
 */
internal val SettingsSearchIndex: List<SettingsEntry> = buildList {
    add(SettingsEntry(
        title = "Murexide 插件", section = SettingsCategory.Tools.title,
        category = SettingsCategory.Tools, page = null,
        keywords = listOf("插件", "Lua", "Murexide", "扩展", "plugin", "ZIP")
    ))
    // ==================== 一级页：界面 ====================
    add(SettingsEntry(
        title = "MTSX 管理", section = SettingsCategory.Appearance.title,
        category = SettingsCategory.Appearance, page = null, highlightSection = "Markdown",
        keywords = listOf("MT管理器", "语法高亮", "代码块", "Markdown", "mtsx", "syntax")
    ))
    add(
        SettingsEntry(
            title = "布局设置",
            section = SettingsCategory.Appearance.title,
            category = SettingsCategory.Appearance,
            page = null,
            keywords = listOf("布局", "界面布局", "显示项", "自定义", "layout"),
        )
    )
    add(
        SettingsEntry(
            title = "底部导航栏设置",
            section = SettingsCategory.Appearance.title,
            category = SettingsCategory.Appearance,
            page = null,
            keywords = listOf("导航", "导航栏", "底部", "标签栏", "tab", "navbar"),
        )
    )
    add(
        SettingsEntry(
            title = "翻译 AI 设置",
            section = SettingsCategory.Chat.title,
            category = SettingsCategory.Chat,
            page = SettingsPage.Translation,
            keywords = listOf("翻译AI", "消息翻译", "目标语言", "自定义供应商", "模型", "优先级", "Chat Completions", "Responses", "Anthropic", "API Key"),
        )
    )
    add(
        SettingsEntry(
            title = "聊天界面动画",
            section = SettingsCategory.Chat.title,
            category = SettingsCategory.Chat,
            page = null,
            keywords = listOf("动画", "聊天动画", "动效", "animation"),
        )
    )
    add(
        SettingsEntry(
            title = "消息列表拖拽动画",
            section = SettingsCategory.Chat.title,
            category = SettingsCategory.Chat,
            page = null,
            keywords = listOf("拖拽", "消息列表", "位置动画", "drag"),
        )
    )
    add(
        SettingsEntry(
            title = "聊天消息下拉菜单",
            section = SettingsCategory.Chat.title,
            category = SettingsCategory.Chat,
            page = null,
            keywords = listOf("上下文", "长按", "弹窗", "消息菜单", "context menu"),
        )
    )

    add(
        SettingsEntry(
            title = "消息单击下拉菜单",
            section = SettingsCategory.Chat.title,
            category = SettingsCategory.Chat,
            page = null,
            keywords = listOf("单击", "消息菜单", "下拉", "默认", "菜单项全部显示", "展开全部", "menu"),
        )
    )
    add(
        SettingsEntry(
            title = "消息滑动操作",
            section = SettingsCategory.Chat.title,
            category = SettingsCategory.Chat,
            page = null,
            keywords = listOf("滑动引用消息", "滑动", "引用", "回复", "编辑", "swipe", "quote"),
        )
    )
    add(
        SettingsEntry(
            title = "消息滑动方向",
            section = SettingsCategory.Chat.title,
            category = SettingsCategory.Chat,
            page = null,
            keywords = listOf("滑动引用方向", "方向", "仅左滑", "仅右滑", "左右滑", "滑动回复", "滑动编辑", "swipe"),
        )
    )

    add(
        SettingsEntry(
            title = "滑动动作",
            section = SettingsCategory.Chat.title,
            category = SettingsCategory.Chat,
            page = null,
            keywords = listOf("滑动引用", "滑动编辑", "回复", "动作", "swipe", "edit"),
        )
    )

    // ==================== 一级页：账户 ====================
    add(
        SettingsEntry(
            title = "在线设备",
            section = SettingsCategory.Account.title,
            category = SettingsCategory.Account,
            page = null,
            keywords = listOf("设备", "登录设备", "在线", "devices"),
        )
    )
    add(
        SettingsEntry(
            title = "切换账号",
            section = SettingsCategory.Account.title,
            category = SettingsCategory.Account,
            page = null,
            keywords = listOf("账号", "切换", "多账号", "account", "switch"),
        )
    )
    add(
        SettingsEntry(
            title = "修改密码",
            section = SettingsCategory.Account.title,
            category = SettingsCategory.Account,
            page = null,
            keywords = listOf("密码", "改密码", "password"),
        )
    )
    add(
        SettingsEntry(
            title = "黑名单",
            section = SettingsCategory.Account.title,
            category = SettingsCategory.Account,
            page = null,
            keywords = listOf("屏蔽", "拉黑", "黑名单", "block", "blacklist"),
        )
    )
    add(
        SettingsEntry(
            title = "网易云账号",
            section = SettingsCategory.Account.title,
            category = SettingsCategory.Account,
            page = null,
            keywords = listOf("网易云", "音乐", "ncm", "登录"),
        )
    )

    // ==================== 一级页：内容 ====================
    add(
        SettingsEntry(
            title = "HTML设置",
            section = SettingsCategory.Content.title,
            category = SettingsCategory.Content,
            page = null,
            keywords = listOf("html", "网页", "javascript", "网页设置"),
        )
    )
    add(
        SettingsEntry(
            title = "上传原图",
            section = SettingsCategory.Content.title,
            category = SettingsCategory.Content,
            page = null,
            keywords = listOf("原图", "画质", "上传", "图片质量"),
        )
    )
    add(
        SettingsEntry(
            title = "已保存的语音",
            section = SettingsCategory.Voice.title,
            category = SettingsCategory.Voice,
            page = null,
            keywords = listOf("语音", "音频", "录音", "audio"),
        )
    )
    add(
        SettingsEntry(
            title = "允许发送空文本消息",
            section = SettingsCategory.Content.title,
            category = SettingsCategory.Content,
            page = null,
            keywords = listOf("空消息", "空文本", "空白消息"),
        )
    )

    // ==================== 一级页：分享 ====================
    add(
        SettingsEntry(
            title = "外部分享",
            section = SettingsCategory.Content.title,
            category = SettingsCategory.Content,
            page = null,
            keywords = listOf("分享", "外部", "share"),
        )
    )

    // ==================== 一级页：云湖工具 ====================
    add(
        SettingsEntry(
            title = "云湖工具箱",
            section = SettingsCategory.Tools.title,
            category = SettingsCategory.Tools,
            page = null,
            keywords = listOf("工具箱", "工具", "社区", "表情包", "websocket", "快捷入口"),
        )
    )

    // ==================== 一级页：通知 ====================
    add(
        SettingsEntry(
            title = "耗电设置设为无限制",
            section = SettingsCategory.Notifications.title,
            category = SettingsCategory.Notifications,
            page = null,
            keywords = listOf("耗电", "电池", "省电", "后台", "无限制", "battery", "doze", "推送"),
        )
    )
    add(
        SettingsEntry(
            title = "消息推送常驻服务",
            section = SettingsCategory.Notifications.title,
            category = SettingsCategory.Notifications,
            page = null,
            keywords = listOf("推送", "常驻", "前台服务", "后台", "自启", "notification", "push"),
        )
    )
    add(
        SettingsEntry(
            title = "通知权限设置",
            section = SettingsCategory.Notifications.title,
            category = SettingsCategory.Notifications,
            page = null,
            keywords = listOf("通知", "权限", "通知栏", "渠道", "notification permission"),
        )
    )
    add(
        SettingsEntry(
            title = "强制关闭音乐通知",
            section = SettingsCategory.Notifications.title,
            category = SettingsCategory.Notifications,
            page = null,
            keywords = listOf("通知", "音乐", "关闭通知", "notification"),
        )
    )

    // ==================== 一级页：外部推送 (ntfy) ====================
    add(
        SettingsEntry(
            title = "ntfy 通知",
            section = SettingsCategory.Notifications.title,
            category = SettingsCategory.Notifications,
            page = null,
            keywords = listOf("ntfy", "推送", "外部推送", "通知转发", "push", "topic"),
        )
    )
    add(
        SettingsEntry(
            title = "获取 ntfy 密钥",
            section = SettingsCategory.Notifications.title,
            category = SettingsCategory.Notifications,
            page = null,
            keywords = listOf("ntfy", "密钥", "key", "topic", "订阅", "生成"),
        )
    )
    add(
        SettingsEntry(
            title = "自定义 ntfy 服务器",
            section = SettingsCategory.Notifications.title,
            category = SettingsCategory.Notifications,
            page = null,
            keywords = listOf("ntfy", "服务器", "server", "自建", "ntfy.sh"),
        )
    )
    add(
        SettingsEntry(
            title = "发送测试通知",
            section = SettingsCategory.Notifications.title,
            category = SettingsCategory.Notifications,
            page = null,
            keywords = listOf("ntfy", "测试", "test", "推送测试"),
        )
    )

    // ==================== 一级页：显示设置 ====================
    add(
        SettingsEntry(
            title = "显示内联表情",
            section = SettingsCategory.Chat.title,
            category = SettingsCategory.Chat,
            page = null,
            keywords = listOf("表情", "内联", "emoji", "表情渲染"),
        )
    )
    add(
        SettingsEntry(
            title = "选择表情后自动收回",
            section = SettingsCategory.Chat.title,
            category = SettingsCategory.Chat,
            page = null,
            keywords = listOf("表情面板", "自动收回", "表情"),
        )
    )
    add(
        SettingsEntry(
            title = "长按发送自动发 Markdown",
            section = SettingsCategory.Chat.title,
            category = SettingsCategory.Chat,
            page = null,
            keywords = listOf("长按", "markdown", "发送", "md"),
        )
    )
    add(
        SettingsEntry(
            title = "字体大小",
            section = SettingsCategory.Appearance.title,
            category = SettingsCategory.Appearance,
            page = null,
            keywords = listOf("字体", "字号", "文字大小", "font", "缩放"),
        )
    )
    add(
        SettingsEntry(
            title = "组件大小",
            section = SettingsCategory.Appearance.title,
            category = SettingsCategory.Appearance,
            page = null,
            keywords = listOf("组件", "缩放", "界面大小", "dpi", "scale"),
        )
    )
    add(
        SettingsEntry(
            title = "内存阈值自动清理",
            section = SettingsCategory.Network.title,
            category = SettingsCategory.Network,
            page = null,
            keywords = listOf("内存", "清理", "内存清理", "memory"),
        )
    )
    add(
        SettingsEntry(
            title = "缓存自动清理",
            section = SettingsCategory.Network.title,
            category = SettingsCategory.Network,
            page = null,
            keywords = listOf("定时", "定量", "容量", "间隔", "磁盘", "清理记录", "清除缓存", "cache"),
        )
    )
    add(
        SettingsEntry(
            title = "省流量模式",
            section = SettingsCategory.Network.title,
            category = SettingsCategory.Network,
            page = null,
            keywords = listOf("省流量", "流量", "data saver", "图片自动加载", "Wi-Fi", "移动数据", "漫游", "原图", "动图", "图片大小"),
        )
    )
    add(
        SettingsEntry(
            title = "禁用 WebSocket",
            section = SettingsCategory.Network.title,
            category = SettingsCategory.Network,
            page = null,
            keywords = listOf("websocket", "长连接", "网络", "ws"),
        )
    )
    add(
        SettingsEntry(
            title = "WebP压缩质量",
            section = SettingsCategory.Content.title,
            category = SettingsCategory.Content,
            page = null,
            keywords = listOf("webp", "压缩", "图片质量", "画质"),
        )
    )
    add(
        SettingsEntry(
            title = "HTML消息显示原文",
            section = SettingsCategory.Content.title,
            category = SettingsCategory.Content,
            page = null,
            keywords = listOf("html", "原文", "源码", "raw"),
        )
    )
    add(
        SettingsEntry(
            title = "Markdown消息显示原文",
            section = SettingsCategory.Content.title,
            category = SettingsCategory.Content,
            page = null,
            keywords = listOf("markdown", "原文", "源码", "raw", "md"),
        )
    )
    add(
        SettingsEntry(
            title = "A2UI消息显示原文",
            section = SettingsCategory.Content.title,
            category = SettingsCategory.Content,
            page = null,
            keywords = listOf("a2ui", "原文", "源码", "raw"),
        )
    )
    add(
        SettingsEntry(
            title = "长文自动折叠",
            section = SettingsCategory.Content.title,
            category = SettingsCategory.Content,
            page = null,
            keywords = listOf("长文", "折叠", "收起", "长消息"),
        )
    )

    add(
        SettingsEntry(
            title = "会话消息预览行数",
            section = SettingsCategory.Appearance.title,
            category = SettingsCategory.Appearance,
            page = null,
            keywords = listOf("会话", "预览", "消息行数", "10行", "列表"),
        )
    )

    add(
        SettingsEntry(
            title = "底部导航栏自动收起",
            section = SettingsCategory.Appearance.title,
            category = SettingsCategory.Appearance,
            page = null,
            keywords = listOf("底栏", "导航栏", "自动隐藏", "自动收起", "滚动", "始终显示"),
        )
    )

    add(
        SettingsEntry(
            title = "预见性返回动画",
            section = SettingsCategory.Appearance.title,
            category = SettingsCategory.Appearance,
            page = null,
            keywords = listOf("Cupertino", "iOS", "预测性返回", "返回手势", "动画", "predictive", "back"),
        )
    )

    // ==================== 一级页：主题设置 ====================
    add(
        SettingsEntry(
            title = "主题模式",
            section = SettingsCategory.Appearance.title,
            category = SettingsCategory.Appearance,
            page = null,
            keywords = listOf("主题", "深色", "暗色", "浅色", "夜间", "dark", "light", "mode"),
        )
    )

    // ==================== 一级页：个性化 ====================
    add(
        SettingsEntry(
            title = "聊天背景",
            section = SettingsCategory.Appearance.title,
            category = SettingsCategory.Appearance,
            page = null,
            keywords = listOf("背景", "聊天背景", "壁纸", "background", "wallpaper"),
        )
    )
    add(
        SettingsEntry(
            title = "主题颜色",
            section = SettingsCategory.Appearance.title,
            category = SettingsCategory.Appearance,
            page = null,
            keywords = listOf("主题色", "颜色", "配色", "accent", "color"),
        )
    )

    // ==================== 一级页：TTS ====================
    add(
        SettingsEntry(
            title = "启用TTS功能",
            section = SettingsCategory.Voice.title,
            category = SettingsCategory.Voice,
            page = null,
            keywords = listOf("tts", "文字转语音", "语音朗读", "朗读"),
        )
    )
    add(
        SettingsEntry(
            title = "语速",
            section = SettingsCategory.Voice.title,
            category = SettingsCategory.Voice,
            page = null,
            keywords = listOf("语速", "速度", "朗读速度", "speech rate"),
        )
    )
    add(
        SettingsEntry(
            title = "音调",
            section = SettingsCategory.Voice.title,
            category = SettingsCategory.Voice,
            page = null,
            keywords = listOf("音调", "音高", "pitch"),
        )
    )

    // ==================== 一级页：关于 / 账户管理 ====================
    add(
        SettingsEntry(
            title = "应用详情",
            section = SettingsCategory.About.title,
            category = SettingsCategory.About,
            page = null,
            keywords = listOf("版本", "关于", "开发者", "app info", "version"),
        )
    )
    add(
        SettingsEntry(
            title = "退出登录",
            section = SettingsCategory.Account.title,
            category = SettingsCategory.Account,
            page = null,
            keywords = listOf("退出", "登出", "logout", "sign out"),
        )
    )

    add(SettingsEntry("本地 API", SettingsCategory.Tools.title, null,
        listOf("本地接口", "api", "agent", "http"), SettingsCategory.Tools))
    add(SettingsEntry("非 VIP 分块上传", SettingsCategory.Content.title, null,
        listOf("大文件", "分块", "上传", "文件", "vip"), SettingsCategory.Content))
    add(SettingsEntry("显示头像框", SettingsCategory.Appearance.title, null,
        listOf("头像", "头像框", "装饰"), SettingsCategory.Appearance))
    add(SettingsEntry("头像框设置", SettingsCategory.Appearance.title, null,
        listOf("头像", "头像框", "边框", "装饰", "avatar", "frame"), SettingsCategory.Appearance))
    listOf(
        "添加头像框" to listOf("导入", "多选", "PNG", "WebP", "素材", "头像框"),
        "头像框尺寸" to listOf("大小", "缩放", "比例", "滑动条", "无级", "头像框"),
        "选择头像框资源说明" to listOf("说明", "帮助", "透明", "资源", "文档", "头像框")
    ).forEach { (title, keywords) ->
        add(SettingsEntry(title, SettingsCategory.Appearance.title, SettingsPage.AvatarFrames,
            keywords, SettingsCategory.Appearance))
    }
    add(SettingsEntry("动画反转", SettingsCategory.Appearance.title, null,
        listOf("反转", "返回", "Cupertino", "动画"), SettingsCategory.Appearance))

    add(SettingsEntry("分块上传协议", SettingsCategory.Content.title, null,
        listOf("分块", "上传", "协议", "Canary", "Yunhu-rickkobe"), SettingsCategory.Content))
    add(SettingsEntry("分块大小", SettingsCategory.Content.title, null,
        listOf("分块", "大小", "MB", "大文件"), SettingsCategory.Content))
    listOf(
        "本地服务器" to listOf("本地", "API", "HTTP", "启动", "服务"),
        "监听端口" to listOf("本地", "API", "端口", "port"),
        "仅本机可访问" to listOf("本地", "API", "局域网", "绑定", "localhost")
    ).forEach { (title, keywords) ->
        add(SettingsEntry(title, SettingsCategory.Tools.title, SettingsPage.LocalApi, keywords, SettingsCategory.Tools))
    }
    listOf("全局默认", "按会话覆盖").forEach { title ->
        add(SettingsEntry(title, SettingsCategory.Content.title, SettingsPage.Share,
            listOf("外部分享", "分享目标", "分享应用", "会话", "默认"), SettingsCategory.Content))
    }

    // ==================== 二级页：布局设置 ====================
    addAll(
        layoutPageEntries()
    )
    addAll(
        chatEffectEntries()
    )

    // ==================== 二级页：HTML 设置 ====================
    addAll(
        htmlPageEntries()
    )

    listOf(
        "开发者" to listOf("作者", "开发者", "developer"),
        "检查更新" to listOf("升级", "更新", "版本", "update"),
        "GitHub 源代码" to listOf("github", "源码", "开源", "仓库"),
        "许可证" to listOf("许可", "协议", "GPL", "license")
    ).forEach { (title, keywords) ->
        add(SettingsEntry(title, SettingsCategory.About.title, SettingsPage.AppInfo, keywords, SettingsCategory.About))
    }

    // ==================== 二级页：导航栏 ====================
    com.yhchat.canary.data.model.NavigationConfig.getAllAvailableItems().forEach { item ->
        add(SettingsEntry(item.title, SettingsCategory.Appearance.title, SettingsPage.Navigation,
            listOf("导航栏", "导航项", "显示", "隐藏", "排序", "底栏", item.id), SettingsCategory.Appearance))
    }
    add(
        SettingsEntry(
            title = "自定义导航栏",
            section = SettingsCategory.Appearance.title,
            category = SettingsCategory.Appearance,
            page = SettingsPage.Navigation,
            keywords = listOf("导航项", "显示", "隐藏", "排序", "拖拽")
        )
    )
}

/**
 * 布局设置二级页的条目。
 *
 * 这些标题取自 `LayoutSettingsActivity` 里的 `SettingsRow(title = ...)`，
 * 分组名就是那一页的分区标题。
 */
private fun layoutPageEntries(): List<SettingsEntry> {
    val page = SettingsPage.Layout
    val sectionOf = SettingsCategory.Appearance.title
    fun entry(title: String, vararg keywords: String) = SettingsEntry(
        title = title,
        section = sectionOf,
        category = SettingsCategory.Appearance,
        page = page,
        keywords = keywords.toList()
    )

    return listOf(
        // 会话列表
        entry("头像显示", "会话列表", "头像", "topbar"),
        entry("搜索框", "会话列表", "搜索", "search"),
        entry("加号按钮", "会话列表", "加号", "plus", "新建"),
        entry("添加用户/群聊/机器人", "加号菜单", "添加", "好友", "群聊"),
        entry("创建群聊/机器人", "加号菜单", "创建", "群聊", "机器人"),
        entry("扫一扫", "加号菜单", "扫一扫", "二维码", "qr", "扫码"),
        entry("显示置顶会话", "置顶", "置顶", "pin"),
        entry("布局方式", "置顶", "布局", "排列"),
        entry("显示折叠/展开按钮", "置顶", "折叠", "展开"),
        entry("显示内容", "置顶", "内容", "显示"),
        entry("平铺对齐方式", "置顶", "平铺", "对齐"),
        entry("会话排序", "会话列表", "优先级", "顺序", "@消息", "普通消息", "免打扰消息", "时间"),
        entry("置顶会话自由排序", "置顶排序", "会话排序", "拖动", "拖拽", "换位"),
        entry("未读消息红点", "显示项", "红点", "未读", "badge"),
        entry("会话列表", "会话", "列表", "显示", "隐藏"),

        // 社区
        entry("热门", "社区", "热门", "tab"),
        entry("全部", "社区", "全部", "tab"),
        entry("关注", "社区", "关注", "tab"),
        entry("更多", "社区", "更多", "tab"),
        entry("我的文章", "社区更多", "我的文章", "文章"),
        entry("查看推荐文章", "社区更多", "推荐", "文章"),
        entry("我的收藏", "社区更多", "收藏", "collection"),
        entry("被屏蔽的用户", "社区更多", "屏蔽", "黑名单"),
        entry("新建分区", "社区更多", "分区", "板块", "board"),
        entry("我管理的分区", "社区更多", "管理", "分区", "板块"),

        // 通讯录 / 发现 / 机器人商店
        entry("申请/邀请列表", "通讯录", "申请", "邀请", "好友申请"),
        entry("好友", "通讯录", "好友", "friend"),
        entry("我加入的群聊", "通讯录", "群聊", "joined"),
        entry("机器人", "通讯录", "机器人", "bot"),
        entry("我创建的机器人", "通讯录", "机器人", "创建", "bot"),
        entry("机器人列表", "发现", "机器人", "bot"),
        entry("发现群聊", "发现", "群聊", "发现"),
        entry("Banner轮播", "机器人商店", "banner", "轮播"),

        // 我的
        entry("用户ID", "我的", "id", "用户"),
        entry("VIP标识", "我的", "vip", "标识"),
        entry("内测标识", "我的", "内测", "beta", "标识"),
        entry("个人信息", "我的", "资料", "信息"),
        entry("手机号", "我的", "手机", "phone"),
        entry("邮箱", "我的", "邮箱", "email"),
        entry("金币", "我的", "金币", "coin"),
        entry("VIP到期时间", "我的", "vip", "到期"),
        entry("邀请码", "我的", "邀请码", "invite"),

        // 聊天界面
        entry("强制关闭大屏模式", "聊天", "大屏", "平板", "tablet"),
        entry("隐藏TopAppBar", "聊天", "顶栏", "topbar", "隐藏"),
        entry("大屏下隐藏返回键", "聊天", "返回键", "大屏", "back"),
        entry("TTS语音按钮", "聊天", "tts", "语音按钮"),
        entry("刷新按钮", "聊天", "刷新", "refresh"),
        entry("群主标识", "成员标识", "群主", "标识", "owner"),
        entry("管理员标识", "成员标识", "管理员", "标识", "admin"),
        entry("成员标签", "成员标识", "标签", "level"),
        SettingsEntry("加号按钮", sectionOf, page, listOf("聊天", "输入框", "加号", "附件"),
            SettingsCategory.Appearance, "聊天界面 - 输入框按钮"),
        entry("聊天背景与模糊", "背景", "模糊", "渐变", "纯色", "M3"),
        entry("麦克风按钮", "输入框", "麦克风", "语音输入", "mic"),
        entry("指令按钮", "输入框", "指令", "command"),
        entry("表情按钮", "输入框", "表情", "emoji"),
        entry("显示机器人看板", "聊天其他", "机器人", "看板", "board"),
        entry("显示菜单按钮栏", "聊天其他", "菜单", "按钮栏")
    )
}

private fun chatEffectSection(title: String): String = when {
    title.startsWith("顶栏") -> "顶栏"
    title.startsWith("底部") || title.startsWith("输入区") -> "底部底板"
    title.startsWith("输入框") || title.startsWith("圆角条") -> "输入框圆角条"
    title.startsWith("机器人看板") || title.startsWith("群看板") -> "机器人看板"
    title.startsWith("文字") || title.startsWith("壁纸文字") -> "壁纸上的文字"
    title.startsWith("壁纸") || title.startsWith("反转壁纸") -> "聊天壁纸"
    else -> "全局"
}

private fun chatEffectEntries(): List<SettingsEntry> = listOf(
    "聊天背景与模糊", "启用聊天界面模糊", "仅有背景壁纸时模糊",
    "顶栏背景", "顶栏模糊程度", "顶栏背景渐变", "顶栏背景渐变强度", "顶栏自定义渐变颜色", "顶栏渐变颜色", "顶栏渐进模糊映射",
    "底部底板背景", "底部底板模糊程度", "底部背景渐变", "底部背景渐变强度", "底部自定义渐变颜色", "底部渐变颜色", "输入区渐进模糊映射",
    "输入框圆角条背景", "输入框圆角条不透明度", "输入框内模糊", "输入框内模糊程度", "圆角条渐进模糊映射",
    "机器人看板背景", "机器人看板模糊程度", "群看板渐进模糊映射",
    "壁纸模糊", "壁纸模糊程度", "壁纸渐进模糊映射", "反转壁纸模糊方向", "壁纸模糊范围", "壁纸莫奈取色",
    "文字自适应壁纸", "文字自适应强度", "壁纸文字衬底", "文字衬底不透明度"
).map { title -> SettingsEntry(title, SettingsCategory.Appearance.title, SettingsPage.ChatEffects,
    listOf("聊天", "背景", "模糊", "渐变", "纯色", "M3", "颜色", "blur", "毛玻璃"),
    SettingsCategory.Appearance, if (title == "聊天背景与模糊") null else chatEffectSection(title)) }

/** HTML 设置二级页的条目。 */
private fun htmlPageEntries(): List<SettingsEntry> {
    val page = SettingsPage.Html
    fun entry(title: String, vararg keywords: String) = SettingsEntry(
        title = title,
        section = SettingsCategory.Content.title,
        category = SettingsCategory.Content,
        page = page,
        keywords = keywords.toList()
    )

    return listOf(
        entry("HTML 渲染器测试", "HTML", "渲染", "原生", "测试", "网页", "源码", "URL", "renderer", "战双", "Wiki"),
        entry("启用JavaScript", "javascript", "js", "脚本"),
        entry("允许缩放", "缩放", "手势缩放", "zoom"),
        entry("加载图片", "图片", "加载图片", "image"),
        entry("缓存模式", "缓存", "cache"),
        entry("User Agent", "ua", "标识", "useragent")
    )
}

/**
 * 二级页的启动器。
 *
 * 索引里只存 [SettingsPage]，真正跳转集中在这里 —— 加二级页时只改这一处，
 * 不用回到索引里逐条改 lambda。
 */
internal fun openSettingsPage(
    context: Context,
    page: SettingsPage,
    highlightTitle: String? = null,
    highlightSection: String? = null
) {
    val activityClass = when (page) {
        SettingsPage.Layout -> LayoutSettingsActivity::class.java
        SettingsPage.ChatEffects -> ChatEffectsSettingsActivity::class.java
        SettingsPage.Html -> HtmlSettingsActivity::class.java
        SettingsPage.Translation -> TranslationSettingsActivity::class.java
        SettingsPage.OnlineDevices -> OnlineDevicesActivity::class.java
        SettingsPage.AppInfo -> AppInfoActivity::class.java
        SettingsPage.SavedAudios -> SavedAudiosActivity::class.java
        SettingsPage.Share -> ExternalShareManagerActivity::class.java
        SettingsPage.Navigation -> NavigationSettingsActivity::class.java
        SettingsPage.LocalApi -> LocalApiActivity::class.java
        SettingsPage.AvatarFrames -> AvatarFrameSettingsActivity::class.java
    }
    context.startActivity(android.content.Intent(context, activityClass).apply {
        highlightTitle?.let { putExtra(SettingsHighlightExtra, it) }
        highlightSection?.let { putExtra(SettingsHighlightSectionExtra, it) }
        if (context !is android.app.Activity) addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    })
}
