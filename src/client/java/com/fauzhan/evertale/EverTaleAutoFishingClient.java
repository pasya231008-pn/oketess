
package com.fauzhan.evertale;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class EverTaleAutoFishingClient implements ClientModInitializer {
    private static final String MOD_ID = "evertale_autofishing";
    private static boolean enabled = false;

    private static final KeyMapping.Category CATEGORY =
            KeyMapping.Category.register(
                    Identifier.fromNamespaceAndPath(MOD_ID, "controls")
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
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (TOGGLE_KEY.consumeClick()) {
                enabled = !enabled;

                if (client.player != null) {
                    String state = enabled ? "ON" : "OFF";
                    client.player.sendSystemMessage(
                            Component.literal(
                                    "[EverTale Fishing Assistant] " + state
                            )
                    );
                }
            }
        });
    }

    public static boolean isEnabled() {
        return enabled;
    }
}
