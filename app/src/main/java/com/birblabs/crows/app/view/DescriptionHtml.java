package com.birblabs.crows.app.view;

import java.util.List;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;

// A description is written by strangers: it is shown without scripts and may only load https pictures.
final class DescriptionHtml {
    private static final String POLICY = "<meta http-equiv=\"Content-Security-Policy\" "
            + "content=\"default-src 'none'; img-src https:; style-src 'unsafe-inline'\">";
    private static final List<org.commonmark.Extension> EXTENSIONS = List.of(TablesExtension.create());
    private static final Parser PARSER = Parser.builder().extensions(EXTENSIONS).build();
    private static final HtmlRenderer RENDERER = HtmlRenderer.builder().extensions(EXTENSIONS).build();

    private DescriptionHtml() {
    }

    static String render(String markdown, boolean dark) {
        var colors = dark
                ? "background:#232323;color:#ececeb"
                : "background:#ffffff;color:#1b1b1b";
        var style = "body{" + colors + ";font:14px/1.5 sans-serif;margin:12px;overflow-wrap:break-word}"
                + "img{max-width:100%;height:auto}a{color:#4ba2b7}pre{white-space:pre-wrap}"
                + "table{border-collapse:collapse}th,td{border:1px solid #808080;padding:3px 8px}";
        return "<!doctype html><html><head><meta charset=\"utf-8\">" + POLICY + "<style>" + style
                + "</style></head><body>\n" + RENDERER.render(PARSER.parse(markdown)) + "</body></html>";
    }
}
