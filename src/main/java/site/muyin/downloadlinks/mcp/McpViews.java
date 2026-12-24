package site.muyin.downloadlinks.mcp;

import site.muyin.downloadlinks.setting.DownloadSetting;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** MCP 输出的视图构造。 */
final class McpViews {
    private McpViews() {}

    static Map<String, Object> parsed(List<Map<String, Object>> blocks) {
        int count = blocks.size();
        int links = blocks.stream().mapToInt(block -> ((List<?>) block.get("links")).size()).sum();
        return values("blockCount", count, "linkCount", links, "blocks", blocks);
    }

    static Map<String, Object> rendered(String input, String rendered, int cardCount, boolean styleInjected) {
        var output = new LinkedHashMap<String, Object>();
        output.put("rendered", rendered);
        output.put("changed", !rendered.equals(input));
        output.put("cardCount", cardCount);
        output.put("styleInjected", styleInjected);
        return output;
    }

    static Map<String, Object> setting(DownloadSetting setting) {
        List<Map<String, Object>> sources = new ArrayList<>();
        if (setting.getDownloadSourceList() != null) {
            for (DownloadSetting.DownloadSource source : setting.getDownloadSourceList()) {
                if (source == null) continue;
                sources.add(values("name", source.getName() == null ? "" : source.getName(),
                        "icon", source.getIcon() == null ? "" : source.getIcon()));
            }
        }
        return values("lightModeSelector", setting.getLightModeSelector() == null ? "" : setting.getLightModeSelector(),
                "darkModeSelector", setting.getDarkModeSelector() == null ? "" : setting.getDarkModeSelector(),
                "downloadSourceList", sources,
                "slots", setting.getSlots() == null ? Map.of() : setting.getSlots());
    }

    static Map<String, Object> values(Object... pairs) {
        var map = new LinkedHashMap<String, Object>();
        for (int i = 0; i < pairs.length; i += 2) {
            if (pairs[i + 1] != null) map.put((String) pairs[i], pairs[i + 1]);
        }
        return map;
    }
}
