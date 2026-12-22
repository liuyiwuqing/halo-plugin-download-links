package site.muyin.downloadlinks.handle;

import org.jsoup.nodes.Comment;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.parser.Parser;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** Locates download blocks without reserializing or changing the surrounding article. */
final class DownloadLinksParser {
    private static final Pattern CANDIDATE = Pattern.compile("(?:<|&lt;)download-links\\b", Pattern.CASE_INSENSITIVE);
    private static final Set<String> LITERAL_ELEMENTS = Set.of("pre", "code", "script", "style", "textarea");
    private static final Pattern ESCAPED_TAG = Pattern.compile("&lt;/?download-links?(?=[\\s/&])", Pattern.CASE_INSENSITIVE);
    private static final Pattern FENCE = Pattern.compile("(?m)^(?: {0,3}>[\\t ]?)* {0,3}(?:(?:[-+*]|[0-9]{1,9}[.)])[\\t ]+)?(`{3,}|~{3,})([^\\r\\n]*)(?:\\r?\\n|$)");

    record Block(int start, int end, Element element) { }
    private record Span(int start, int end) {
        boolean contains(int position) { return start <= position && position < end; }
    }
    private record Replacement(int start, int end, String text) { }

    List<Block> blocks(String source) {
        if (source == null || !CANDIDATE.matcher(source).find()) {
            return List.of();
        }
        List<Span> protectedSpans = protectedSpans(source);
        List<Replacement> replacements = new ArrayList<>();
        var matcher = ESCAPED_TAG.matcher(source);
        int previousEnd = 0;
        while (matcher.find()) {
            if (matcher.start() < previousEnd || isProtected(protectedSpans, matcher.start())) {
                continue;
            }
            int end = escapedTagEnd(source, matcher.end());
            if (end >= 0) {
                replacements.add(new Replacement(matcher.start(), end,
                        Parser.unescapeEntities(source.substring(matcher.start(), end), false)));
                previousEnd = end;
            }
        }
        StringBuilder normalized = new StringBuilder();
        int cursor = 0;
        for (Replacement replacement : replacements) {
            normalized.append(source, cursor, replacement.start()).append(replacement.text());
            cursor = replacement.end();
        }
        normalized.append(source, cursor, source.length());
        String html = normalized.toString();
        String activeHtml = mask(html, protectedSpans(html));
        // Paragraph wrappers inserted by Markdown may implicitly close unknown HTML tags.
        // Remove only surrounding tag tokens in the parsing copy, retaining all source offsets.
        List<Span> wrappers = new ArrayList<>();
        for (Element element : document(activeHtml).select("*")) {
            if (!Set.of("download-links", "download-link").contains(element.normalName())) {
                addRange(wrappers, element.sourceRange());
                addRange(wrappers, element.endSourceRange());
            }
        }
        Document document = document(mask(activeHtml, wrappers));
        List<Block> blocks = new ArrayList<>();
        for (Element element : document.select("download-links")) {
            var start = element.sourceRange();
            var end = element.endSourceRange();
            if (!start.isTracked() || !end.isTracked() || end.isImplicit()
                    || element.parents().stream().anyMatch(parent -> parent.normalName().equals("download-links"))) {
                continue;
            }
            blocks.add(new Block(originalOffset(start.startPos(), replacements),
                    originalOffset(end.endPos(), replacements), element));
        }
        blocks.sort(Comparator.comparingInt(Block::start));
        return blocks;
    }

    boolean hasStyle(String html, String id) {
        return document(mask(html, markdownSpans(html))).select("style").stream()
                .anyMatch(element -> element.id().equals(id) && element.parents().stream()
                        .noneMatch(parent -> LITERAL_ELEMENTS.contains(parent.normalName())));
    }

    Document activeDocument(String html) {
        return document(mask(html, protectedSpans(html)));
    }

    private Document document(String html) {
        return Parser.htmlParser().setTrackPosition(true).parseInput(html, "");
    }

    private int originalOffset(int normalizedOffset, List<Replacement> replacements) {
        int delta = 0;
        for (Replacement replacement : replacements) {
            int start = replacement.start() + delta;
            int end = start + replacement.text().length();
            if (normalizedOffset < start) {
                break;
            }
            if (normalizedOffset <= end) {
                return normalizedOffset == end ? replacement.end() : replacement.start();
            }
            delta += replacement.text().length() - (replacement.end() - replacement.start());
        }
        return normalizedOffset - delta;
    }

    private int escapedTagEnd(String source, int start) {
        char quote = 0;
        for (int i = start; i < source.length(); i++) {
            char value = source.charAt(i);
            if (value == '&') {
                int semicolon = source.indexOf(';', i);
                if (semicolon >= 0 && semicolon - i <= 12) {
                    String decoded = Parser.unescapeEntities(source.substring(i, semicolon + 1), false);
                    if (decoded.length() == 1) {
                        value = decoded.charAt(0);
                        i = semicolon;
                    }
                }
            }
            if (quote != 0) {
                if (value == quote) quote = 0;
            } else if (value == '\'' || value == '"') {
                quote = value;
            } else if (value == '>') {
                return i + 1;
            }
        }
        return -1;
    }

    private List<Span> protectedSpans(String source) {
        List<Span> spans = markdownSpans(source);
        collectHtmlSpans(document(mask(source, spans)), spans, source.length());
        return spans;
    }

