package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.mojang.authlib.properties.Property;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.awt.image.BufferedImage;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [suspects] A player's colours as a witness sees them from a way off: the main colour of the shirt on its skin, as the
 * nearest dye ("wears blue"). Read once a session from the skin the game already publishes for the player (its texture
 * address in the player's profile), off the server thread; a server with no way out, or a skin it can't read, simply has
 * no colour for it (a witness then says nothing of colour, never anything wrong). Dyed leather worn says more, and first
 * (PlayerCases.factsOf).
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class PlayerLooks {

    private PlayerLooks() {}

    /** By player: its shirt's dye, or -1 when it could not be read. */
    private static final Map<UUID, Integer> SHIRT = new ConcurrentHashMap<>();

    /** The shirt's dye, or -1 (not read, or not readable). */
    public static int colour(UUID player) {
        Integer c = SHIRT.get(player);
        return c == null ? -1 : c;
    }

    /** Tests and the stage: a player's shirt colour set by hand. */
    public static void setForTests(UUID player, int dye) {
        if (dye < 0) SHIRT.remove(player); else SHIRT.put(player, dye);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) read(p);
    }

    static void read(ServerPlayer p) {
        if (SHIRT.containsKey(p.getUUID())) return;
        String url = null;
        try {
            for (Property prop : p.getGameProfile().getProperties().get("textures")) {
                String json = new String(Base64.getDecoder().decode(prop.value()), java.nio.charset.StandardCharsets.UTF_8);
                var o = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
                var skin = o.getAsJsonObject("textures").getAsJsonObject("SKIN");
                if (skin != null && skin.has("url")) url = skin.get("url").getAsString();
            }
        } catch (RuntimeException ignored) {
            return;
        }
        if (url == null || !url.startsWith("http")) return;
        UUID id = p.getUUID();
        String at = url.replace("http://", "https://");
        Thread t = new Thread(() -> {
            try {
                var client = java.net.http.HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(5)).build();
                var req = java.net.http.HttpRequest.newBuilder(java.net.URI.create(at)).timeout(java.time.Duration.ofSeconds(8)).GET().build();
                byte[] png = client.send(req, java.net.http.HttpResponse.BodyHandlers.ofByteArray()).body();
                BufferedImage img = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(png));
                if (img == null || img.getWidth() < 64) return;
                SHIRT.put(id, shirt(img));
            } catch (Exception ignored) {
                // no colour, then: a witness says nothing of it
            }
        }, "mca-skin-colour");
        t.setDaemon(true);
        t.start();
    }

    /** The torso's front (the skin's own layout), averaged, as the nearest dye. */
    static int shirt(BufferedImage img) {
        long r = 0, g = 0, b = 0, n = 0;
        for (int x = 20; x < 28; x++) {
            for (int y = 20; y < 32; y++) {
                int argb = img.getRGB(x, y);
                if ((argb >>> 24) < 128) continue;
                r += (argb >> 16) & 255;
                g += (argb >> 8) & 255;
                b += argb & 255;
                n++;
            }
        }
        if (n == 0) return -1;
        return PlayerCases.nearestDye((int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n));
    }
}
