package site.muyin.downloadlinks.mcp;

import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import run.halo.app.plugin.ReactiveSettingFetcher;
import site.muyin.downloadlinks.handle.DownloadLinksRenderer;

/** MCP API 由 mcp-server 插件类加载器提供，Provider 不参与组件扫描。 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(name = "run.halo.mcpserver.api.McpToolProvider")
public class DownloadLinksMcpConfiguration {
    @Bean
    McpToolSupport downloadLinksMcpToolSupport() {
        return new McpToolSupport();
    }

    @Bean
    DownloadLinksMcpToolProvider downloadLinksMcpToolProvider(McpToolSupport support,
                                                              DownloadLinksRenderer renderer,
                                                              ReactiveSettingFetcher settingFetcher) {
        return new DownloadLinksMcpToolProvider(support, renderer, settingFetcher);
    }
}
