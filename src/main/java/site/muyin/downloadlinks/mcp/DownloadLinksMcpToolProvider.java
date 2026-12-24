package site.muyin.downloadlinks.mcp;

import org.jsoup.Jsoup;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import run.halo.app.plugin.ReactiveSettingFetcher;
import run.halo.mcpserver.api.McpToolDefinition;
import run.halo.mcpserver.api.McpToolProvider;
import site.muyin.downloadlinks.handle.DownloadLinksRenderer;
import site.muyin.downloadlinks.setting.DownloadSetting;

import java.util.LinkedHashMap;
import java.util.Map;

import static site.muyin.downloadlinks.mcp.McpSchemas.fields;
import static site.muyin.downloadlinks.mcp.McpSchemas.object;
import static site.muyin.downloadlinks.mcp.McpSchemas.text;

/** 下载链接插件 MCP 工具：解析/预览 download-links 块、渲染 HTML、查看设置。 */
public final class DownloadLinksMcpToolProvider implements McpToolProvider {
    /** 输入内容上限，避免超大文章经 MCP 传入造成内存与渲染开销。 */
    private static final int MAX_INPUT = 100_000;

    private final McpToolSupport support;
    private final DownloadLinksRenderer renderer;
    private final ReactiveSettingFetcher settingFetcher;

    DownloadLinksMcpToolProvider(McpToolSupport support, DownloadLinksRenderer renderer,
                                 ReactiveSettingFetcher settingFetcher) {
        this.support = support;
        this.renderer = renderer;
        this.settingFetcher = settingFetcher;
    }

    @Override
    public Flux<McpToolDefinition> tools() {
        return Flux.just(
                support.tool("parse_download_links", "解析下载链接块", "Parse active <download-links> blocks from article HTML (Markdown-rendered or raw HTML). Returns block offsets and valid links; unsafe URLs are dropped. Read-only.",
                        true, true, object(fields("html", text(MAX_INPUT)), "html"), parseOutput(),
                        args -> parse((String) args.get("html"))),
                support.tool("render_download_links", "渲染下载链接卡片", "Render <download-links> blocks into download card HTML using the plugin's settings (source icons, dark/light selectors). Returns the full HTML; no side effects.",
                        true, true, object(fields("html", text(MAX_INPUT)), "html"), renderOutput(),
                        args -> render((String) args.get("html"))),
                support.tool("get_download_links_setting", "查看下载链接设置", "Get download-links settings: mode selectors, configured download sources and slot configuration. Read-only.",
                        true, true, object(fields()), settingOutput(),
                        args -> settingFetcher.fetch(DownloadSetting.GROUP, DownloadSetting.class)
                                .defaultIfEmpty(new DownloadSetting())
                                .map(McpViews::setting)));
    }

    private Mono<Map<String, Object>> parse(String html) {
        return Mono.fromSupplier(() -> McpViews.parsed(renderer.previewBlocks(html)));
    }

    private Mono<Map<String, Object>> render(String html) {
        return renderer.render(html)
                .map(rendered -> {
                    var document = Jsoup.parse(rendered);
                    int cards = document.select(".tools-download-links").size();
                    boolean hasStyle = !document.select("#tools-download-links-style").isEmpty();
                    return McpViews.rendered(html, rendered, cards, hasStyle);
                });
    }

    private static Map<String, Object> blockOutput() {
        var linkProperties = new LinkedHashMap<String, Object>();
        linkProperties.put("url", Map.of("type", "string"));
        linkProperties.put("filename", Map.of("type", "string"));
        linkProperties.put("source", Map.of("type", "string"));
        linkProperties.put("code", Map.of("type", "string"));
        linkProperties.put("icon", Map.of("type", "string"));
        var link = McpSchemas.object(linkProperties, "url", "filename", "source", "code", "icon");
        var blockProperties = new LinkedHashMap<String, Object>();
        blockProperties.put("start", Map.of("type", "integer"));
        blockProperties.put("end", Map.of("type", "integer"));
        blockProperties.put("links", Map.of("type", "array", "items", link));
        var block = McpSchemas.object(blockProperties, "start", "end", "links");
        var properties = new LinkedHashMap<String, Object>();
        properties.put("blockCount", Map.of("type", "integer"));
        properties.put("blocks", Map.of("type", "array", "items", block));
        return McpSchemas.object(properties, "blockCount", "blocks");
    }

    private static Map<String, Object> parseOutput() {
        return blockOutput();
    }

    private static Map<String, Object> renderOutput() {
        var properties = new LinkedHashMap<String, Object>();
        properties.put("rendered", Map.of("type", "string"));
        properties.put("changed", Map.of("type", "boolean"));
        properties.put("cardCount", Map.of("type", "integer"));
        properties.put("styleInjected", Map.of("type", "boolean"));
        return McpSchemas.object(properties, "rendered", "changed", "cardCount", "styleInjected");
    }

    private static Map<String, Object> settingOutput() {
        var sourceProperties = new LinkedHashMap<String, Object>();
        sourceProperties.put("name", Map.of("type", "string"));
        sourceProperties.put("icon", Map.of("type", "string"));
        var source = McpSchemas.object(sourceProperties, "name", "icon");
        var properties = new LinkedHashMap<String, Object>();
        properties.put("lightModeSelector", Map.of("type", "string"));
        properties.put("darkModeSelector", Map.of("type", "string"));
        properties.put("downloadSourceList", Map.of("type", "array", "items", source));
        properties.put("slots", Map.of("type", "object", "additionalProperties", true));
        return McpSchemas.object(properties, "lightModeSelector", "darkModeSelector", "downloadSourceList", "slots");
    }
}
