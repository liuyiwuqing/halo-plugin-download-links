package site.muyin.downloadlinks.handle;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.jsoup.Jsoup;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import run.halo.app.plugin.ReactiveSettingFetcher;
import site.muyin.downloadlinks.setting.DownloadSetting;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DownloadLinksRendererTest {

    private final DownloadLinksRenderer renderer = new DownloadLinksRenderer(
            new ObjectMapper(),
            new TestSettingFetcher()
    );

    @Test
    void rendersDownloadLinkChildrenForExternalEditors() {
        String html = """
                <article>
                  <download-links>
                    <download-link source="百度网盘" filename="示例文件.zip" url="https://example.com/file.zip" code="abcd"></download-link>
                  </download-links>
                </article>
                """;

        StepVerifier.create(renderer.render(html))
                .assertNext(rendered -> {
                    assertThat(rendered).contains("tools-download-links");
                    assertThat(rendered).contains("示例文件.zip");
                    assertThat(rendered).contains("百度网盘");
                    assertThat(rendered).contains("提取码: abcd");
                    assertThat(rendered).contains("https://example.com/file.zip");
                    assertThat(rendered).doesNotContain("<download-link");
                })
                .verifyComplete();
    }

    @Test
    void rendersDownloadLinksWhenMarkdownWrapsChildrenInParagraphs() {
        String html = """
                <p><download-links></p>
                <p><download-link
                    source="百度网盘"
                    filename="示例文件.zip"
                    url="https://example.com/file.zip"
                    code="abcd"
                  ></download-link><br>
                  <download-link
                    source="夸克网盘"
                    filename="备用下载地址"
                    url="https://example.com/backup.zip"
                  ></download-link></p>
                <p></download-links></p>
                """;

        StepVerifier.create(renderer.render(html))
                .assertNext(rendered -> {
                    assertThat(rendered).contains("tools-download-links");
                    assertThat(rendered).contains("示例文件.zip");
                    assertThat(rendered).contains("备用下载地址");
                    assertThat(rendered).contains("https://example.com/file.zip");
                    assertThat(rendered).contains("https://example.com/backup.zip");
                    assertThat(rendered).doesNotContain("<download-links");
                    assertThat(rendered).doesNotContain("<download-link");
                })
                .verifyComplete();
    }

    @Test
    void rendersDownloadLinksEscapedByMarkdownRenderer() {
        String html = """
                <p>&lt;download-links&gt;
                  &lt;download-link
                    source=&quot;百度网盘&quot;
                    filename=&quot;示例文件.zip&quot;
                    url=&quot;https://example.com/file.zip&quot;
                    code=&quot;abcd&quot;
                  &gt;&lt;/download-link&gt;
                &lt;/download-links&gt;</p>
                """;

        StepVerifier.create(renderer.render(html))
                .assertNext(rendered -> {
                    assertThat(rendered).contains("tools-download-links");
                    assertThat(rendered).contains("示例文件.zip");
                    assertThat(rendered).contains("https://example.com/file.zip");
                    assertThat(rendered).doesNotContain("&lt;download-links");
                    assertThat(rendered).doesNotContain("&lt;download-link");
                })
                .verifyComplete();
    }

    @Test
    void restoresDownloadLinksFromRawWhenMarkdownDropsCustomTags() {
        String content = """
                <p>11</p>

                  
                  
                """;
        String raw = """
                11

                <download-links>
                  <download-link
                    source="百度网盘"
                    filename="示例文件.zip"
                    url="https://example.com/file.zip"
                    code="abcd"
                  ></download-link>
                  <download-link
                    source="夸克网盘"
                    filename="备用下载地址"
                    url="https://example.com/backup.zip"
                  ></download-link>
                </download-links>
                """;

        StepVerifier.create(renderer.renderContent(raw, content))
                .assertNext(rendered -> {
                    assertThat(rendered).contains("<p>11</p>");
                    assertThat(rendered).contains("tools-download-links");
                    assertThat(rendered).contains("示例文件.zip");
                    assertThat(rendered).contains("备用下载地址");
                    assertThat(rendered).contains("https://example.com/file.zip");
                    assertThat(rendered).contains("https://example.com/backup.zip");
                })
                .verifyComplete();
    }

    @Test
    void keepsRenderingDataLinksFromDefaultEditor() {
        String html = """
                <download-links data-links="[{&quot;source&quot;:&quot;百度网盘&quot;,&quot;filename&quot;:&quot;默认编辑器.zip&quot;,&quot;url&quot;:&quot;https://example.com/default.zip&quot;,&quot;code&quot;:&quot;efgh&quot;}]"></download-links>
                """;

        StepVerifier.create(renderer.render(html))
                .assertNext(rendered -> {
                    assertThat(rendered).contains("tools-download-links");
                    assertThat(rendered).contains("默认编辑器.zip");
                    assertThat(rendered).contains("提取码: efgh");
                    assertThat(rendered).contains("https://example.com/default.zip");
                })
                .verifyComplete();
    }

    @Test
    void rendersIconStoredByDefaultEditorEvenWhenSourceIsNotInSettings() {
        String html = """
                <download-links data-links="[{&quot;source&quot;:&quot;附件&quot;,&quot;filename&quot;:&quot;附件.zip&quot;,&quot;url&quot;:&quot;https://example.com/attachment.zip&quot;,&quot;icon&quot;:&quot;/plugins/download-links/assets/static/icon/attachment.svg&quot;}]"></download-links>
                """;

        StepVerifier.create(renderer.render(html))
                .assertNext(rendered -> {
                    assertThat(rendered).contains("tools-download-links");
                    assertThat(rendered).contains("附件.zip");
                    assertThat(rendered).contains("background-image:url('/plugins/download-links/assets/static/icon/attachment.svg')");
                })
                .verifyComplete();
    }

    @Test
    void rendersBuiltinAttachmentIconWhenLinkHasNoIcon() {
        String html = """
                <download-links>
                  <download-link source="附件" filename="附件.zip" url="https://example.com/attachment.zip"></download-link>
                </download-links>
                """;

        StepVerifier.create(renderer.render(html))
                .assertNext(rendered -> assertThat(rendered)
                        .contains("background-image:url('/plugins/download-links/assets/static/icon/attachment.svg')")
                )
                .verifyComplete();
    }

    @Test
    void ignoresAttachmentIconFromSettings() {
        DownloadLinksRenderer renderer = new DownloadLinksRenderer(
                new ObjectMapper(),
                new TestSettingFetcher(List.of(
                        new DownloadSetting.DownloadSource()
                                .setName("附件")
                                .setIcon("/user-changed.svg")
                ))
        );
        String html = """
                <download-links>
                  <download-link source="附件" filename="附件.zip" url="https://example.com/attachment.zip"></download-link>
                </download-links>
                """;

        StepVerifier.create(renderer.render(html))
                .assertNext(rendered -> assertThat(rendered)
                        .contains("background-image:url('/plugins/download-links/assets/static/icon/attachment.svg')")
                        .doesNotContain("/user-changed.svg")
                )
                .verifyComplete();
    }

    @Test
    void skipsDownloadLinkChildrenWithoutUrl() {
        String html = """
                <download-links>
                  <download-link source="百度网盘" filename="缺少链接"></download-link>
                </download-links>
                """;

        StepVerifier.create(renderer.render(html))
                .assertNext(rendered -> {
                    assertThat(rendered).doesNotContain("tools-download-links__item");
                    assertThat(rendered).doesNotContain("缺少链接");
                })
                .verifyComplete();
    }

    @Test
    void rendersNativeLinksWithSafelyEncodedAttributes() {
        String html = """
                <download-links data-links="[{&quot;url&quot;:&quot;https://example.com/file?a=1&amp;b=2&quot;,&quot;filename&quot;:&quot;文件.zip&quot;}]"></download-links>
                """;

        StepVerifier.create(renderer.render(html))
                .assertNext(rendered -> {
                    var document = Jsoup.parse(rendered);
                    assertThat(document.select("a[href]")).hasSize(2);
                    assertThat(document.selectFirst("a").attr("href"))
                            .isEqualTo("https://example.com/file?a=1&b=2");
                    assertThat(document.selectFirst("a").attr("target")).isEqualTo("_blank");
                    assertThat(document.selectFirst("a").attr("rel")).isEqualTo("noopener noreferrer");
                    assertThat(document.select("[onclick]")).isEmpty();
                }).verifyComplete();
    }

    @Test
    void filtersUnsafeUrlsInBothInputFormats() throws Exception {
        for (String url : List.of("javascript:alert(1)", "data:text/html,test", "//example.com/file",
                "/\\example.com/file", "https://example.com/\" onclick=\"bad", "java\nscript:alert(1)",
                "https:///file.zip", "#", "?", "")) {
            String json = new ObjectMapper().writeValueAsString(List.of(Map.of("url", url)));
            String jsonBlock = new org.jsoup.nodes.Element("download-links").attr("data-links", json).outerHtml();
            String child = new org.jsoup.nodes.Element("download-link").attr("url", url).outerHtml();
            for (String html : List.of(jsonBlock, "<download-links>" + child + "</download-links>")) {
                StepVerifier.create(renderer.render(html))
                        .assertNext(rendered -> assertThat(Jsoup.parse(rendered).select("a[href], [onclick]"))
                                .as("unsafe URL %s", url).isEmpty()).verifyComplete();
            }
        }
        for (String url : List.of("https://example.com/a%20b.zip?a=1&b=2", "http://example.com/file",
                "/attachments/file.zip", "./files/a.zip", "../files/a.zip", "files/a.zip")) {
            String child = new org.jsoup.nodes.Element("download-link").attr("url", url).outerHtml();
            StepVerifier.create(renderer.render("<download-links>" + child + "</download-links>"))
                    .assertNext(rendered -> assertThat(Jsoup.parse(rendered).selectFirst("a").attr("href"))
                            .isEqualTo(url)).verifyComplete();
        }
    }

    @Test
    void normalizesJsonItemsWithoutLosingValidSiblings() {
        String json = """
                [null, 1, [], "bad", {"url":123}, {"url":"javascript:bad"},
                 {"url":"/first.zip","filename":{"bad":true}}, {"url":"/second.zip","filename":"第二份"}]
                """;
        String html = new org.jsoup.nodes.Element("download-links").attr("data-links", json).outerHtml();
        StepVerifier.create(renderer.render(html)).assertNext(rendered -> {
            var links = Jsoup.parse(rendered).select(".tools-download-links__title-link");
            assertThat(links.eachAttr("href")).containsExactly("/first.zip", "/second.zip");
            assertThat(links.eachText()).containsExactly("/first.zip", "第二份");
        }).verifyComplete();
        for (String invalidJson : List.of("null", "{}", "not-json", "[] trailing", "[] {}")) {
            String block = new org.jsoup.nodes.Element("download-links").attr("data-links", invalidJson)
                    .html("<download-link url='/fallback.zip'></download-link>").outerHtml();
            StepVerifier.create(renderer.render(block)).assertNext(rendered ->
                    assertThat(Jsoup.parse(rendered).select(".tools-download-links__title-link").eachAttr("href"))
                            .containsExactly("/fallback.zip")).verifyComplete();
        }
        StepVerifier.create(renderer.render("<download-links data-links=\"[]\"><download-link url='/old.zip'></download-link></download-links>"))
                .assertNext(rendered -> assertThat(Jsoup.parse(rendered).select("a")).isEmpty()).verifyComplete();
    }

    @Test
    void preservesCodeExamplesAndOnlyReplacesActiveBlocks() {
        String block = "<download-links><download-link url='/active.zip'></download-link></download-links>";
        String escaped = block.replace("<", "&lt;").replace(">", "&gt;");
        String examples = "<pre><code>" + escaped + "</code></pre>\n"
                + "<code>" + block + "</code>\n<script>" + block + "</script>\n"
                + "<style>" + block + "</style>\n<textarea>" + escaped + "</textarea>\n"
                + "<!-- " + block + " -->\n"
                + "```html\n" + block + "\n```\n"
                + "~~~\n" + escaped + "\n~~~\n"
                + "inline `" + block + "` and ``" + escaped + "``\n";
        StepVerifier.create(renderer.render(examples + "<p  class='untouched'>保持&nbsp;格式</p>" + block))
                .assertNext(rendered -> {
                    assertThat(rendered).startsWith(examples + "<p  class='untouched'>保持&nbsp;格式</p>");
                    assertThat(Jsoup.parse(rendered).select(".tools-download-links__title-link").eachAttr("href"))
                            .containsExactly("/active.zip");
                }).verifyComplete();
        StepVerifier.create(renderer.renderContent(examples, "<p>示例文本</p>"))
                .expectNext("<p>示例文本</p>").verifyComplete();
    }

    @Test
    void restoresOnlyMissingOccurrencesAndDoesNotDuplicateOnRepeatedRendering() {
        String first = "<download-links><download-link url='/first.zip'></download-link></download-links>";
        String second = "<download-links><download-link url='/second.zip'></download-link></download-links>";
        String raw = first + "\n正文\n" + second + "\n" + first;
        String content = "<p>tools-download-links 是示例类名</p>" + first;
        StepVerifier.create(renderer.renderContent(raw, content).flatMap(rendered -> renderer.renderContent(raw, rendered)))
                .assertNext(rendered -> {
                    var document = Jsoup.parse(rendered);
                    assertThat(document.select(".tools-download-links__title-link").eachAttr("href"))
                            .containsExactly("/first.zip", "/second.zip", "/first.zip");
                    assertThat(document.select("style#tools-download-links-style")).hasSize(1);
                    assertThat(rendered).startsWith("<p>tools-download-links 是示例类名</p>");
                }).verifyComplete();
        StepVerifier.create(renderer.renderContent(first, "<p>tools-download-links</p>"))
                .assertNext(rendered -> assertThat(Jsoup.parse(rendered)
                        .select(".tools-download-links__title-link").eachAttr("href"))
                        .containsExactly("/first.zip")).verifyComplete();
    }

    @Test
    void preservesIconQueryParametersWithoutAllowingStyleBreakout() throws Exception {
        String html = new org.jsoup.nodes.Element("download-links").attr("data-links",
                new ObjectMapper().writeValueAsString(List.of(
                        Map.of("url", "/a.zip", "icon", "https://example.com/icon?a=1&b=2"),
                        Map.of("url", "/b.zip", "icon", "</style><img src=x onerror=bad>\n'")))).outerHtml();
        StepVerifier.create(renderer.render(html)).assertNext(rendered -> {
            var document = Jsoup.parse(rendered);
            assertThat(document.select("img, [onerror]")).isEmpty();
            assertThat(document.select(".tools-download-links > style").getFirst().data())
                    .contains("https://example.com/icon?a=1&b=2")
                    .doesNotContain("&amp;").doesNotContain("</style>");
        }).verifyComplete();
    }

    @Test
    void preservesIndentedAndQuotedMarkdownCodeWithoutHidingHtmlChildren() {
        String block = "<download-links><download-link url='/example.zip'></download-link></download-links>";
        for (String raw : List.of("    " + block + "\n", "> ~~~html\n> " + block + "\n> ~~~\n",
                "~~~html\n<pre>\n" + block + "\n~~~\n")) {
            StepVerifier.create(renderer.renderContent(raw, "<pre><code>示例</code></pre>"))
                    .expectNext("<pre><code>示例</code></pre>").verifyComplete();
        }
        String html = "<section>\n    <download-links>\n        <download-link url='/actual.zip' filename='`file`.zip'></download-link>\n    </download-links>\n</section>";
        StepVerifier.create(renderer.render(html)).assertNext(rendered -> {
            assertThat(Jsoup.parse(rendered).select(".tools-download-links__title-link").eachText())
                    .containsExactly("`file`.zip");
            assertThat(rendered).startsWith("<section>\n    ").endsWith("\n</section>");
        }).verifyComplete();
        StepVerifier.create(renderer.render("<!-- ` -->" + block + "<!-- ` -->"))
                .assertNext(rendered -> assertThat(Jsoup.parse(rendered).select(".tools-download-links"))
                        .hasSize(1)).verifyComplete();
    }

    @Test
    void preservesAttributeEntitiesQuotesAndSurroundingContent() {
        String json = """
                <download-links data-links='[{"url":"/a.zip?x=1&amp;y=2","filename":"A > `file` &amp;quot;"}]'></download-links>""";
        String child = "<download-links><download-link url='/a.zip?x=1&amp;y=2' filename='A &gt; `file` &amp;quot;'></download-link></download-links>";
        for (String block : List.of(json, child)) {
            String prefix = "<p  class='original'>原文&nbsp;</p> \n\t";
            StepVerifier.create(renderer.render(prefix + block)).assertNext(rendered -> {
                assertThat(rendered).startsWith(prefix);
                var link = Jsoup.parse(rendered).selectFirst(".tools-download-links__title-link");
                assertThat(link.attr("href")).isEqualTo("/a.zip?x=1&y=2");
                assertThat(link.text()).isEqualTo("A > `file` &quot;");
            }).verifyComplete();
            StepVerifier.create(renderer.renderContent(block, prefix))
                    .assertNext(rendered -> assertThat(rendered).startsWith(prefix)).verifyComplete();
        }
    }

    @Test
    void keepsPostAndPageContextsWhenContentOrRawIsNull() {
        String raw = "<download-links><download-link url='/attachment.zip'></download-link></download-links>";
        var post = run.halo.app.theme.ReactivePostContentHandler.PostContentContext.builder().raw(raw).build();
        StepVerifier.create(new PostDownloadLinksContentHandler(renderer).handle(post))
                .assertNext(context -> {
                    assertThat(context).isSameAs(post);
                    assertThat(Jsoup.parse(context.getContent()).select("a[href]")).hasSize(2);
                    assertThat(Jsoup.parse(context.getRaw()).select("a[href]")).hasSize(2);
                }).verifyComplete();
        var page = run.halo.app.theme.ReactiveSinglePageContentHandler.SinglePageContentContext.builder()
                .content("<p>页面</p>").build();
        StepVerifier.create(new SinglePageDownloadLinksContentHandler(renderer).handle(page))
                .assertNext(context -> {
                    assertThat(context).isSameAs(page);
                    assertThat(context.getContent()).isEqualTo("<p>页面</p>");
                    assertThat(context.getRaw()).isEmpty();
                }).verifyComplete();
        StepVerifier.create(renderer.render(null)).expectNext("").verifyComplete();
        StepVerifier.create(renderer.renderContent(null, null)).expectNext("").verifyComplete();
    }

    @Test
    void inlineOpeningHtmlExamplesDoNotHideFollowingDownloads() {
        String block = "<download-links><download-link url='/actual.zip'></download-link></download-links>";
        for (String opening : List.of("<pre>", "<code>", "<script>", "<textarea>", "<!--")) {
            String prefix = "inline `" + opening + "` example\n";
            StepVerifier.create(renderer.render(prefix + block)).assertNext(rendered -> {
                assertThat(rendered).startsWith(prefix);
                assertThat(rendered).contains("class=\"tools-download-links\"");
            }).verifyComplete();
        }
    }

    @Test
    void restoresAnotherCardWithoutDuplicatingStyleWhenContentStartsWithACard() {
        String first = "<download-links><download-link url='/a.zip'></download-link></download-links>";
        String second = "<download-links><download-link url='/b.zip'></download-link></download-links>";
        StepVerifier.create(renderer.renderContent(first + second, first)).assertNext(rendered -> {
            var document = Jsoup.parse(rendered);
            assertThat(document.select(".tools-download-links")).hasSize(2);
            assertThat(document.select("style#tools-download-links-style")).hasSize(1);
        }).verifyComplete();
    }

    @Test
    void doesNotRestoreDownloadExamplesInsideListFences() {
        String block = "<download-links><download-link url='/example.zip'></download-link></download-links>";
        for (String marker : List.of("-", "*", "+", "1.")) {
            String raw = marker + " ~~~html\n  " + block + "\n  ~~~\n";
            StepVerifier.create(renderer.renderContent(raw, "<pre><code>示例</code></pre>"))
                    .expectNext("<pre><code>示例</code></pre>").verifyComplete();
        }
        String active = "<download-links><download-link url='/actual.zip'></download-link></download-links>";
        for (String opening : List.of("10. ~~~html", "  - ~~~html")) {
            String raw = opening + "\n    " + block + "\n    ~~~\n\n" + active;
            StepVerifier.create(renderer.renderContent(raw, "<pre><code>示例</code></pre>"))
                    .assertNext(rendered -> assertThat(Jsoup.parse(rendered)
                            .select(".tools-download-links__title-link").eachAttr("href"))
                            .containsExactly("/actual.zip")).verifyComplete();
        }
    }

    @SuppressWarnings("removal")
    private static class TestSettingFetcher implements ReactiveSettingFetcher {
        private final List<DownloadSetting.DownloadSource> downloadSourceList;

        private TestSettingFetcher() {
            this(List.of(
                    new DownloadSetting.DownloadSource()
                            .setName("百度网盘")
                            .setIcon("/plugins/download-links/assets/static/icon/baidu.png")
            ));
        }

        private TestSettingFetcher(List<DownloadSetting.DownloadSource> downloadSourceList) {
            this.downloadSourceList = downloadSourceList;
        }

        @Override
        public <T> Mono<T> fetch(String group, Class<T> clazz) {
            DownloadSetting setting = new DownloadSetting()
                    .setLightModeSelector(".light")
                    .setDarkModeSelector(".dark")
                    .setDownloadSourceList(downloadSourceList);
            return Mono.just(clazz.cast(setting));
        }

        @Override
        public Mono<com.fasterxml.jackson.databind.JsonNode> get(String group) {
            return Mono.empty();
        }

        @Override
        public Mono<JsonNode> getSettingValue(String group) {
            return Mono.empty();
        }

        @Override
        public Mono<Map<String, com.fasterxml.jackson.databind.JsonNode>> getValues() {
            return Mono.just(Map.of());
        }

        @Override
        public Mono<Map<String, JsonNode>> getSettingValues() {
            return Mono.just(Map.of());
        }
    }
}
