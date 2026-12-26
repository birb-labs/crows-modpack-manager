package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class BioHtmlTest {
    private static String body(String source) {
        var page = BioHtml.render(source, true);
        return page.substring(page.indexOf("<body>") + 6, page.indexOf("</body>"));
    }

    @Test
    void mayOnlyLoadHttpsAndEmbeddedPictures() {
        var page = BioHtml.render("hi", false);
        var policy = "<meta http-equiv=\"Content-Security-Policy\" "
                + "content=\"default-src 'none'; img-src https: data:; style-src 'unsafe-inline'\">";

        assertTrue(page.contains(policy), page);
        assertTrue(page.indexOf(policy) < page.indexOf("<body>"), page);
    }

    @Test
    void rendersMarkdownAndHtmlWithInlineStyle() {
        var body = body("""
                # Hello

                **bold** text

                <div style="color: #ff0000; text-align: center"><span style="font-size:20px">red</span></div>

                <font color="teal">teal</font>

                <img src="https://x/a.gif" width="80" style="border-radius: 8px">

                |a|
                |-|
                |1|
                """);

        for (var kept : List.of("<h1>Hello</h1>", "<strong>bold</strong>",
                "style=\"color: #ff0000; text-align: center\"", "style=\"font-size:20px\"",
                "<font color=\"teal\">teal</font>", "src=\"https://x/a.gif\"", "style=\"border-radius: 8px\"",
                "<table>")) {
            assertTrue(body.contains(kept), kept + " missing in " + body);
        }
    }

    @Test
    void dropsEverythingThatCouldRunOrLeave() {
        var body = body("""
                <script>alert(1)</script>
                <img src="https://x/a.png" onerror="alert(1)">
                <img src="http://x/a.png">
                <img src="file:///etc/passwd">
                <meta http-equiv="refresh" content="0;url=https://x/">
                <iframe src="https://x/"></iframe>
                <form action="https://x/"><input></form>
                <style>body { display: none }</style>
                <a href="javascript:alert(2)">run</a>
                <div onclick="alert(3)">click</div>
                """);

        for (var gone : List.of("<script", "onerror", "http://x", "file:", "<meta", "<iframe", "<form", "<input",
                "<style", "javascript:", "onclick")) {
            assertFalse(body.contains(gone), gone + " in " + body);
        }
    }

    @Test
    void keepsOnlyHttpsAddressesInStyles() {
        var body = body("""
                <p style="color:red; background:url(http://x/a.png)">one</p>
                <p style="background: URL('file:///etc/passwd')">two</p>
                <p style="background:u\\72l(http://x/)">three</p>
                <p style="background-image: image-set('http://x/a.png' 1x)">four</p>
                <p style="background:url(https://x/a.png)">five</p>
                """);

        assertTrue(body.contains("<p style=\"color:red\">one</p>"), body);
        assertFalse(body.contains("file:"), body);
        assertFalse(body.contains("\\"), body);
        assertFalse(body.contains("image-set"), body);
        assertTrue(body.contains("url(https://x/a.png)"), body);
    }

    @Test
    void drawsEmojiInColor() {
        assertTrue(body("party \uD83C\uDF89").contains("<img class=\"emoji\""));
    }

    @Test
    void survivesAHugeOrDeeplyNestedText() {
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            assertTrue(body("a ".repeat(500_000)).length() < 10_000);
            body(">".repeat(100_000) + " deep");
            body("<div>".repeat(100_000));
            body("*a ".repeat(100_000));
        });
    }
}
