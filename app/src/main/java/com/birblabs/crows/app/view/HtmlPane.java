package com.birblabs.crows.app.view;

import com.birblabs.crows.core.DataDirs;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebView;

// A page written by strangers: no script runs, and following a link goes to the browser.
final class HtmlPane extends VBox {
    private final Consumer<String> open;
    private WebView web;
    private boolean webFailed;
    private String html = "";
    private boolean activated;

    HtmlPane(Consumer<String> open) {
        this.open = open;
        setMinWidth(0);
    }

    /** The plain text stands in where the web engine cannot start. */
    void show(String next, String plain, boolean repaint) {
        if (web == null && !webFailed) {
            try {
                web = webView();
                getChildren().setAll(web);
            } catch (Throwable e) {
                // Some systems miss the libraries of the web engine; the text is still readable.
                e.printStackTrace();
                webFailed = true;
            }
        }
        if (web == null) {
            var text = new ScrollPane(Ui.label(plain));
            text.setFitToWidth(true);
            VBox.setVgrow(text, Priority.ALWAYS);
            getChildren().setAll(text);
        } else if (repaint || !next.equals(html)) {
            html = next;
            activated = false;
            web.getEngine().loadContent(html);
        }
    }

    private WebView webView() {
        var view = new WebView();
        view.setContextMenuEnabled(false);
        view.setMinWidth(0);
        view.setPrefWidth(1);
        VBox.setVgrow(view, Priority.ALWAYS);
        var engine = view.getEngine();
        engine.setJavaScriptEnabled(false);
        engine.setUserDataDirectory(DataDirs.current().root().resolve("webview").toFile());
        view.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> activated = true);
        view.addEventFilter(KeyEvent.KEY_PRESSED, event -> activated |= event.getCode() == KeyCode.ENTER);
        // Following a link would replace the page.
        engine.locationProperty().addListener((observable, before, location) -> {
            if (location != null && !location.isEmpty() && !location.equals("about:blank")) {
                follow(location);
                Platform.runLater(() -> {
                    engine.getLoadWorker().cancel();
                    engine.loadContent(html);
                });
            }
        });
        engine.setCreatePopupHandler(features -> {
            var popup = new WebEngine();
            popup.setJavaScriptEnabled(false);
            popup.locationProperty().addListener((observable, before, location) -> {
                follow(location);
                Platform.runLater(() -> popup.getLoadWorker().cancel());
            });
            return popup;
        });
        return view;
    }

    // The page may try to move on by itself: only the reader can send the browser somewhere.
    private void follow(String url) {
        if (activated) {
            activated = false;
            open.accept(url);
        }
    }
}
