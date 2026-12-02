package com.troppda.mod.client.fx;

import com.troppda.mod.common.TroppdaConstants;
import javafx.application.Platform;
import javafx.concurrent.Worker;
import javafx.embed.swing.SwingFXUtils;
import javafx.scene.Scene;
import javafx.scene.SnapshotParameters;
import javafx.scene.image.WritableImage;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebView;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import netscape.javascript.JSObject;

import java.awt.image.BufferedImage;
import java.net.URL;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public final class PdaFxRuntime {

    private final WebView webView;
    private final WebEngine engine;
    private final Stage stage;
    private volatile JSObject window;
    private volatile WritableImage fxImage;
    private volatile boolean bridgeInstalled = false;

    private PdaFxRuntime(WebView webView, WebEngine engine, Stage stage) {
        this.webView = webView;
        this.engine = engine;
        this.stage = stage;
    }

    public static PdaFxRuntime create(int width, int height) throws Exception {
        TroppdaConstants.LOG.info("ПДА: Инициализация JavaFX...");
        ensureToolkitStarted();

        final PdaFxRuntime[] runtimeHolder = new PdaFxRuntime[1];
        CountDownLatch latch = new CountDownLatch(1);

        Platform.runLater(() -> {
            try {
                WebView webView = new WebView();
                webView.setPrefSize(width, height);
                webView.setMinSize(width, height);
                webView.setMaxSize(width, height);
                webView.setContextMenuEnabled(false);
                webView.setFocusTraversable(false);
                webView.setStyle("-fx-font-smoothing-type: gray;");
                webView.setCache(true);

                Scene scene = new Scene(webView, width, height);
                scene.getRoot().setFocusTraversable(false);

                Stage stage = new Stage();
                stage.initStyle(StageStyle.UTILITY);
                stage.setOpacity(0.0);
                stage.setAlwaysOnTop(false);
                stage.setX(-10000);
                stage.setY(-10000);
                stage.setScene(scene);
                stage.show();

                runtimeHolder[0] = new PdaFxRuntime(webView, webView.getEngine(), stage);
            } catch (Exception e) {
                TroppdaConstants.LOG.error("ПДА: ошибка инициализации", e);
            } finally {
                latch.countDown();
            }
        });

        if (!latch.await(5, TimeUnit.SECONDS)) {
            throw new IllegalStateException("JavaFX не ответил");
        }

        PdaFxRuntime runtime = runtimeHolder[0];
        if (runtime == null) throw new IllegalStateException("JavaFX инициализировался с ошибкой");

        CountDownLatch initLatch = new CountDownLatch(1);
        Platform.runLater(() -> {
            try {
                runtime.engine.getLoadWorker().exceptionProperty().addListener((obs, old, ex) -> {
                    if (ex != null) TroppdaConstants.LOG.error("ПДА ошибка загрузки", ex);
                });
                runtime.engine.getLoadWorker().stateProperty().addListener((obs, old, state) -> {
                    TroppdaConstants.LOG.debug("ПДА состояние: {} -> {}", old, state);
                });
            } finally {
                initLatch.countDown();
            }
        });
        initLatch.await(3, TimeUnit.SECONDS);

        TroppdaConstants.LOG.info("ПДА: JavaFX готов");
        return runtime;
    }

    private static void ensureToolkitStarted() {
        try {
            javax.swing.SwingUtilities.invokeAndWait(() -> {
                try { new javafx.embed.swing.JFXPanel(); } catch (Exception ignored) {}
            });
        } catch (Exception e) {
            try {
                CountDownLatch startupLatch = new CountDownLatch(1);
                Platform.startup(startupLatch::countDown);
                startupLatch.await(3, TimeUnit.SECONDS);
            } catch (Exception ex) {
                TroppdaConstants.LOG.debug("ПДА: JavaFX уже запущен", ex);
            }
        }
        Platform.setImplicitExit(false);
    }

    public void setBridge(Object bridge) {
        Platform.runLater(() -> {
            Worker.State state = engine.getLoadWorker().getState();
            if (state == Worker.State.SUCCEEDED) {
                installBridge(bridge);
            } else {
                engine.getLoadWorker().stateProperty().addListener((obs, old, newState) -> {
                    if (newState == Worker.State.SUCCEEDED) {
                        installBridge(bridge);
                    }
                });
            }
        });
    }

    private void installBridge(Object bridge) {
        if (bridge == null) {
            TroppdaConstants.LOG.error("ПДА: bridge is null, не могу установить мост");
            return;
        }
        if (bridgeInstalled) {
            TroppdaConstants.LOG.debug("ПДА: мост уже установлен, пропускаем");
            return;
        }
        try {
            // 1. Получаем window
            window = (JSObject) engine.executeScript("window");
            if (window == null) {
                TroppdaConstants.LOG.error("ПДА: window is null");
                return;
            }
            TroppdaConstants.LOG.info("ПДА: window получен, устанавливаем bridge...");

            // 2. Устанавливаем мост
            window.setMember("bridge", bridge);
            bridgeInstalled = true;
            TroppdaConstants.LOG.info("ПДА: мост установлен как 'bridge'");

            // 3. Проверяем, что bridge теперь существует
            Object test = engine.executeScript("typeof window.bridge !== 'undefined' && window.bridge !== null");
            TroppdaConstants.LOG.info("ПДА: проверка window.bridge: " + test);

            if (!Boolean.TRUE.equals(test)) {
                TroppdaConstants.LOG.error("ПДА: bridge не появился в window после установки!");
                return;
            }

            // 4. Проверяем наличие метода getStateJson
            try {
                Object hasMethod = engine.executeScript("typeof window.bridge.getStateJson === 'function'");
                TroppdaConstants.LOG.info("ПДА: bridge.getStateJson функция? " + hasMethod);
                if (!Boolean.TRUE.equals(hasMethod)) {
                    TroppdaConstants.LOG.error("ПДА: bridge.getStateJson НЕ является функцией!");
                }
            } catch (Exception e) {
                TroppdaConstants.LOG.error("ПДА: ошибка при проверке метода getStateJson", e);
            }

            // 5. Вызываем pdaReady с защитой
            engine.executeScript(
                    "if (typeof pdaReady === 'function') { " +
                    "  try { pdaReady(); } catch(e) { console.error('pdaReady error:', e); } " +
                    "}"
            );
            TroppdaConstants.LOG.info("ПДА: pdaReady вызван");

        } catch (Exception e) {
            TroppdaConstants.LOG.error("ПДА: ошибка при установке моста", e);
        }
    }

    public void load(net.minecraft.resources.ResourceLocation rl) {
        Platform.runLater(() -> {
            try {
                URL resourceUrl = PdaFxRuntime.class.getResource("/assets/" + rl.getNamespace() + "/" + rl.getPath());
                if (resourceUrl == null) {
                    TroppdaConstants.LOG.error("ПДА: ресурс не найден: /assets/" + rl.getNamespace() + "/" + rl.getPath());
                    engine.loadContent("<html><body style='background:#101813;color:#e6f0e4;'><h1>Resource not found</h1></body></html>");
                    return;
                }
                engine.load(resourceUrl.toExternalForm());
            } catch (Exception e) {
                TroppdaConstants.LOG.error("ПДА: ошибка загрузки", e);
            }
        });
    }

    public void snapshotInto(BufferedImage target) {
        try {
            final WritableImage[] shot = new WritableImage[1];
            CountDownLatch latch = new CountDownLatch(1);
            Platform.runLater(() -> {
                webView.applyCss();
                webView.layout();
                SnapshotParameters params = new SnapshotParameters();
                fxImage = webView.snapshot(params, null);
                shot[0] = fxImage;
                latch.countDown();
            });
            if (!latch.await(500, TimeUnit.MILLISECONDS)) return;

            BufferedImage bi = SwingFXUtils.fromFXImage(shot[0], target);
            if (bi != null && bi != target) {
                target.getGraphics().drawImage(bi, 0, 0, null);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public void js(String script) {
        Platform.runLater(() -> {
            try { engine.executeScript(script); }
            catch (Throwable t) { TroppdaConstants.LOG.debug("JS ошибка: {}", t.getMessage()); }
        });
    }

    public void push(String type, String json) {
        Platform.runLater(() -> {
            JSObject w = window;
            if (w != null) {
                try { w.call("troppdaPush", new Object[]{type, json}); }
                catch (Throwable ignored) {}
            }
        });
    }

    public void resize(int width, int height) {
        Platform.runLater(() -> {
            webView.setPrefSize(width, height);
            webView.setMinSize(width, height);
            webView.setMaxSize(width, height);
            webView.applyCss();
            webView.layout();
        });
    }
}