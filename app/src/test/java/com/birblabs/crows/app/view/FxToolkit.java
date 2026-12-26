package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.ScrollPane;

/** Screens can only be built where there is a display; elsewhere their tests are skipped. */
final class FxToolkit {
    private static Boolean started;

    private FxToolkit() {}

    static synchronized void require() {
        if (started == null) {
            started = start();
        }
        assumeTrue(started, "no display");
    }

    private static boolean start() {
        var ready = new CountDownLatch(1);
        try {
            Platform.startup(ready::countDown);
            Platform.setImplicitExit(false);
            return ready.await(20, TimeUnit.SECONDS);
        } catch (IllegalStateException e) {
            return true;
        } catch (UnsupportedOperationException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    static void run(Runnable work) {
        // A test that forgot to ask would otherwise wait forever for a toolkit that never starts.
        require();
        var task = new FutureTask<Void>(work, null);
        Platform.runLater(task);
        try {
            task.get(30, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof Error error) {
                throw error;
            }
            throw new AssertionError(e.getCause());
        } catch (InterruptedException | TimeoutException e) {
            throw new AssertionError(e);
        }
    }

    /** Looks through the node tree itself, so it works before any stylesheet or skin is applied. */
    static <T extends Node> T find(Node root, Class<T> type, String id) {
        var found = new ArrayList<Node>();
        collect(root, found);
        return found.stream()
                .filter(node -> type.isInstance(node) && (id == null || id.equals(node.getId())))
                .map(type::cast)
                .findFirst()
                .orElseThrow(() -> new AssertionError("no " + type.getSimpleName() + " " + id));
    }

    private static void collect(Node node, List<Node> into) {
        into.add(node);
        if (node instanceof ScrollPane scroll && scroll.getSkin() == null && scroll.getContent() != null) {
            collect(scroll.getContent(), into);
        }
        if (node instanceof Parent parent) {
            parent.getChildrenUnmodifiable().forEach(child -> collect(child, into));
        }
    }
}
