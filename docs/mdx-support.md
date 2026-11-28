# 原生 Markdown 中的静态 MDX 兼容

`MarkdownText` 默认开启 `enableMdx = true`。关闭该参数可以禁用 MDX 预处理。原有 Markdown 渲染、图片预览与链接处理继续使用现有组件。

这是一层静态内容适配，并非 `@mdx-js/mdx` 编译器或 React 运行时，不执行 JavaScript、不加载 ESM 模块，也不实例化自定义组件。

## 可阅读的内容

- Markdown 标题、列表、强调、链接、代码与图片。
- JSX Fragment `<>...</>` 和 JSX 注释 `{/* ... */}`。
- `className` / `htmlFor` 属性及简单字符串、布尔属性表达式。
- 自定义组件的 children：包装器展开，内部 Markdown 继续渲染。
- 有明确 MDX 特征的文档中，普通布局容器展开以保留其内部 Markdown；容器本身的布局和样式不会完整保留。
- 未知自闭合组件、动态 JSX 和 ESM 使用源码展示，不伪造执行结果。

例如：

```mdx
# 说明

<Notice>
  这里支持 **强调** 和 [链接](https://mdxjs.com/)。
</Notice>

<div className="note">
  > 容器内的 Markdown 引用。
</div>

{/* 这条注释不显示 */}

<Chart data={series} />
```

`Notice` 内的内容与引用会展示；`Chart` 没有原生组件实现，因此显示其源码。

## 边界

- 自动识别依赖明确的 MDX 特征；单独的普通 HTML 不会被强制解释为 MDX。
- 顶层 `{expression}` 不求值，保留原文。组件内部动态表达式按源码展示。
- 不支持 JavaScript 运算、组件导入、事件回调、React state、动态属性或对象形式的 `style` 执行。
- 不承诺完整 MDX 语法、作用域与排版一致性。
- 代码围栏与行内代码应保持原文；预处理输入上限为 256 KiB，超限保留原输入。

参考：https://mdxjs.com/docs/what-is-mdx/

当前改动仅做静态复核，未编译或运行测试。
