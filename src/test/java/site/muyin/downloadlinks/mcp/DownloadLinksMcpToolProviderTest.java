package site.muyin.downloadlinks.mcp;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import reactor.core.publisher.Mono;
import run.halo.app.plugin.ReactiveSettingFetcher;
import run.halo.mcpserver.api.McpToolDefinition;
import run.halo.mcpserver.api.McpToolInvocation;
import run.halo.mcpserver.api.McpToolResult;
import site.muyin.downloadlinks.handle.DownloadLinksRenderer;
import site.muyin.downloadlinks.setting.DownloadSetting;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DownloadLinksMcpToolProviderTest {
    private ReactiveSettingFetcher settingFetcher;
    private Map<String, McpToolDefinition> tools;

    @BeforeEach
    void setUp() {
        settingFetcher = Mockito.mock(ReactiveSettingFetcher.class);
        Mockito.when(settingFetcher.fetch(ArgumentMatchers.eq(DownloadSetting.GROUP),
                        ArgumentMatchers.eq(DownloadSetting.class)))
                .thenReturn(Mono.just(new DownloadSetting()
                        .setLightModeSelector("[data-theme=light]")
                        .setDarkModeSelector("[data-theme=dark]")
                        .setDownloadSourceList(List.of(new DownloadSetting.DownloadSource()
                                .setName("百度网盘")
                                .setIcon("/plugins/download-links/assets/static/icon/baidu.png")))));
        var renderer = new DownloadLinksRenderer(new ObjectMapper(), settingFetcher);
        var provider = new DownloadLinksMcpToolProvider(new McpToolSupport(), renderer, settingFetcher);
        tools = provider.tools().collectList().block().stream()
                .collect(Collectors.toMap(McpToolDefinition::name, tool -> tool));
    }

    private McpToolResult invoke(String name, Map<String, Object> args) {
        return tools.get(name).handler().execute(new McpToolInvocation(name, args)).block();
    }

    private static void assertError(McpToolResult result, String code) {
        assertTrue(result.error());
        assertEquals(code, ((Map<?, ?>) result.structuredContent().get("error")).get("code"));
    }

    @Test
    void registersThreeReadOnlyTools() {
        assertEquals(Set.of("parse_download_links", "render_download_links", "get_download_links_setting"), tools.keySet());
        for (var tool : tools.values()) {
            assertTrue(tool.annotations().readOnlyHint(), tool.name());
        }
    }

    @Test
    void parseReturnsBlocksAndValidLinks() {
        String html = """
                <p>说明</p><download-links>
                  <download-link source="百度网盘" filename="示例文件.zip" url="https://example.com/file.zip" code="abcd"></download-link>
                  <download-link source="坏链接" filename="无效" url="javascript:alert(1)"></download-link>
                </download-links>
                """;
        var result = invoke("parse_download_links", Map.of("html", html));
        assertFalse(result.error());
        var content = result.structuredContent();
        assertEquals(1, ((Number) content.get("blockCount")).intValue());
        assertEquals(1, ((Number) content.get("linkCount")).intValue());
        var block = (Map<?, ?>) ((List<?>) content.get("blocks")).getFirst();
        assertTrue(((Number) block.get("start")).intValue() < ((Number) block.get("end")).intValue());
        var link = (Map<?, ?>) ((List<?>) block.get("links")).getFirst();
        assertEquals("https://example.com/file.zip", link.get("url"));
        assertEquals("示例文件.zip", link.get("filename"));
        assertEquals("百度网盘", link.get("source"));
        assertEquals("abcd", link.get("code"));
    }

    @Test
    void parseSkipsExamplesInCodeFencesAndEscapedBlocks() {
        String html = "<pre><code>&lt;download-links&gt;&lt;download-link url='/x.zip'&gt;&lt;/download-link&gt;&lt;/download-links&gt;</code></pre>\n"
                + "```html\n<download-links><download-link url='/y.zip'></download-link></download-links>\n```";
        var result = invoke("parse_download_links", Map.of("html", html));
        assertFalse(result.error());
        assertEquals(0, ((Number) result.structuredContent().get("blockCount")).intValue());
    }

    @Test
    void renderReplacesBlocksAndInjectsStyleOnce() {
        String html = "<p>前言</p><download-links><download-link source=\"百度网盘\" filename=\"a.zip\" url=\"https://example.com/a.zip\"></download-link></download-links>";
        var result = invoke("render_download_links", Map.of("html", html));
        assertFalse(result.error());
        var content = result.structuredContent();
        String rendered = (String) content.get("rendered");
        assertTrue(rendered.contains("class=\"tools-download-links\""));
        assertTrue(rendered.contains("a.zip"));
        assertTrue(rendered.contains("baidu.png"));
        assertFalse(rendered.contains("<download-links"));
        assertEquals(1, ((Number) content.get("cardCount")).intValue());
        assertTrue((Boolean) content.get("styleInjected"));
        assertTrue((Boolean) content.get("changed"));
    }

    @Test
    void renderKeepsHtmlWhenNoBlocks() {
        var result = invoke("render_download_links", Map.of("html", "<p>纯文本</p>"));
        assertFalse(result.error());
        assertEquals("<p>纯文本</p>", result.structuredContent().get("rendered"));
        assertFalse((Boolean) result.structuredContent().get("changed"));
        assertEquals(0, ((Number) result.structuredContent().get("cardCount")).intValue());
    }

    @Test
    void settingReturnsSelectorsAndSources() {
        var result = invoke("get_download_links_setting", Map.of());
        assertFalse(result.error());
        var content = result.structuredContent();
        assertEquals("[data-theme=light]", content.get("lightModeSelector"));
        assertEquals("[data-theme=dark]", content.get("darkModeSelector"));
        var source = (Map<?, ?>) ((List<?>) content.get("downloadSourceList")).getFirst();
        assertEquals("百度网盘", source.get("name"));
        assertEquals("/plugins/download-links/assets/static/icon/baidu.png", source.get("icon"));
    }

    @Test
    void validatesInputArguments() {
        assertError(invoke("parse_download_links", Map.of()), "INVALID_ARGUMENT");
        assertError(invoke("render_download_links", Map.of("html", 1)), "INVALID_ARGUMENT");
        assertError(invoke("parse_download_links", Map.of("html", "", "extra", "x")), "INVALID_ARGUMENT");
        assertError(invoke("parse_download_links", Map.of("html", "a".repeat(100_001))), "INVALID_ARGUMENT");
    }

    @Test
    void renderFailureMapsToInternalWithoutLeakingDetails() {
        Mockito.when(settingFetcher.fetch(ArgumentMatchers.eq(DownloadSetting.GROUP),
                        ArgumentMatchers.eq(DownloadSetting.class)))
                .thenReturn(Mono.error(new IllegalStateException("secret-detail")));
        var result = invoke("render_download_links", Map.of("html", "<download-links><download-link url='/a.zip'></download-link></download-links>"));
        assertError(result, "INTERNAL");
        assertFalse(result.structuredContent().get("error").toString().contains("secret-detail"));
    }
}
