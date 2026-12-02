package com.troppda.mod.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.lwjgl.glfw.GLFW;

/** Привязки клавиш мода. Регистрируются в RegisterKeyMappingsEvent. */
public final class KeyBindings {

    private KeyBindings() { }

    /** Открыть ПДА — по умолчанию клавиша P (переопределяется в настройках игры). */
    public static final KeyMapping OPEN_PDA = new KeyMapping(
            "key.troppda.open_pda",                 // ключ локализации
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_P,                        // клавиша P
            "key.categories.troppda"                // категория в настройках
    );
}
