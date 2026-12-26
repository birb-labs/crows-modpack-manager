package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DescriptionHtmlTest {
    private static final String POLICY = "<meta http-equiv=\"Content-Security-Policy\" "
            + "content=\"default-src 'none'; img-src https:; style-src 'unsafe-inline'\">";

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
    void dropsNothingElseIntoTheHead() {
        var page = DescriptionHtml.render("</head><meta http-equiv=\"refresh\" content=\"0;url=https://x\">", true);

        assertTrue(page.indexOf("refresh") > page.indexOf("<body>"), page);
    }
}
