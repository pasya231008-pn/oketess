package com.fauzhan.evertale;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class EverTaleAutoFishingClient implements ClientModInitializer {
    public static final String MOD_ID = "evertale_autofishing";
    private static boolean enabled = false;
    private static boolean pendingClick = false;
    private static int cooldown = 0;

    // state minigame
    private static boolean barValid = false;
    private static int fishIdx = 0;
    private static int centerX2 = 0;
    private static int tick = 0;
    private static int lastBarTick = -100;
    private static boolean modHoldingShift = false;
    private static int debugCount = 0;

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
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!enabled) return;

            String text = message.getString().toUpperCase();
            if (text.contains("IKAN MENYAMBAR") || text.contains("KLIK KANAN SEKARANG")) {
                pendingClick = true;
                return;
            }

            if (overlay) {
                parseBar(message);
            }
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            tick++;

            while (TOGGLE_KEY.consumeClick()) {
                enabled = !enabled;
                pendingClick = false;
                barValid = false;
                debugCount = 0;
                releaseShift(client);
                if (client.player != null) {
                    String state = enabled ? "ON" : "OFF";
                    client.player.sendSystemMessage(
                            Component.literal("[EverTale Fishing Assistant] " + state)
                    );
                }
            }

            if (cooldown > 0) cooldown--;

            // klik kanan saat ikan menyambar
            if (enabled && pendingClick && cooldown == 0
                    && client.player != null && client.gameMode != null) {
                pendingClick = false;
                cooldown = 40;
                client.gameMode.useItem(client.player, InteractionHand.MAIN_HAND);
                client.player.swing(InteractionHand.MAIN_HAND);
            }

            // minigame: kejar kotak ikan dengan zona hijau
            boolean active = enabled && barValid && (tick - lastBarTick) <= 10;
            if (active) {
                int f2 = fishIdx * 2;
                if (f2 > centerX2) {
                    setShift(client, true);   // zona geser ke kanan
                } else if (f2 < centerX2) {
                    setShift(client, false);  // zona geser ke kiri
                }
            } else {
                releaseShift(client);
            }
        });
    }

    private static void setShift(Minecraft client, boolean down) {
        client.options.keyShift.setDown(down);
        modHoldingShift = down;
    }

    private static void releaseShift(Minecraft client) {
        if (modHoldingShift) {
            client.options.keyShift.setDown(false);
            modHoldingShift = false;
        }
    }

    private static void parseBar(Component message) {
        List<Integer> colors = new ArrayList<>();
        List<Integer> codes = new ArrayList<>();

        message.visit((style, str) -> {
            TextColor tc = style.getColor();
            int rgb = tc == null ? 0xFFFFFF : tc.getValue();
            str.codePoints().forEach(cp -> {
                if (Character.isWhitespace(cp) || Character.isLetterOrDigit(cp)
                        || cp == '%' || cp == '[' || cp == ']') return;
                colors.add(rgb);
                codes.add(cp);
            });
            return Optional.empty();
        }, Style.EMPTY);

        int fish = -1;
        boolean fishWhite = false;
        int minG = Integer.MAX_VALUE;
        int maxG = -1;

        for (int i = 0; i < colors.size(); i++) {
            int c = colors.get(i);
            int r = (c >> 16) & 0xFF;
            int g = (c >> 8) & 0xFF;
            int b = c & 0xFF;
            boolean green = g >= 0x80 && g > r + 0x30 && g > b + 0x30;
            boolean white = r >= 0xE0 && g >= 0xE0 && b >= 0xE0;
            boolean red = r >= 0xC0 && g < 0x90 && b < 0x90;
            if (green) {
                minG = Math.min(minG, i);
                maxG = Math.max(maxG, i);
            } else if (white || red) {
                fish = i;
                fishWhite = white;
            }
        }

        if (colors.size() >= 10 && fish >= 0 && maxG >= 0) {
            int lo = minG;
            int hi = maxG;
            if (fishWhite) {
                lo = Math.min(lo, fish);
                hi = Math.max(hi, fish);
            }
            fishIdx = fish;
            centerX2 = lo + hi;
            barValid = true;
            lastBarTick = tick;
        } else if (message.getString().contains("%") && debugCount < 3) {
            // bar tidak terbaca: tampilkan data mentah untuk diagnosa
            debugCount++;
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                StringBuilder sb = new StringBuilder("[DEBUG] ");
                for (int i = 0; i < Math.min(colors.size(), 40); i++) {
                    sb.append(codes.get(i)).append(':')
                      .append(Integer.toHexString(colors.get(i))).append(' ');
                }
                mc.player.sendSystemMessage(Component.literal(sb.toString()));
            }
        }
    }

    public static boolean isEnabled() {
        return enabled;
    }
                }
