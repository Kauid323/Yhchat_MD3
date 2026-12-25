# Yhchat Canary Experimental
在canary分支上进行更激进的修改

<p align="center">
  <img src="https://img.shields.io/badge/Kotlin-2.2.21-7F52FF?logo=kotlin" alt="Kotlin"/>
  <img src="https://img.shields.io/badge/Jetpack%20Compose-1.9.0-4285F4?logo=android" alt="Compose"/>
  <img src="https://img.shields.io/badge/Material%20You-3.0-757575?logo=material-design" alt="Material You"/>
  <img src="https://img.shields.io/badge/License-GPL%20v3-blue.svg" alt="License"/>
  <img src="https://img.shields.io/github/stars/Kauid323/Yhchat_md3?style=social" alt="Stars"/>
</p>

![image](https://github.com/user-attachments/assets/96b2dc98-0368-443c-bcb6-aa64f6eafe4f)


# 已经实现的功能：
- [x] 手机号/邮箱/用户Token登录
- [x] 删除/显示会话/管理置顶会话
- [x] 完整解析消息
- [x] Websocket消息实时同步/实时更新会话/草稿同步/流式消息
- [x] 解析和发送普通/HTML/Markdown/图片/文件/视频/语音/表情/指令/A2UI消息
- [x] 搜索用户/群聊/机器人，并且添加
- [x] 查看用户/机器人/群聊详情（并且实现protobuf解析）
- [x] 播放语音/下载文件消息，可保存语音到本地
- [x] 查看个人资料
- [x] 修改邀请码/名称/头像/查看云湖总用户
- [x] 修改密码/绑定邮箱
- [x] 搜索会话/口令进群
- [x] 创建群聊/机器人
- [x] 查找引用消息
- [x] 各种群聊管理功能...
- [x] 社区
  - 分区列表
  - 查看关注的分区
  - 查看我发布的文章/已收藏的文章/官方推荐文章
  - 分区文章列表
  - 解析Markdown语法文章
  - 发送普通(或Markdown)类型/评论/分享/点赞/收藏/打赏文章
  - 查看作者/评论者详情
  - 搜索文章/分区
  - 查看分区下绑定的群聊，并且支持申请加入
  - 删除/编辑自己的文章
  - 查看文章详情
  - 屏蔽/取消屏蔽发送文章的用户
  - 分区管理/查看管理分区的关注列表
  - 新建分区/管理分区/删除分区
- [x] 机器人
  - 查看自己创建的机器人列表
  - 编辑/删除机器人
  - 清空上下文
  - 设置机器人大模型相关参数
  - 连接机器人websocket接收消息测试
- [x] 金币
  - 查看金币余额
  - 金币兑换物品
  - 查看金币记录
  - 查看任务明细  
       
# 自定义头像框

入口：设置 → 外观与界面 → 头像框设置。支持通过系统选择器多选导入透明 PNG / 静态 WebP，保存多个素材，分别连续调整尺寸，并使用当前登录账号的真实头像预览。新安装不再内置固定头像框资源。

资源规格、原内置素材的实测尺寸和使用范围见[头像框资源支持说明](docs/avatar-frame-support.md)。

# Murexide 插件

入口：设置 → 工具与高级 → Murexide 插件。导入原始 ZIP 插件包后可启用、停用、卸载、查看运行日志，并打开插件声明的页面。安装前会显示作者、版本及声明权限；更新保留插件数据和原有启用状态。

兼容根目录的 `manifest.json`、`onInstalled.lua`、`onLaunched.lua`、`onEvent/regular/` 和按 Activity 类名划分的事件，以及 `pages/pages.json`（兼容旧的 `pluginPage/page.json`）页面注册。使用与上游相同的 Lua 引擎，支持命名参数、动态表达式、界面组件、应用内浮层、插件存储、HTTP、消息发送与撤回等宿主接口。

页面事件和 `StartActivity` 会转换 Murexide 与本客户端的包名前缀；依赖 Murexide 独有 Activity 或内部实现的插件仍需适配。本客户端不把插件的 `minVersion` 与 Canary 版本号直接比较，因为两者的版本编码不同。插件只在应用进程运行期间执行，不提供应用退出后的常驻保证。

插件运行逻辑改编自 [Murexide](https://github.com/murexide-project/Murexide/tree/8d6819159dc0b723e4337643e68adbd66103056e/app/src/main/java/com/juhao/murexide/plugin)，保留 GPL-3.0 许可及源代码出处。

# Todo：
- 机器人变量显示
- 发送消息带机器人变量（有机器人变量时才会有）
- 修生成聊天记录功能
- 更强壮的html解析器


> 最新构建请看[Actions](https://github.com/Kauid323/Yhchat_MD3/actions)，正式版下载请点击[Release](https://github.com/Kauid323/Yhchat_MD3/releases)下载，或[加入云湖群聊](https://yhfx.jwznb.com/share?key=csahOdGjPUYX&ts=1778391867)，使用高速下载通道

# 特别感谢 / Credits
### [yhchatAPI](https://github.com/yh-Tpdev/yhchatAPI)
### [FlymeLive](https://github.com/wsu2059q/FlymeLive)
### [图标@星河间](https://github.com/Kauid323/Yhchat_MD3/issues/12)
### [HtmlText](https://github.com/ch4rl3x/HtmlText/)
### [Reorderable](https://github.com/Calvin-LL/Reorderable)
### [KsoupHtml](https://github.com/MohamedRejeb/Ksoup)
### [轻昼](http://github.com/shijuhao/QingZhouCE)
### [Oolong](https://github.com/HuanCheng65/Oolong)
### [markdown_widget](https://github.com/asjqkkkk/markdown_widget)
### [A2UI-Andorid](https://github.com/lmee/A2UI-Android)
### [flutter_widget_from_html](https://github.com/daohoangson/flutter_widget_from_html)
### [Chromium Blink](https://chromium.googlesource.com/chromium/src/+/refs/heads/main/third_party/blink/)
### [multiplatform-markdown-renderer](https://github.com/mikepenz/multiplatform-markdown-renderer)
### [KoalaPlot](https://github.com/KoalaPlot/koalaplot-core)
### [digram](https://github.com/huarangmeng/diagram)
### [mdx](https://github.com/mdx-js/mdx/)
### [VuePress](https://github.com/vuepress)
### [yunhu-richkobe](https://github.com/yibanm/yunhu-richkobe)
### [Avium Screenshot Edit](https://github.com/AviumUI/android_packages_apps_ScreenshotEdit)

以及项目里用到的所有库

# 声明
此项目（Yhchat_MD3）是个人为了兴趣而开发, 仅用于学习和测试，请于下载后24小时内删除。 所用API皆从官方网站收集, 不提供任何破解内容。

