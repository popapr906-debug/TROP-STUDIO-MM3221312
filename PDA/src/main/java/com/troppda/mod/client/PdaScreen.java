package com.troppda.mod.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.troppda.mod.client.fx.PdaFxRuntime;
import com.troppda.mod.common.TroppdaConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

import java.awt.image.BufferedImage;

public class PdaScreen extends Screen {

    private int viewW, viewH;
    private static final ResourceLocation VIEW_TEXTURE = TroppdaConstants.rl("pda/view");

    private PdaFxRuntime fx;
    private DynamicTexture viewTexture;
    private BufferedImage snapshotBuffer;
    private long lastSnapshotAt;
    private int refreshMs = 16;

    public PdaScreen() {
        super(Component.translatable("screen.troppda.pda"));
    }

    @Override
    protected void init() {
        super.init();
        
        // Размер = размер GUI Minecraft. НИКОГДА не вылезет за рамки.
        int newW = this.width;
        int newH = this.height;

        if (viewW != newW || viewH != newH) {
            viewW = newW;
            viewH = newH;
            if (fx != null) fx.resize(viewW, viewH);
            snapshotBuffer = new BufferedImage(viewW, viewH, BufferedImage.TYPE_INT_ARGB);
            if (viewTexture != null) Minecraft.getInstance().getTextureManager().release(VIEW_TEXTURE);
            viewTexture = new DynamicTexture(viewW, viewH, false);
            Minecraft.getInstance().getTextureManager().register(VIEW_TEXTURE, viewTexture);
        }

        if (fx == null) {
            try {
                fx = PdaFxRuntime.create(viewW, viewH);
                fx.setBridge(new PdaBridge(fx));
                fx.load(TroppdaConstants.rl("pda/pda.html"));
                TroppdaConstants.LOG.info("ПДА: запущен {}x{}", viewW, viewH);
            } catch (Throwable t) {
                TroppdaConstants.LOG.warn("ПДА: JavaFX недоступен", t);
                fx = null;
            }
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        if (fx == null) { drawFallback(graphics); return; }

        long now = System.currentTimeMillis();
        if (now - lastSnapshotAt >= refreshMs) {
            lastSnapshotAt = now;
            fx.snapshotInto(snapshotBuffer);
            copyArgbIntoTexture(snapshotBuffer);
            viewTexture.upload();
        }

        RenderSystem.enableBlend();
        graphics.blit(VIEW_TEXTURE, 0, 0, 0, 0, 0, viewW, viewH, viewW, viewH);
        RenderSystem.disableBlend();
    }

    private void drawFallback(GuiGraphics graphics) {
        graphics.drawCenteredString(this.font, "JavaFX WebView не найден", this.width / 2, this.height / 2, 0xFFE2574B);
    }

    private void copyArgbIntoTexture(BufferedImage img) {
        var pixels = viewTexture.getPixels();
        int w = Math.min(img.getWidth(), viewW);
        int h = Math.min(img.getHeight(), viewH);
        int[] rgbArray = new int[w * h];
        img.getRGB(0, 0, w, h, rgbArray, 0, w);
        for (int i = 0; i < rgbArray.length; i++) {
            int argb = rgbArray[i];
            pixels.setPixelRGBA(i % w, i / w,
                ((argb >>> 24) & 0xFF) << 24 | ((argb) & 0xFF) << 16 | ((argb >> 8) & 0xFF) << 8 | ((argb >> 16) & 0xFF));
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (fx != null) fx.js("if(typeof pdaMouse==='function')pdaMouse('click'," + mouseX + "," + mouseY + "," + button + ")");
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        if (fx != null) fx.js("if(typeof pdaMouse==='function')pdaMouse('move'," + mouseX + "," + mouseY + ",-1)");
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (fx != null) fx.js("if(typeof pdaMouse==='function')pdaMouse('scroll'," + mouseX + "," + mouseY + "," + delta + ")");
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (fx == null) return super.charTyped(codePoint, modifiers);
        String esc = String.valueOf(codePoint).replace("\\", "\\\\").replace("'", "\\'");
        fx.js("if(typeof pdaKey==='function')pdaKey('char','" + esc + "')");
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // ESC — отдаём Minecraft, чтобы он закрыл экран
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) return super.keyPressed(keyCode, scanCode, modifiers);

        if (fx != null) {
            String name = switch (keyCode) {
                case 259 -> "backspace";
                case 257 -> "enter";
                case 263 -> "left";
                case 262 -> "right";
                case 265 -> "up";
                case 264 -> "down";
                case 261 -> "delete";
                case 258 -> "tab";
                default -> null;
            };
            if (name != null) {
                fx.js("if(typeof pdaKey==='function')pdaKey('special','" + name + "')");
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}