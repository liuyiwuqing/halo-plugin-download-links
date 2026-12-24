package site.muyin.downloadlinks.handle;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.DeserializationFeature;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import run.halo.app.plugin.ReactiveSettingFetcher;
import site.muyin.downloadlinks.setting.DownloadSetting;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 下载链接渲染器
 *
 * @author <a href="https://lywq.muyin.site">lywq</a>
 * @since 2024/12/11 11:30
 **/
@Component
@RequiredArgsConstructor
public class DownloadLinksRenderer {

    private static final String STYLE_ID = "tools-download-links-style";
    private static final String STYLE_MARKER = "<!-- " + STYLE_ID + " -->";
    private static final String BUILTIN_ATTACHMENT_SOURCE = "附件";
    private static final String BUILTIN_ATTACHMENT_ICON = "/plugins/download-links/assets/static/icon/attachment.svg";

    private final DownloadLinksParser parser = new DownloadLinksParser();
    private final ObjectMapper objectMapper;
    private final ReactiveSettingFetcher settingFetcher;

    public Mono<String> render(String html) {
        if (isBlank(html)) {
            return Mono.just(html == null ? "" : html);
        }
        var blocks = parser.blocks(html);
        if (blocks.isEmpty()) {
            return Mono.just(html);
        }
        boolean needsStyle = !parser.hasStyle(html, STYLE_ID);
        return settingFetcher.fetch(DownloadSetting.GROUP, DownloadSetting.class)
                .defaultIfEmpty(new DownloadSetting())
                .map(downloadSetting -> {
                    Map<String, String> sourceIconMap = buildSourceIconMap(downloadSetting);
                    StringBuilder result = new StringBuilder();
                    boolean styleInjected = !needsStyle;
                    int cursor = 0;
                    for (var block : blocks) {
                        result.append(html, cursor, block.start());
                        var links = validLinks(block.element());
                        if (!styleInjected && !links.isEmpty()) {
                            result.append(buildStyleBlock(downloadSetting)).append("\n");
                            styleInjected = true;
                        }
                        result.append(buildHtml(links, sourceIconMap));
                        cursor = block.end();
                    }
                    return result.append(html, cursor, html.length()).toString();
                });
    }

    public Mono<String> renderContent(String raw, String content) {
        var rawBlocks = parser.blocks(raw);
        if (rawBlocks.isEmpty()) {
            return render(content);
        }
        return render(content).flatMap(renderedContent -> {
            Map<String, Integer> remaining = new java.util.HashMap<>();
            for (var block : parser.activeDocument(renderedContent)
                    .select(".tools-download-links[data-download-links-signature]")) {
                remaining.merge(block.attr("data-download-links-signature"), 1, Integer::sum);
            }
            StringBuilder missing = new StringBuilder();
            for (var block : rawBlocks) {
                var links = validLinks(block.element());
                if (links.isEmpty()) continue;
                String signature = signature(links);
                int count = remaining.getOrDefault(signature, 0);
                if (count > 0) {
                    remaining.put(signature, count - 1);
                } else {
                    missing.append(raw, block.start(), block.end()).append("\n");
                }
            }
            // When the upstream editor removes a tag, its original rendered position is unavailable.
            return missing.isEmpty() ? Mono.just(renderedContent)
                    : render(appendHtml(renderedContent, missing.toString()));
        });
    }

    private List<Map<String, Object>> validLinks(org.jsoup.nodes.Element block) {
        return parseLinks(block).stream().filter(link -> safeUrl(str(link.get("url"))) != null).toList();
    }

    /** 供 MCP 预览：返回各 download-links 块的原始位置、属性与正文可用的链接（已过滤不安全 URL）。 */
    public List<Map<String, Object>> previewBlocks(String html) {
        List<Map<String, Object>> blocks = new java.util.ArrayList<>();
        for (var block : parser.blocks(html)) {
            List<Map<String, Object>> links = new java.util.ArrayList<>();
            for (Map<String, Object> link : validLinks(block.element())) {
                Map<String, Object> item = new java.util.LinkedHashMap<>();
                for (String name : List.of("url", "filename", "source", "code", "icon")) {
                    item.put(name, str(link.get(name)));
                }
                links.add(item);
            }
            Map<String, Object> preview = new java.util.LinkedHashMap<>();
            preview.put("start", block.start());
            preview.put("end", block.end());
            preview.put("links", links);
            blocks.add(preview);
        }
        return blocks;
    }

