package com.birblabs.crows.app.view;

import javafx.scene.Node;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;

final class Pictures {
    private Pictures() {
    }

    static Node tile(String name, Image image, int size) {
        if (image == null) {
            return Ui.avatar(name.isBlank() ? "?" : name, null, size);
        }
        var view = new ImageView(image);
        view.setFitWidth(size);
        view.setFitHeight(size);
        view.setPreserveRatio(true);
        return view;
    }
}
