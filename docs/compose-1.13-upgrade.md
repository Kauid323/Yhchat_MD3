# Compose 1.13 与 CodeHigh 升级

- Compose BOM：2026.11.01（核心 1.13.0，Material 3 1.5.0）。
- AGP：9.4.1；Gradle Wrapper：9.6.0 bin。
- app/live/player：compileSdk 37 + compileSdkMinor 1；minSdk 24（用户确认放弃 Android 6.0 支持），targetSdk 未额外提高。
- 已直接提取官方 ui-android/runtime-android/animation-android 1.13.0 AAR，清单均为 minSdk 24。

实际使用的新特性：Markdown details 使用 CapturedAnimatedVisibility，收起时以最后画面完成动画；混排正文采用 LineHeightStyle.Mode.PerLine；代码横向溢出指示采用 computedStateOf。

代码语法高亮使用 io.github.huarangmeng:codehighlight-parser:1.3.0（MIT）。直接检查发布 AAR minSdk 23，依赖仅 Kotlin stdlib。未引入独立 renderer，继续复用现有代码块 UI、行号、复制、折叠与 VuePress 行标记。清理标记后对全段源码分词，按 offset 切片，保留跨行语法上下文。

R8 具体收紧和验证边界见 r8-size.md。Release 已开启代码/资源收缩，未测量实际 APK 变化。CI/本地需可取得 Android SDK 37.1；配置沿用 AGP 自动安装平台的现有方式。

依据：
- https://developer.android.google.cn/blog/posts/jetpack-compose-november-2026-release?hl=zh-cn
- https://dl.google.com/dl/android/maven2/androidx/compose/compose-bom/2026.11.01/compose-bom-2026.11.01.pom
- https://github.com/huarangmeng/codehigh

本轮仅检查发布源码、AAR 清单与静态差异；未构建、运行或新增测试。
