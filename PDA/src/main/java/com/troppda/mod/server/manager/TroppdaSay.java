package com.troppda.mod.server.manager;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.UUID;

/** Отправка служебных сообщений ПДА в чат игрока. */
final class TroppdaSay {

    private TroppdaSay() { }

    static void warnOwner(UUID uuid, String message) {
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        ServerPlayer player = server.getPlayerList().getPlayer(uuid);
        if (player != null) {
            player.sendSystemMessage(Component.literal("[TROPPDA] " + message)
                    .withStyle(ChatFormatting.GOLD));
        }
    }

    static void info(UUID uuid, String message) {
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        ServerPlayer player = server.getPlayerList().getPlayer(uuid);
        if (player != null) {
            player.sendSystemMessage(Component.literal("[TROPPDA] " + message)
                    .withStyle(ChatFormatting.GREEN));
        }
    }
}
