package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class DescriptionHtmlTest {
    private static final String POLICY = "<meta http-equiv=\"Content-Security-Policy\" "
            + "content=\"default-src 'none'; img-src https: data:; style-src 'unsafe-inline'\">";

    @Test
    void carriesTheContentPolicy() {
        var page = DescriptionHtml.render("text", true);

        assertTrue(page.contains(POLICY), page);
        assertTrue(page.indexOf(POLICY) < page.indexOf("<body>"), page);
    }

    @Test
    void rendersMarkdownAndKeepsItsHtml() {
        var page = DescriptionHtml.render(
                "# Title\n\n<center><img src=\"https://x/a.png\"></center>\n\n|a|\n|-|\n|1|\n", false);

        assertTrue(page.contains("<h1>Title</h1>"), page);
        assertTrue(page.contains("<center><img src=\"https://x/a.png\"></center>"), page);
        assertTrue(page.contains("<table>"), page);
    }

    @Test
    void removesWhatCouldTakeTheReaderElsewhere() {
        var body = body("""
                </head><meta http-equiv="refresh" content="0;url=https://x/">
                <base href="https://x/">
                <form action="https://x/"><input type="submit" formaction="https://x/"></form>
                <iframe src="https://x/"></iframe>
                <script>location = "https://x/"</script>
                <style>@import url(https://x/a.css);</style>
                <a href="javascript:alert(1)">run</a>
                <img src="file:///etc/passwd" onerror="alert(1)">
                <p style="background:url(https://x/)">text</p>

                [also](javascript:alert(2))
                """);

        for (var gone : List.of("<meta", "<base", "<form", "<input", "<iframe", "<script", "<style", "javascript:",
                "file:", "onerror", "style=", "@import")) {
            assertFalse(body.contains(gone), gone + " in " + body);
        }
        assertTrue(body.contains("<p>text</p>"), body);
    }

    @Test
    void keepsTheLayoutDescriptionsUse() {
        var body = body("""
                <p align="center"><a href="https://x/p"><img src="https://x/a.png" alt="a" width="300"></a></p>
                <details><summary>More</summary>hidden</details>

                ---

                Press <kbd>F3</kbd>
                """);

        for (var kept : List.of("<p align=\"center\">", "<a href=\"https://x/p\">", "width=\"300\"", "alt=\"a\"",
                "<details><summary>More</summary>hidden</details>", "<hr", "<kbd>F3</kbd>")) {
            assertTrue(body.contains(kept), kept + " missing in " + body);
        }
    }

    @Test
    void keepsCurseForgeHtmlSafe() {
        var page = DescriptionHtml.renderHtml("""
                    <p>indented</p>
                    <script>alert(1)</script>
                    <img src="http://x/a.png">
                    <a href="/linkout?remoteUrl=https%253a%252f%252fexample.com%252fa%253fb%253d1">away</a>
                    <a href="https://www.curseforge.com/linkout?remoteUrl=javascript%253aalert(1)">bad</a>
                    <a href="/linkout?remoteUrl=%">broken</a>
                """, true);
        var body = page.substring(page.indexOf("<body>"));

        assertTrue(page.contains(POLICY), page);
        assertTrue(body.contains("<p>indented</p>"), body);
        assertTrue(body.contains("<a href=\"https://example.com/a?b=1\">away</a>"), body);
        for (var gone : List.of("<pre", "<code", "<script", "http://x/", "javascript", "linkout")) {
            assertFalse(body.contains(gone), gone + " in " + body);
        }
    }

    private static String body(String markdown) {
        var page = DescriptionHtml.render(markdown, true);
        return page.substring(page.indexOf("<body>"));
    }

    @Test
    void drawsEmojiInDescriptions() {
        assertTrue(body("fast \uD83D\uDE80").contains("<img class=\"emoji\""));
    }
}
