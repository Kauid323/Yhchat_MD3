# Emoji 和 VuePress Markdown 静态兼容

`MarkdownText` 默认开启 `enableEmojiShortcodes` 和 `enableVuePress`，可分别关闭。处理顺序为 emoji、VuePress 静态扩展、MDX、已有 Markdown 标准化。折叠内容递归展示时不重复执行扩展。

## Emoji

离线使用 markdown-it-emoji 3.0.0 full 数据（1903 个名称/别名）。例如 `:smile:` → 😄，`:tada:` → 🎉，`:+1:` → 👍。数据来源和 MIT 许可随 assets/markdown 资源分发。

代码、转义的短码、链接目标、裸 URL 和 HTML 标签属性保持原文。原始 HTML 块整体不处理。未知名称和图片型 GitHub 表情（如 `:octocat:`）保持原文，显示效果取决于设备字体。

## VuePress

- `::: tip/info/note/warning/danger 自定义标题`：原生带背景提示卡片，内容可继续渲染 Markdown、代码和图表，支持嵌套。
- `::: details 标题`：顶层折叠块；嵌套折叠块以引用展示。
- 完整且包含键的开头 YAML frontmatter 作为元数据隐藏。
- `[[toc]]` / `[toc]`：生成二、三级 ATX 标题的可点击目录，与正文标题共用锚点规则。
- `[文字](#标题锚点)`：将对应 Markdown 标题滚入可见区域，支持中文、百分号编码和重复标题编号。兼容 `(##标题)`，但标准写法始终只用一个 `#`，不随标题级别变化。
- 标题末尾 `{#custom-anchor}` 优先注册为显式 ID，尾缀不显示；自动 ID 从全篇 Markdown AST 预先分配。跳转使用宿主 Compose 滚动容器，未展开折叠块和未选中 tab 的标题需要先显示，找不到时给出提示。
- Tabs 使用 Material PrimaryScrollableTabRow + Tab 横向滚动栏，支持选中指示器，不再使用 FilterChip。
- `[^id]` / `[^id]: 定义` 与 `^[行内脚注]` 生成可跳转脚注区，定义支持两空格缩进续段；暂不支持返回引用按钮。
- `component Badge` 代码围栏支持简单 YAML/严格 JSON 的 text/type，渲染原生 Badge；任意 Vue 组件不执行。
- `::: v-pre` 移除容器标记并原样显示花括号表达式，内部 Markdown 正常处理。
- 静态 `<Badge text="演示" type="tip" />`：强调文本。
- 代码围栏 `ts{1,3-5} title="示例.ts" :line-numbers=2`：标题、指定行文本背景、起始行号。默认显示行号，`:no-line-numbers` 关闭。
- `:collapsed-lines` / `:collapsed-lines=10` 折叠长代码，`:no-collapsed-lines` 禁用；可点击展开。
- `[!code ++]`、`[!code --]`、`[!code focus]`、`[!code highlight]`、`[!code warning]`、`[!code error]` 为代码行附加显示样式。支持 `:数量` 后缀。标记从显示文本去掉，复制仍保留原始代码。
- `::: tabs` / `::: code-tabs` 支持 `@tab`、`@tab:active`、`标题#值`、同文档 `tabs#id` 同步切换。code-tabs只取各页首个代码块；选择在当前文档实例内保留，不跨应用重启保存。
- 提示类型增加 `important/caution`，支持 `{no-title}` 和 `> [!NOTE]` 等 GFM 警告。
- `::: file-tree` 输出静态Unicode目录树，保留增删与强调标记，不提供节点折叠。
- `steps` 保留列表，`window/code-tree` 保留标题与内容；对齐容器目前展开其内容，不实现 CSS flex/grid 或任意属性布局。
- 普通文本支持 `==标记==`、`!!剧透!!`、`^上标^`、`~下标~`；剧透由显示/隐藏按钮切换。
- 代码复制按钮仍复制原始代码，不含显示行号。

```markdown
VuePress :tada:

[[toc]]

## 开始

::: tip 提示
支持 **Markdown** 内容。
:::

::: details 查看详情
这里是折叠内容 :smile:
:::
```

这些是原生静态展示适配，不是 VuePress 站点运行时。不执行 Vue 模板、动态组件和 v-pre 求值，不读取 `@[code]` 指向的文件，不实现站点路由转换。完整主题样式与第三方插件尚未实现。

参考：
- https://github.com/ikatyang/emoji-cheat-sheet
- https://vuepress.vuejs.org/zh/guide/markdown.html
- https://github.com/markdown-it/markdown-it-emoji/tree/3.0.0

## 图表

`mermaid`、`plantuml`/`puml` 使用 `io.github.huarangmeng:diagram-render:1.1.0`（MIT）：由 Kotlin 解析、布局并通过 Compose Canvas 绘制，不使用 WebView 或 JavaScript。Mermaid 流程图、序列图、甘特图等交由该库处理；支持 Material 3 主题与缩放，显示库返回的诊断并可查看源码。兼容范围以固定版本库为准，尚未运行用户示例验证。

旧 Mermaid JS 运行库、自写未集成 parser 及简化 PlantUML 转换器已经移除。

`echarts` 使用 `io.github.koalaplot:koalaplot-core:0.10.4`（MIT，最后一个 Android AAR minSdk 为 23 的稳定版；0.11.0 至 0.12.1 均为 24）原生 Compose 绘图，保留 ECharts JSON 输入格式，由 Kotlin 映射支持的配置。原 WebView 和 ECharts JavaScript 资产已移除。

支持单系列饼图/环图、多系列折线图/分组柱状图；映射 title.text/subtext、文字颜色、backgroundColor、数据名称/数值/颜色、系列颜色、图例显示，以及饼图百分比 radius/center。饼图扇区点击可显示数值和百分比。直角坐标支持 category/value x 轴和 value y 轴。

JSON 使用 Gson STRICT 模式并检查尾随内容，不执行函数；上限100000字符、40层嵌套、8个系列、2000个点。不支持的系列类型、堆叠、多坐标轴和无效数据明确报错；tooltip.formatter、阴影、平滑曲线、精确图例/标题定位等未映射配置显示提示。这不是完整 ECharts option 兼容层，布局由原生组件决定。

仅做静态复核，未编译或运行测试。
