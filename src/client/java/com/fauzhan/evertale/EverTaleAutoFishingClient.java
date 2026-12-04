package com.fauzhan.evertale;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;

public final class EverTaleAutoFishingClient implements ClientModInitializer {
    public static final String MOD_ID = "evertale_autofishing";
    private static boolean enabled = false;
    private static boolean pendingClick = false;
    private static int cooldown = 0;

    private static final KeyMapping.Category CATEGORY =
            KeyMapping.Category.register(
                    Identifier.fromNamespaceAndPath(MOD_ID, "control")
            );

    private static final KeyMapping TOGGLE_KEY =
            KeyMappingHelper.registerKeyMapping(
                    new KeyMapping(
                            "key.evertale_autofishing.toggle",
                            InputConstants.Type.KEYSYM,
                            InputConstants.KEY_F8,
                            CATEGORY
                    )
            );

    @Override
    public void onInitializeClient() {
        // Baca pesan dari server (action bar dan chat)
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!enabled) return;
            String text = message.getString().toUpperCase();
            if (text.contains("IKAN MENYAMBAR") || text.contains("KLIK KANAN SEKARANG")) {
                pendingClick = true;
            }
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (TOGGLE_KEY.consumeClick()) {
                enabled = !enabled;
                pendingClick = false;
                if (client.player != null) {
                    String state = enabled ? "ON" : "OFF";
                    client.player.sendSystemMessage(
                            Component.literal("[EverTale Fishing Assistant] " + state)
                    );
                }
            }

            if (cooldown > 0) cooldown--;

            if (enabled && pendingClick && cooldown == 0
                    && client.player != null && client.gameMode != null) {
                pendingClick = false;
                cooldown = 40; // jeda 2 detik biar tidak klik dua kali
                client.gameMode.useItem(client.player, InteractionHand.MAIN_HAND);
                client.player.swing(InteractionHand.MAIN_HAND);
            }
        });
    }

    public static boolean isEnabled() {
        return enabled;
    }
}
