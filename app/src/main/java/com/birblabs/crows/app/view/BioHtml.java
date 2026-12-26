package com.birblabs.crows.app.view;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.safety.Safelist;

// A bio is written by a stranger: Markdown, HTML and inline style, and nothing that runs or leaves.
final class BioHtml {
    static final int MAX = 4000;

    private static final List<org.commonmark.Extension> EXTENSIONS = List.of(TablesExtension.create());
    private static final Parser PARSER = Parser.builder().extensions(EXTENSIONS).build();
    private static final HtmlRenderer RENDERER = HtmlRenderer.builder().extensions(EXTENSIONS).build();
    private static final Safelist ALLOWED = allowed();
    private static final Pattern OUTSIDE = Pattern.compile("url\\(\\s*+[\"']?+\\s*+(?!https://)");

    private BioHtml() {
    }

    private static Safelist allowed() {
        return Safelist.relaxed()
                .addTags("center", "details", "summary", "hr", "s", "del", "ins", "kbd", "mark", "font")
                .addAttributes(":all", "style", "align", "title")
                .addAttributes("font", "color", "size", "face")
                .removeProtocols("a", "href", "ftp")
                .removeProtocols("img", "src", "http");
    }

    static String render(String source, boolean dark) {
        // The server holds the same limit; an old or hostile one may not.
        var text = source.length() <= MAX ? source
                : source.substring(0, source.offsetByCodePoints(0, source.codePointCount(0, MAX)));
        var cleaned = Jsoup.clean(RENDERER.render(PARSER.parse(text)), "", ALLOWED,
                new Document.OutputSettings().prettyPrint(false));
        var document = Jsoup.parseBodyFragment(cleaned);
        document.outputSettings().prettyPrint(false);
        for (var element : document.body().select("[style]")) {
            var style = Arrays.stream(element.attr("style").split(";"))
                    .filter(BioHtml::stays)
                    .collect(Collectors.joining(";"));
            if (style.isBlank()) {
                element.removeAttr("style");
            } else {
                element.attr("style", style);
            }
        }
        return DescriptionHtml.document(document.body().html(), dark);
    }

    // Escapes and comments could spell an address in a way the check below would not read.
    private static boolean stays(String declaration) {
        var lower = declaration.toLowerCase(Locale.ROOT);
        return !lower.isBlank()
                && Stream.of("\\", "/*", "@", "expression", "image-set").noneMatch(lower::contains)
                && !OUTSIDE.matcher(lower).find();
    }
}
