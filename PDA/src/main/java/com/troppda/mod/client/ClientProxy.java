package com.troppda.mod.client;

import com.troppda.mod.CommonProxy;
import com.troppda.mod.client.xaero.XaeroIntegration;
import com.troppda.mod.common.TroppdaConstants;
import com.troppda.mod.network.C2SGroupPositionPacket;
import com.troppda.mod.network.PacketHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

/**
 * Клиентский прокси. Отвечает за:
 *  1. KeyBinding "P" (открытие ПДА);
 *  2. тик-логику: открытие экрана + периодическую отправку своей позиции
 *     на сервер (нужна для маркеров группы на Xaero-картах);
 *  3. инициализацию интеграции с Xaero (рефлексия, только если моды стоят).
 *
 * В одиночной игре этот же прокси поднимает и встроенный сервер —
 * серверная логика обрабатывается ServerProxy'ом integrated server'а.
 */
@Mod.EventBusSubscriber(value = Dist.CLIENT, modid = TroppdaConstants.MODID)
public class ClientProxy extends CommonProxy {

    /** Счётчик тиков для отправки позиции (раз в 20 тиков = 1 раз в секунду). */
    private static int positionTickCounter = 0;

    @Override
    public void setup() {
        // Регистрация KeyMapping — событие МОД-шины (RegisterKeyMappingsEvent).
        FMLJavaModLoadingContext.get().getModEventBus()
                .addListener(this::onRegisterKeys);

        // Тик клиента — FORGE-шина.
        MinecraftForge.EVENT_BUS.addListener(this::onClientTick);

        // Xaero-интеграция: мягкое определение модов через рефлексию.
        XaeroIntegration.init();
    }

    private void onRegisterKeys(RegisterKeyMappingsEvent event) {
        event.register(KeyBindings.OPEN_PDA);
    }

    private void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        // Клавиша "P": открыть/переоткрыть ПДА.
        while (KeyBindings.OPEN_PDA.consumeClick()) {
            mc.setScreen(new PdaScreen());
        }

        // Раз в секунду шлём свою позицию, если состоим в группе —
        // сервер раздаст её остальным участникам для Xaero-маркеров.
        if (++positionTickCounter >= 20) {
            positionTickCounter = 0;
            LocalPlayer player = mc.player;
            if (ClientDataCache.hasGroup()) {
                BlockPos pos = player.blockPosition();
                PacketHandler.CHANNEL.sendToServer(
                        new C2SGroupPositionPacket(pos.getX(), pos.getY(), pos.getZ()));
            }
        }
    }
}