    private void collectHtmlSpans(Node node, List<Span> spans, int length) {
        if (node instanceof Comment && node.sourceRange().isTracked()) {
            spans.add(new Span(node.sourceRange().startPos(), node.sourceRange().endPos()));
            return;
        }
        if (node instanceof Element element && LITERAL_ELEMENTS.contains(element.normalName())
                && element.sourceRange().isTracked()) {
            int end = element.endSourceRange().isTracked() ? element.endSourceRange().endPos() : length;
            spans.add(new Span(element.sourceRange().startPos(), end));
            return;
        }
        for (Node child : node.childNodes()) {
            collectHtmlSpans(child, spans, length);
        }
    }

    private List<Span> markdownSpans(String source) {
        List<Span> spans = new ArrayList<>();
        List<Span> markup = new ArrayList<>();
        Document initial = document(source);
        for (Element element : initial.select("*")) {
            addRange(markup, element.sourceRange());
            addRange(markup, element.endSourceRange());
        }
        collectHtmlSpans(initial, markup, source.length());
        var fences = FENCE.matcher(source);
        int cursor = 0;
        while (fences.find(cursor)) {
            String delimiter = fences.group(1);
            if (isProtected(markup, fences.start())
                    || (delimiter.charAt(0) == '`' && fences.group(2).contains("`"))) {
                cursor = fences.end();
                continue;
            }
            String prefix = source.substring(fences.start(), fences.start(1))
                    .replaceFirst("^(?: {0,3}>[\\t ]?)*", "");
            boolean listFence = prefix.stripLeading().matches("(?:[-+*]|[0-9]{1,9}[.)])[\\t ]+");
            // A list's marker and indentation also indent its closing fence (e.g. "10. ~~~").
            int closingIndent = listFence ? prefix.replace("\t", "    ").length() + 3 : 3;
            var closing = Pattern.compile("(?m)^(?: {0,3}>[\\t ]?)* {0," + closingIndent + "}"
                    + delimiter.charAt(0) + "{" + delimiter.length()
                    + ",}[\\t ]*(?:\\r?\\n|$)").matcher(source);
            int end = closing.find(fences.end()) ? closing.end() : source.length();
            spans.add(new Span(fences.start(), end));
            cursor = end;
            if (cursor == source.length()) break;
        }
        markup.clear();
        Document outsideFences = document(mask(source, spans));
        spans.addAll(indentedSpans(source, outsideFences, spans));
        collectHtmlSpans(outsideFences, markup, source.length());
        for (Element element : outsideFences.select("*")) {
            addRange(markup, element.sourceRange());
            addRange(markup, element.endSourceRange());
        }
        for (int i = 0; i < source.length(); i++) {
            if (source.charAt(i) != '`' || isProtected(spans, i) || isProtected(markup, i) || isEscaped(source, i)) continue;
            int start = i;
            while (i + 1 < source.length() && source.charAt(i + 1) == '`') i++;
            int count = i - start + 1;
            int next = i + 1;
            while ((next = source.indexOf('`', next)) >= 0) {
                int end = next + 1;
                while (end < source.length() && source.charAt(end) == '`') end++;
                if (end - next == count && !isProtected(spans, next) && !enclosingMarkup(markup, start, next)) {
                    spans.add(new Span(start, end));
                    i = end - 1;
                    break;
                }
                next = end;
            }
        }
        return spans;
    }

    private List<Span> indentedSpans(String source, Document document, List<Span> protectedSpans) {
        List<Span> result = new ArrayList<>();
        var elements = document.select("*");
        boolean previousBlank = true;
        int start = 0;
        while (start < source.length()) {
            int end = lineEnd(source, start);
            String line = source.substring(start, end);
            int position = start;
            boolean insideHtml = elements.stream().anyMatch(element -> {
                var opening = element.sourceRange();
                var closing = element.endSourceRange();
                return opening.isTracked() && opening.startPos() < position
                        && (opening.endPos() > position || (closing.isTracked() && closing.endPos() > position));
            });
            if (previousBlank && isIndented(line) && !isProtected(protectedSpans, start) && !insideHtml) {
                int codeStart = start;
                start = end;
                while (start < source.length()) {
                    end = lineEnd(source, start);
                    line = source.substring(start, end);
                    if (!line.isBlank() && !isIndented(line)) break;
                    start = end;
                }
                result.add(new Span(codeStart, start));
                previousBlank = true;
            } else {
                previousBlank = line.isBlank();
                start = end;
            }
        }
        return result;
    }

    private int lineEnd(String source, int start) {
        int newline = source.indexOf('\n', start);
        return newline < 0 ? source.length() : newline + 1;
    }

    private boolean isIndented(String line) {
        return line.startsWith("    ") || line.startsWith("\t");
    }

    private void addRange(List<Span> spans, org.jsoup.nodes.Range range) {
        if (range.isTracked() && !range.isImplicit()) {
            spans.add(new Span(range.startPos(), range.endPos()));
        }
    }

    private boolean enclosingMarkup(List<Span> markup, int codeStart, int position) {
        // A tag written inside a code span may look unclosed to HTML; it cannot swallow the closing backtick.
        return markup.stream().anyMatch(span -> span.start() < codeStart && span.contains(position));
    }

    private boolean isEscaped(String source, int position) {
        int slashes = 0;
        while (position > 0 && source.charAt(--position) == '\\') slashes++;
        return slashes % 2 != 0;
    }

    private boolean isProtected(List<Span> spans, int position) {
        return spans.stream().anyMatch(span -> span.contains(position));
    }

    private String mask(String source, List<Span> spans) {
        char[] characters = source.toCharArray();
        for (Span span : spans) {
            for (int i = span.start(); i < span.end() && i < characters.length; i++) {
                if (characters[i] != '\n' && characters[i] != '\r') characters[i] = ' ';
            }
        }
        return new String(characters);
    }
}
