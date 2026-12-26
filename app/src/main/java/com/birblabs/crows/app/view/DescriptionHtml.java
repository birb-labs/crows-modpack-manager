package com.birblabs.crows.app.view;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.safety.Safelist;

// A description is written by strangers: only plain layout survives, and it may only load https pictures
// and the emoji pictures carried in the page itself.
final class DescriptionHtml {
    private static final String POLICY = "<meta http-equiv=\"Content-Security-Policy\" "
            + "content=\"default-src 'none'; img-src https: data:; style-src 'unsafe-inline'\">";
    private static final List<org.commonmark.Extension> EXTENSIONS = List.of(TablesExtension.create());
    private static final Parser PARSER = Parser.builder().extensions(EXTENSIONS).build();
    private static final HtmlRenderer RENDERER = HtmlRenderer.builder().extensions(EXTENSIONS).build();

    private static final Safelist ALLOWED = allowed();
    private static final Pattern LINKOUT =
            Pattern.compile("(?:https://www\\.curseforge\\.com)?/linkout\\?remoteUrl=(.*)");

    private DescriptionHtml() {
    }

    private static Safelist allowed() {
        var list = Safelist.relaxed()
                .addTags("center", "details", "summary", "hr", "s", "del", "ins", "kbd")
                .removeProtocols("a", "href", "ftp")
                .removeProtocols("img", "src", "http");
        for (var tag : List.of("div", "p", "h1", "h2", "h3", "h4", "h5", "h6", "table", "tr", "th", "td")) {
            list.addAttributes(tag, "align");
        }
        return list;
    }

    static String render(String markdown, boolean dark) {
        return page(RENDERER.render(PARSER.parse(markdown)), dark);
    }

    /** CurseForge writes HTML, and sends its links through a redirect page of its own. */
    static String renderHtml(String html, boolean dark) {
        var document = Jsoup.parseBodyFragment(html);
        for (var link : document.select("a[href]")) {
            var target = LINKOUT.matcher(link.attr("href"));
            if (target.matches()) {
                link.attr("href", decode(target.group(1)));
            }
        }
        document.outputSettings().prettyPrint(false);
        return page(document.body().html(), dark);
    }

    // The address is encoded twice; what does not decode is left for the cleaner to drop.
    private static String decode(String value) {
        try {
            return URLDecoder.decode(URLDecoder.decode(value, StandardCharsets.UTF_8), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    private static String page(String html, boolean dark) {
        return document(Jsoup.clean(html, "", ALLOWED, new Document.OutputSettings().prettyPrint(false)), dark);
    }

    /** A whole page around a body that was already cleaned. */
    static String document(String body, boolean dark) {
        var colors = dark
                ? "background:#232323;color:#ececeb"
                : "background:#ffffff;color:#1b1b1b";
        var style = "body{" + colors + ";font:14px/1.5 sans-serif;margin:12px;overflow-wrap:break-word}"
                + "img{max-width:100%;height:auto}a{color:#4ba2b7}pre{white-space:pre-wrap}"
                + "table{border-collapse:collapse}th,td{border:1px solid #808080;padding:3px 8px}"
                + "img.emoji{width:1.25em;height:1.25em;vertical-align:-0.25em}";
        return "<!doctype html><html><head><meta charset=\"utf-8\">" + POLICY + "<style>" + style
                + "</style></head><body>\n" + Emoji.html(body) + "</body></html>";
    }
}
