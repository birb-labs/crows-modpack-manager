package com.birblabs.crows.app.view;

import javafx.scene.canvas.Canvas;
import javafx.scene.paint.Color;

final class QrCode extends Canvas {
    private static final int MARGIN = 4;

    QrCode(String text, int pixels) {
        var code = io.nayuki.qrcodegen.QrCode.encodeText(text, io.nayuki.qrcodegen.QrCode.Ecc.MEDIUM);
        var modules = code.size + 2 * MARGIN;
        var scale = Math.max(1, pixels / modules);
        setWidth(modules * scale);
        setHeight(modules * scale);
        var graphics = getGraphicsContext2D();
        graphics.setFill(Color.WHITE);
        graphics.fillRect(0, 0, getWidth(), getHeight());
        graphics.setFill(Color.BLACK);
        for (var y = 0; y < code.size; y++) {
            for (var x = 0; x < code.size; x++) {
                if (code.getModule(x, y)) {
                    graphics.fillRect((x + MARGIN) * scale, (y + MARGIN) * scale, scale, scale);
                }
            }
        }
    }
}
