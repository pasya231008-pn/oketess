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

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class EverTaleAutoFishingClient implements ClientModInitializer {
    public static final String MOD_ID = "evertale_autofishing";
    private static boolean enabled = false;
    private static boolean pendingClick = false;
    private static int cooldown = 0;

    // auto sell
    private static boolean pendingSell = false;
    private static int sellCooldown = 0;

    private static boolean barValid = false;
    private static int fishIdx = 0;
    private static int centerX2 = 0;
    private static int tick = 0;
    private static int lastBarTick = -100;
    private static boolean modHoldingShift = false;
    private static int debugCount = 0;

    private static Field overlayField = null;
    private static boolean overlayLookupDone = false;
    private static boolean fieldWarned = false;
    private static Component lastBite = null;

    // baca riwayat chat
    private static Field chatListField = null;
    private static Object chatObj = null;
    private static boolean chatLookupDone = false;
    private static boolean chatWarned = false;
    private static Object lastChatHead = null;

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

            if (text.contains("INVENTORI PENUH")) {
                pendingSell = true;
                return;
            }
            if (text.contains("IKAN MENYAMBAR") || text.contains("KLIK KANAN")) {
                pendingClick = true;
                return;
            }
            if (overlay) parseBar(message);
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            tick++;

            while (TOGGLE_KEY.consumeClick()) {
                enabled = !enabled;
                pendingClick = false;
                pendingSell = false;
                barValid = false;
                debugCount = 0;
                fieldWarned = false;
                chatWarned = false;
                lastChatHead = null;
                releaseShift(client);
                if (client.player != null) {
                    String state = enabled ? "ON" : "OFF";
                    client.player.sendSystemMessage(
                            Component.literal("[EverTale Fishing Assistant] " + state)
                    );
                }
            }

            if (cooldown > 0) cooldown--;
            if (sellCooldown > 0) sellCooldown--;

            if (enabled) pollChat(client);

            // auto /fish sellall saat inventory penuh
            if (pendingSell) {
                pendingSell = false;
                if (enabled && sellCooldown == 0
                        && client.player != null && client.player.connection != null) {
                    sellCooldown = 100; // jeda 5 detik
                    client.player.connection.sendCommand("fish sellall");
                    client.player.sendSystemMessage(
                            Component.literal("[EverTale Fishing Assistant] kirim /fish sellall")
                    );
                }
            }

            if (enabled) {
                Component overlay = getOverlay(client);
                if (overlay != null) {
                    String t = overlay.getString().toUpperCase();
                    if (t.contains("IKAN MENYAMBAR") || t.contains("KLIK KANAN")) {
                        if (overlay != lastBite) {
                            lastBite = overlay;
                            pendingClick = true;
                        }
                    } else {
                        parseBar(overlay);
                    }
                }
            }

            if (enabled && pendingClick && cooldown == 0
                    && client.player != null && client.gameMode != null) {
                pendingClick = false;
                cooldown = 40;
                client.gameMode.useItem(client.player, InteractionHand.MAIN_HAND);
                client.player.swing(InteractionHand.MAIN_HAND);
            }

            boolean active = enabled && barValid && (tick - lastBarTick) <= 10;
            if (active) {
                int f2 = fishIdx * 2;
                if (f2 > centerX2) {
                    setShift(client, true);
                } else if (f2 < centerX2) {
                    setShift(client, false);
                }
            } else {
                releaseShift(client);
            }
        });
    }

    // membaca pesan chat baru langsung dari riwayat chat di layar
    private static void pollChat(Minecraft client) {
        try {
            if (client.gui == null) return;
            if (!chatLookupDone) {
                chatLookupDone = true;
                for (Field f : client.gui.getClass().getDeclaredFields()) {
                    if (f.getType().getSimpleName().equals("ChatComponent")) {
                        f.setAccessible(true);
                        chatObj = f.get(client.gui);
                    }
                }
                if (chatObj != null) {
                    for (Field f : chatObj.getClass().getDeclaredFields()) {
                        if (f.getType() == List.class && f.getName().equals("allMessages")) {
                            f.setAccessible(true);
                            chatListField = f;
                        }
                    }
                }
            }
            if (chatListField == null) {
                if (!chatWarned && client.player != null) {
                    chatWarned = true;
                    StringBuilder sb = new StringBuilder("[DEBUG] list chat tidak ketemu: ");
                    if (chatObj != null) {
                        for (Field f : chatObj.getClass().getDeclaredFields()) {
                            if (f.getType() == List.class) sb.append(f.getName()).append(' ');
                        }
                    } else {
                        sb.append("(ChatComponent tidak ketemu)");
                    }
                    client.player.sendSystemMessage(Component.literal(sb.toString()));
                }
                return;
            }
            List<?> list = (List<?>) chatListField.get(chatObj);
            if (list == null || list.isEmpty()) return;
            Object head = list.get(0);
            if (lastChatHead == null) {
                lastChatHead = head; // pesan lama diabaikan
                return;
            }
            if (head == lastChatHead) return;
            for (int i = 0; i < Math.min(list.size(), 20); i++) {
                Object m = list.get(i);
                if (m == lastChatHead) break;
                Component c = messageContent(m);
                if (c != null && c.getString().toUpperCase().contains("INVENTORI PENUH")) {
                    pendingSell = true;
                }
            }
            lastChatHead = head;
        } catch (Throwable t) {
            // abaikan
        }
    }

    private static Component messageContent(Object m) {
        try {
            try {
                Object o = m.getClass().getMethod("content").invoke(m);
                if (o instanceof Component) return (Component) o;
            } catch (NoSuchMethodException e) {
                // lanjut ke cara kedua
            }
            for (Field f : m.getClass().getDeclaredFields()) {
                if (f.getType() == Component.class) {
                    f.setAccessible(true);
                    return (Component) f.get(m);
                }
            }
        } catch (Throwable t) {
            // abaikan
        }
        return null;
    }

    private static Component getOverlay(Minecraft client) {
        try {
            if (client.gui == null) return null;
            if (!overlayLookupDone) {
                overlayLookupDone = true;
                for (Field f : client.gui.getClass().getDeclaredFields()) {
                    if (f.getName().equals("overlayMessageString")) {
                        f.setAccessible(true);
                        overlayField = f;
                    }
                }
            }
            if (overlayField == null) {
                if (!fieldWarned && client.player != null) {
                    fieldWarned = true;
                    StringBuilder sb = new StringBuilder("[DEBUG] field overlay tidak ketemu: ");
                    for (Field f : client.gui.getClass().getDeclaredFields()) {
                        if (f.getType() == Component.class) sb.append(f.getName()).append(' ');
                    }
                    client.player.sendSystemMessage(Component.literal(sb.toString()));
                }
                return null;
            }
            return (Component) overlayField.get(client.gui);
        } catch (Throwable t) {
            return null;
        }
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
        boolean fishInside = false;
        int minG = Integer.MAX_VALUE;
        int maxG = -1;

        for (int i = 0; i < colors.size(); i++) {
            int c = colors.get(i);
            int r = (c >> 16) & 0xFF;
            int g = (c >> 8) & 0xFF;
            int b = c & 0xFF;
            int mx = Math.max(r, Math.max(g, b));
            int mn = Math.min(r, Math.min(g, b));
            boolean green = g >= 0x80 && g > r + 0x30 && g > b + 0x30;
            boolean light = mx >= 0xA0 && (mx - mn) < 0x20;
            boolean red = r >= 0x90 && g < 0x70 && b < 0x70;
            if (green) {
                minG = Math.min(minG, i);
                maxG = Math.max(maxG, i);
            } else if (light || red) {
                fish = i;
                fishInside = light;
            }
        }

        if (colors.size() >= 10 && fish >= 0 && maxG >= 0) {
            int lo = minG;
            int hi = maxG;
            if (fishInside) {
                lo = Math.min(lo, fish);
                hi = Math.max(hi, fish);
            }
            fishIdx = fish;
            centerX2 = lo + hi;
            barValid = true;
            lastBarTick = tick;
        } else if (message.getString().contains("%") && debugCount < 3) {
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