    private String signature(List<Map<String, Object>> links) {
        StringBuilder value = new StringBuilder();
        for (Map<String, Object> link : links) {
            String url = safeUrl(str(link.get("url")));
            for (String field : List.of(url, blankToDefault(str(link.get("filename")), url),
                    str(link.get("source")), str(link.get("code")), str(link.get("icon")))) {
                value.append(field.length()).append(':').append(field);
            }
        }
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by the Java runtime", e);
        }
    }

    private String appendHtml(String content, String htmlToAppend) {
        if (content == null || content.isEmpty()) {
            return htmlToAppend;
        }
        return content + "\n" + htmlToAppend;
    }

    private List<Map<String, Object>> parseLinks(org.jsoup.nodes.Element block) {
        if (block != null && block.hasAttr("data-links")) {
            try {
                var data = objectMapper.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                        .readTree(block.attr("data-links"));
                if (data != null && data.isArray()) {
                    List<Map<String, Object>> links = new java.util.ArrayList<>();
                    for (var item : data) {
                        if (!item.isObject()) {
                            continue;
                        }
                        Map<String, Object> link = new java.util.HashMap<>();
                        for (String name : List.of("url", "filename", "source", "code", "icon")) {
                            var value = item.get(name);
                            link.put(name, value != null && value.isTextual() ? value.textValue() : "");
                        }
                        links.add(link);
                    }
                    return links;
                }
            } catch (JsonProcessingException ignored) {
                // Older/external editors may keep a usable child-tag representation alongside bad JSON.
            }
        }
        return parseDownloadLinkChildren(block);
    }

    private List<Map<String, Object>> parseDownloadLinkChildren(org.jsoup.nodes.Element block) {
        List<Map<String, Object>> links = new java.util.ArrayList<>();
        for (var element : block.select("download-link")) {
            if (element.closest("download-links") != block) continue;
            Map<String, Object> link = new java.util.HashMap<>();
            for (String attribute : List.of("url", "filename", "source", "code", "icon")) {
                link.put(attribute, element.attr(attribute));
            }
            links.add(link);
        }
        return links;
    }

    private Map<String, String> buildSourceIconMap(DownloadSetting downloadSetting) {
        List<DownloadSetting.DownloadSource> sourceList = downloadSetting.getDownloadSourceList();
        Map<String, String> map = new java.util.HashMap<>();
        if (sourceList != null) {
            for (DownloadSetting.DownloadSource source : sourceList) {
                if (isNotBlank(source.getName())
                        && isNotBlank(source.getIcon())
                        && !BUILTIN_ATTACHMENT_SOURCE.equals(source.getName())) {
                    map.put(source.getName(), source.getIcon());
                }
            }
        }
        map.put(BUILTIN_ATTACHMENT_SOURCE, BUILTIN_ATTACHMENT_ICON);
        return map;
    }

    private String buildStyleBlock(DownloadSetting downloadSetting) {
        String lightModeSelector = downloadSetting.getLightModeSelector();
        String darkModeSelector = downloadSetting.getDarkModeSelector();

        return """
                    <style id="%s">%s
                    .tools-download-links, .tools-download-links * { box-sizing: border-box; }
                    .tools-download-links a { margin: 0; padding: 0; font: inherit; background: none; border: 0; color: inherit; text-decoration: none; }
                
                    .tools-download-links { border: 1px solid var(--tools-dl-border) !important; border-radius: 10px !important; background: var(--tools-dl-bg) !important; overflow: hidden !important; margin: 12px 0 !important; }
                    .tools-download-links .tools-download-links__header { display: flex !important; align-items: center !important; gap: 6px !important; padding: 10px 12px !important; background: var(--tools-dl-header-bg) !important; border-bottom: 1px solid var(--tools-dl-border) !important; font-weight: 600 !important; color: var(--tools-dl-header-color) !important; font-size: 13px !important; }
                    .tools-download-links .tools-download-links__list { margin: 0 !important; padding: 10px 12px !important; }
                    .tools-download-links .tools-download-links__item { display: flex !important; align-items: center !important; justify-content: space-between !important; gap: 12px !important; padding: 12px 14px !important; border: 1px solid var(--tools-dl-border) !important; border-radius: 10px !important; margin: 10px 0 !important; background: var(--tools-dl-item-bg) !important; }
                    .tools-download-links .tools-download-links__left { display: flex !important; align-items: center !important; gap: 10px !important; min-width: 0 !important; flex: 1 !important; }
                    .tools-download-links .tools-download-links__icon { width: 40px !important; height: 40px !important; border-radius: 10px !important; background-color: var(--tools-dl-icon-bg) !important; flex-shrink: 0 !important; background-size: contain !important; background-position: center !important; background-repeat: no-repeat !important; display: block !important; }
                    .tools-download-links .tools-download-links__info { display: grid !important; gap: 4px !important; min-width: 0 !important; flex: 1 !important; }
                    .tools-download-links .tools-download-links__title { font-weight: 600 !important; white-space: nowrap !important; overflow: hidden !important; text-overflow: ellipsis !important; font-size: 14px !important; }
                    .tools-download-links .tools-download-links__title-link { color: var(--tools-dl-title-link) !important; cursor: pointer !important; }
                    .tools-download-links .tools-download-links__title-link:hover { color: var(--tools-dl-title-link-hover) !important; text-decoration: underline !important; }
                    .tools-download-links .tools-download-links__meta { color: var(--tools-dl-meta) !important; font-size: 12px !important; }
                    .tools-download-links a.tools-download-links__btn { margin-left: auto !important; display: inline-flex !important; align-items: center !important; justify-content: center !important; width: 36px !important; height: 36px !important; border-radius: 9999px !important; background: var(--tools-dl-btn-bg) !important; border: 1px solid var(--tools-dl-btn-border) !important; color: #ffffff !important; flex-shrink: 0 !important; transition: background .2s ease, border-color .2s ease !important; cursor: pointer !important; padding: 0 !important; font: inherit !important; }
                    .tools-download-links a.tools-download-links__btn:hover { background: var(--tools-dl-btn-bg-hover) !important; border-color: var(--tools-dl-btn-border-hover) !important; }
                    .tools-download-links a.tools-download-links__btn svg { width: 22px !important; height: 22px !important; }
                
                    :root {
                        --tools-dl-border: #edf2f7;
                        --tools-dl-bg: #fafcff;
                        --tools-dl-header-bg: #f7fbff;
                        --tools-dl-header-color: #0f172a;
                        --tools-dl-item-bg: #ffffff;
                        --tools-dl-icon-bg: #eef2f7;
                        --tools-dl-title-link: #1d4ed8;
                        --tools-dl-title-link-hover: #1e40af;
                        --tools-dl-meta: #6b7280;
                        --tools-dl-btn-bg: #60a5fa;
                        --tools-dl-btn-border: #93c5fd;
                        --tools-dl-btn-bg-hover: #3b82f6;
                        --tools-dl-btn-border-hover: #60a5fa;
                    }
                
                    %s {
                        --tools-dl-border: #edf2f7;
                        --tools-dl-bg: #fafcff;
                        --tools-dl-header-bg: #f7fbff;
                        --tools-dl-header-color: #0f172a;
                        --tools-dl-item-bg: #ffffff;
                        --tools-dl-icon-bg: #eef2f7;
                        --tools-dl-title-link: #1d4ed8;
                        --tools-dl-title-link-hover: #1e40af;
                        --tools-dl-meta: #6b7280;
                        --tools-dl-btn-bg: #60a5fa;
                        --tools-dl-btn-border: #93c5fd;
                        --tools-dl-btn-bg-hover: #3b82f6;
                        --tools-dl-btn-border-hover: #60a5fa;
                    }
                    %s {
                        --tools-dl-border: #374151;
                        --tools-dl-bg: #1f2937;
                        --tools-dl-header-bg: #374151;
                        --tools-dl-header-color: #f9fafb;
                        --tools-dl-item-bg: #374151;
                        --tools-dl-icon-bg: #4b5563;
                        --tools-dl-title-link: #60a5fa;
                        --tools-dl-title-link-hover: #93c5fd;
                        --tools-dl-meta: #9ca3af;
                        --tools-dl-btn-bg: #3b82f6;
                        --tools-dl-btn-border: #60a5fa;
                        --tools-dl-btn-bg-hover: #2563eb;
                        --tools-dl-btn-border-hover: #3b82f6;
                    }
                    </style>
                """.formatted(STYLE_ID, STYLE_MARKER, lightModeSelector, darkModeSelector).stripLeading();
    }

    private String buildHtml(List<Map<String, Object>> links, Map<String, String> sourceIconMap) {
        if (links.isEmpty()) {
            return "";
        }

        String containerId = "tools-download-links--" + UUID.randomUUID().toString().replace("-", "");
        StringBuilder items = new StringBuilder();
        StringBuilder iconCssRules = new StringBuilder();
        int index = 0;
        for (Map<String, Object> link : links) {
            String source = str(link.get("source"));
            String icon = blankToDefault(str(link.get("icon")), sourceIconMap.getOrDefault(source, ""));
            String iconClass = "tools-download-links__icon--" + index;
            items.append(buildLinkItem(link, iconClass));

            if (isNotBlank(icon)) {
                String cssUrl = escapeCssUrl(icon);
                iconCssRules.append("#").append(containerId).append(" .").append(iconClass)
                        .append("{background-image:url('")
                        .append(cssUrl)
                        .append("') !important;}");
            }
            index++;
        }

        String iconStyleBlock = !iconCssRules.isEmpty()
                ? "<style>" + iconCssRules + "</style>\n"
                : "";

        return """
                <div id="%s" class="tools-download-links" data-download-links-signature="%s">
                    <div class="tools-download-links__header">下载地址</div>
                    %s
                    <div class="tools-download-links__list" role="list">
                        %s
                    </div>
                </div>
                """.formatted(containerId, signature(links), iconStyleBlock, items.toString());
    }

    private String buildLinkItem(Map<String, Object> link, String iconClass) {
        String url = safeUrl(str(link.get("url")));
        String filename = str(link.get("filename"));
        String source = str(link.get("source"));
        String code = str(link.get("code"));

        String escapedSource = escapeHtml(source);
        String displayName = escapeHtml(blankToDefault(filename, url));
        String ariaLabel = escapeHtml("下载 " + blankToDefault(filename, url));

        String escapedUrl = escapeHtml(url);

        String codeInfo = isNotBlank(code)
                ? "  ·  提取码: " + escapeHtml(code)
                : "";

        return """
                <div class="tools-download-links__item" role="listitem">
                    <div class="tools-download-links__left">
                        <div class="tools-download-links__icon %s" role="img" aria-label="%s"></div>
                        <div class="tools-download-links__info">
                            <div class="tools-download-links__title">
                                <a class="tools-download-links__title-link" aria-label="%s" href="%s" target="_blank" rel="noopener noreferrer">%s</a>
                            </div>
                            <div class="tools-download-links__meta">
                                %s%s
                            </div>
                        </div>
                    </div>
                    <a class="tools-download-links__btn" aria-label="%s" href="%s" target="_blank" rel="noopener noreferrer">
                        <svg width="22" height="22" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
                            <path d="M12 3v10m0 0 4-4m-4 4-4-4M5 21h14" stroke="#fff" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
                        </svg>
                    </a>
                </div>
                """.formatted(iconClass, escapedSource, ariaLabel, escapedUrl, displayName, escapedSource, codeInfo, ariaLabel, escapedUrl);
    }

    private String safeUrl(String value) {
        if (value == null || value.chars().anyMatch(Character::isISOControl) || value.contains("\\")) {
            return null;
        }
        String url = value.trim();
        if (url.isEmpty() || url.startsWith("//")) {
            return null;
        }
        try {
            URI uri = new URI(url);
            if (uri.isAbsolute()) {
                return ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                        && uri.getHost() != null ? url : null;
            }
            return uri.getRawAuthority() == null && uri.getRawPath() != null && !uri.getRawPath().isEmpty()
                    ? url : null;
        } catch (URISyntaxException e) {
            return null;
        }
    }

    private boolean isBlank(String str) {
        return str == null || str.trim().isEmpty();
    }

    private boolean isNotBlank(String str) {
        return !isBlank(str);
    }

    private String blankToDefault(String str, String defaultValue) {
        return isBlank(str) ? defaultValue : str;
    }

    private String escapeHtml(String str) {
        if (str == null) {
            return "";
        }
        return str.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    private String escapeCssUrl(String str) {
        if (str == null) return "";
        // <style> is HTML raw text: entities are not decoded, and literal </style> must never be emitted.
        StringBuilder escaped = new StringBuilder();
        for (char character : str.toCharArray()) {
            if (character == '<' || character == '>' || Character.isISOControl(character)) {
                escaped.append('\\').append(Integer.toHexString(character == 0 ? 0xfffd : character)).append(' ');
            } else {
                if (character == '\\' || character == '\'' || character == '"') escaped.append('\\');
                escaped.append(character);
            }
        }
        return escaped.toString();
    }

    private String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }
}
