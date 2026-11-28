# Emoji 和 VuePress Markdown 静态兼容

`MarkdownText` 默认开启 `enableEmojiShortcodes` 和 `enableVuePress`，可分别关闭。处理顺序为 emoji、VuePress 静态扩展、MDX、已有 Markdown 标准化。折叠内容递归展示时不重复执行扩展。

## Emoji

离线使用 markdown-it-emoji 3.0.0 full 数据（1903 个名称/别名）。例如 `:smile:` → 😄，`:tada:` → 🎉，`:+1:` → 👍。数据来源和 MIT 许可随 assets/markdown 资源分发。

代码、转义的短码、链接目标、裸 URL 和 HTML 标签属性保持原文。原始 HTML 块整体不处理。未知名称和图片型 GitHub 表情（如 `:octocat:`）保持原文，显示效果取决于设备字体。

## VuePress

- `::: tip/info/note/warning/danger 自定义标题`：标题和内容以引用展示，支持嵌套。
- `::: details 标题`：顶层折叠块；嵌套折叠块以引用展示。
- 完整且包含键的开头 YAML frontmatter 作为元数据隐藏。
- `[[toc]]` / `[toc]`：生成二、三级 ATX 标题的可点击目录，与正文标题共用锚点规则。
- `[文字](#标题锚点)`：将对应 Markdown 标题滚入可见区域，支持中文、百分号编码和重复标题编号。兼容 `(##标题)`，但标准写法始终只用一个 `#`，不随标题级别变化。
- 跳转使用宿主 Compose 滚动容器；未展开折叠块内的标题需要先展开。重复标题按当前已渲染标题顺序编号；折叠块隐藏同名标题时，编号可能与完整目录不同。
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

`echarts` 暂仍使用离线 ECharts 5.6.0 的独立受限 WebView 路径，最终由 `JSON.parse` 解析严格 JSON。已调研 KoalaPlot 等纯 Compose 替代库，但它们不直接兼容 ECharts option JSON，尚未选择并迁移。

仅做静态复核，未编译或运行测试。
