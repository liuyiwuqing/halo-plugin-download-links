# MCP 接入

通过 `site.muyin.downloadlinks.mcp` 包向 Halo MCP Server 暴露下载链接块的解析预览、卡片渲染与设置查看工具（全部只读、无副作用）。

## 依赖与注册

- `build.gradle`：`ext` 新增 `mcpServerApiVersion = '1.5.0'`，`compileOnly` / `testImplementation` 引入 `run.halo.mcpserver:api`，测试补充 `spring-boot-starter-test`。
- `plugin.yaml`：`spec.pluginDependencies` 追加可选依赖 `"mcp-server?": ">=1.5.0 & <2.0.0"`。
- `DownloadLinksMcpConfiguration`：`@ConditionalOnClass(name = "run.halo.mcpserver.api.McpToolProvider")` 条件注册 `McpToolSupport` 与 `DownloadLinksMcpToolProvider`（依赖 `DownloadLinksRenderer`、`ReactiveSettingFetcher`）。
- `DownloadLinksRenderer#previewBlocks(String html)`：新增的公开方法，复用插件解析器返回各 `download-links` 块偏移与已过滤不安全 URL 的链接（仅 MCP 预览使用，不改变文章渲染流程）。

## 工具清单（3 个，全部只读）

| 工具 | 说明 |
| --- | --- |
| `parse_download_links` | 输入 `html`（Markdown 渲染后的 HTML 或原始 HTML），返回 `blockCount`、`linkCount`、`blocks[{start,end,links[{url,filename,source,code,icon}]}]`；代码块、转义块、注释中的示例不会识别，`javascript:` / `data:` 等不安全 URL 被过滤 |
| `render_download_links` | 输入 `html`，复用 `DownloadLinksRenderer#render` 按插件设置（下载源图标、深浅色选择器）渲染卡片，返回 `rendered`（完整 HTML）、`changed`、`cardCount`、`styleInjected`（样式块是否注入）。无 `download-links` 块时原样返回 |
| `get_download_links_setting` | 读取 `basic` 分组设置：`lightModeSelector`、`darkModeSelector`、`downloadSourceList[{name,icon}]`、`slots` |

## 约定

- 输入 `html` 最大 100,000 字符，超出 → `INVALID_ARGUMENT`。
- `render_download_links` 仅渲染传入 HTML 中已有的块，不执行 `renderContent` 的 raw 补齐逻辑；不写入文章数据。
- 设置缺失时使用 `new DownloadSetting()` 兜底；`render` 行为与文章渲染处理器完全一致，包含安全 URL 过滤与样式去重。
- 错误码：参数非法 → `INVALID_ARGUMENT`，资源不存在 → `NOT_FOUND`，冲突 → `CONFLICT`，授权/权限失败 → `FORBIDDEN`，超时 → `TOOL_TIMEOUT`（内部 4.5 秒超时），其余异常 → `INTERNAL` 且不泄漏异常正文；权限由 MCP Server 统一控制。

## 验证

```bash
./gradlew test --tests 'site.muyin.downloadlinks.*' -x processResources -x processUiResources
```
