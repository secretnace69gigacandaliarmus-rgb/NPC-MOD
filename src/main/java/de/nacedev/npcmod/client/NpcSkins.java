package de.nacedev.npcmod.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import de.nacedev.npcmod.NpcMod;
import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.entity.NpcSettings;
import de.nacedev.npcmod.util.SkinSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Laedt NPC-Skins im Hintergrund (Bild-Link, HTML-Code, Spielername, data:-Bild, lokale Datei),
 * wandelt alte 64x32-Skins um, erkennt schmale Arme und haelt die Texturen im Speicher und auf der Platte.
 */
public final class NpcSkins {
    private NpcSkins() {}

    public enum State { LOADING, READY, FAILED }

    public static final class Entry {
        public volatile State state = State.LOADING;
        @Nullable
        public volatile ResourceLocation texture;
        public volatile boolean slim;
        public volatile String error = "";
        public volatile String info = "";
    }

    private static final int MAX_BYTES = 4 * 1024 * 1024;
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Minecraft-NPC-Mod/1.0";
    private static final Map<String, Entry> CACHE = new ConcurrentHashMap<>();
    private static final ExecutorService POOL = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "NPC-Skin-Loader");
        t.setDaemon(true);
        return t;
    });

    // ------------------------------------------------------------------ Abfragen beim Rendern

    @Nullable
    public static Entry entry(String source) {
        if (source == null || source.isBlank()) return null;
        return CACHE.computeIfAbsent(source, s -> {
            Entry e = new Entry();
            POOL.execute(() -> load(s, e));
            return e;
        });
    }

    public static ResourceLocation texture(NpcEntity npc) {
        Entry e = entry(npc.getSkinSource());
        if (e != null && e.state == State.READY && e.texture != null) return e.texture;
        ResourceLocation def = DefaultPlayerSkin.getDefaultSkin(npc.getUUID());
        // Standard-Skin passend zum eingestellten Modell (schmal/breit)
        int model = npc.getSkinModel();
        if (model == NpcSettings.MODEL_SLIM && def.getPath().contains("/wide/")) {
            return new ResourceLocation(def.getNamespace(), def.getPath().replace("/wide/", "/slim/"));
        }
        if (model == NpcSettings.MODEL_CLASSIC && def.getPath().contains("/slim/")) {
            return new ResourceLocation(def.getNamespace(), def.getPath().replace("/slim/", "/wide/"));
        }
        return def;
    }

    public static boolean slim(NpcEntity npc) {
        int model = npc.getSkinModel();
        if (model == NpcSettings.MODEL_SLIM) return true;
        if (model == NpcSettings.MODEL_CLASSIC) return false;
        Entry e = entry(npc.getSkinSource());
        if (e != null && e.state == State.READY) return e.slim;
        return "slim".equals(DefaultPlayerSkin.getSkinModelName(npc.getUUID()));
    }

    /** Skin neu laden (z.B. wenn sich das Bild hinter dem Link geaendert hat). */
    public static void reload(String source) {
        Entry old = CACHE.remove(source);
        try {
            Files.deleteIfExists(cacheFile(source).toPath());
        } catch (IOException | RuntimeException ignored) {
        }
        if (old != null && old.texture != null) {
            ResourceLocation tex = old.texture;
            Minecraft.getInstance().execute(() -> Minecraft.getInstance().getTextureManager().release(tex));
        }
    }

    // ------------------------------------------------------------------ Laden

    private static void load(String source, Entry e) {
        try {
            SkinSource.Parsed p = SkinSource.parse(source);
            byte[] png;
            Boolean slimHint = null;
            switch (p.kind()) {
                case URL -> png = cachedOrDownload(source, p.value());
                case DATA -> png = Base64.getMimeDecoder().decode(p.value().replace('-', '+').replace('_', '/'));
                case FILE -> {
                    File f = new File(skinFolder(), p.value());
                    if (!f.isFile()) throw new IOException("Datei nicht gefunden: npcskins/" + p.value());
                    png = Files.readAllBytes(f.toPath());
                }
                case PLAYER -> {
                    String[] skin = playerSkin(p.value());
                    if (skin[0] == null) {
                        // Spieler ohne eigenen Skin: Standard-Skin passend zu seiner UUID
                        UUID id = UUID.fromString(skin[2]);
                        e.texture = DefaultPlayerSkin.getDefaultSkin(id);
                        e.slim = "slim".equals(DefaultPlayerSkin.getSkinModelName(id));
                        e.info = "Standard-Skin von " + p.value();
                        e.state = State.READY;
                        return;
                    }
                    png = cachedOrDownload(source, skin[0]);
                    slimHint = "auto".equals(skin[1]) ? null : "slim".equals(skin[1]);
                    e.info = "Skin von " + p.value();
                }
                case DEFAULT -> {
                    e.state = State.FAILED;
                    e.error = "Kein Skin angegeben";
                    return;
                }
                default -> throw new IOException(p.value());
            }
            NativeImage img = NativeImage.read(new ByteArrayInputStream(png));
            int w = img.getWidth();
            int h = img.getHeight();
            if (w < 64 || w % 64 != 0 || (h != w && h * 2 != w) || w > 1024) {
                img.close();
                throw new IOException("Kein Minecraft-Skin (Größe " + w + "x" + h + ", erwartet 64x64 oder 64x32)");
            }
            boolean slim = slimHint != null ? slimHint : h == w && detectSlim(img);
            NativeImage processed = processSkin(img);
            ResourceLocation rl = new ResourceLocation(NpcMod.MODID, "npc_skins/" + sha1(source));
            Minecraft.getInstance().execute(() -> {
                Minecraft.getInstance().getTextureManager().register(rl, new DynamicTexture(processed));
                e.texture = rl;
                e.slim = slim;
                if (e.info.isEmpty()) e.info = "Geladen (" + w + "x" + h + (slim ? ", schmale Arme" : "") + ")";
                e.state = State.READY;
            });
        } catch (Exception ex) {
            String msg = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
            e.error = msg;
            e.state = State.FAILED;
            NpcMod.LOGGER.warn("NPC-Skin konnte nicht geladen werden ({}): {}", shorten(source), msg);
        }
    }

    private static String shorten(String s) {
        return s.length() > 80 ? s.substring(0, 77) + "..." : s;
    }

    /** Alex-Skins: der 4. Pixel der Armbreite ist durchsichtig. */
    private static boolean detectSlim(NativeImage img) {
        int s = img.getWidth() / 64;
        for (int y = 20 * s; y < 32 * s; y++) {
            for (int x = 54 * s; x < 56 * s; x++) {
                if (((img.getPixelRGBA(x, y) >> 24) & 0xFF) != 0) return false;
            }
        }
        return true;
    }

    /** Wie Minecraft: alte 64x32-Skins auf 64x64 erweitern, untere Schicht undurchsichtig machen. */
    private static NativeImage processSkin(NativeImage image) {
        int s = image.getWidth() / 64;
        boolean legacy = image.getHeight() * 2 == image.getWidth();
        if (legacy) {
            NativeImage n = new NativeImage(64 * s, 64 * s, true);
            n.copyFrom(image);
            image.close();
            image = n;
            n.fillRect(0, 32 * s, 64 * s, 32 * s, 0);
            n.copyRect(4 * s, 16 * s, 16 * s, 32 * s, 4 * s, 4 * s, true, false);
            n.copyRect(8 * s, 16 * s, 16 * s, 32 * s, 4 * s, 4 * s, true, false);
            n.copyRect(0, 20 * s, 24 * s, 32 * s, 4 * s, 12 * s, true, false);
            n.copyRect(4 * s, 20 * s, 16 * s, 32 * s, 4 * s, 12 * s, true, false);
            n.copyRect(8 * s, 20 * s, 8 * s, 32 * s, 4 * s, 12 * s, true, false);
            n.copyRect(12 * s, 20 * s, 16 * s, 32 * s, 4 * s, 12 * s, true, false);
            n.copyRect(44 * s, 16 * s, -8 * s, 32 * s, 4 * s, 4 * s, true, false);
            n.copyRect(48 * s, 16 * s, -8 * s, 32 * s, 4 * s, 4 * s, true, false);
            n.copyRect(40 * s, 20 * s, 0, 32 * s, 4 * s, 12 * s, true, false);
            n.copyRect(44 * s, 20 * s, -8 * s, 32 * s, 4 * s, 12 * s, true, false);
            n.copyRect(48 * s, 20 * s, -16 * s, 32 * s, 4 * s, 12 * s, true, false);
            n.copyRect(52 * s, 20 * s, -8 * s, 32 * s, 4 * s, 12 * s, true, false);
        }
        setNoAlpha(image, 0, 0, 32 * s, 16 * s);
        if (legacy) doNotchTransparencyHack(image, 32 * s, 0, 64 * s, 32 * s);
        setNoAlpha(image, 0, 16 * s, 64 * s, 32 * s);
        setNoAlpha(image, 16 * s, 48 * s, 48 * s, 64 * s);
        return image;
    }

    private static void setNoAlpha(NativeImage img, int x0, int y0, int x1, int y1) {
        for (int x = x0; x < x1; x++) {
            for (int y = y0; y < y1; y++) img.setPixelRGBA(x, y, img.getPixelRGBA(x, y) | 0xFF000000);
        }
    }

    private static void doNotchTransparencyHack(NativeImage img, int x0, int y0, int x1, int y1) {
        for (int x = x0; x < x1; x++) {
            for (int y = y0; y < y1; y++) {
                if (((img.getPixelRGBA(x, y) >> 24) & 0xFF) < 128) return;
            }
        }
        for (int x = x0; x < x1; x++) {
            for (int y = y0; y < y1; y++) img.setPixelRGBA(x, y, img.getPixelRGBA(x, y) & 0x00FFFFFF);
        }
    }

    // ------------------------------------------------------------------ Netzwerk & Dateien

    public static File skinFolder() {
        File f = new File(Minecraft.getInstance().gameDirectory, "npcskins");
        if (!f.exists()) f.mkdirs();
        return f;
    }

    private static File cacheFile(String source) {
        File dir = new File(Minecraft.getInstance().gameDirectory, "npcmod/skin-cache");
        return new File(dir, sha1(source) + ".png");
    }

    private static byte[] cachedOrDownload(String source, String url) throws IOException {
        File cache = cacheFile(source);
        if (cache.isFile() && System.currentTimeMillis() - cache.lastModified() < 7L * 24 * 3600 * 1000) {
            return Files.readAllBytes(cache.toPath());
        }
        byte[] data = http(url, MAX_BYTES, 0);
        try {
            cache.getParentFile().mkdirs();
            Files.write(cache.toPath(), data);
        } catch (IOException ignored) {
        }
        return data;
    }

    private static byte[] http(String url, int max, int redirects) throws IOException {
        if (redirects > 5) throw new IOException("Zu viele Weiterleitungen");
        HttpURLConnection c = (HttpURLConnection) URI.create(url).toURL().openConnection(Minecraft.getInstance().getProxy());
        c.setConnectTimeout(8000);
        c.setReadTimeout(12000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", USER_AGENT);
        c.setRequestProperty("Accept", "image/png,image/*;q=0.9,application/json;q=0.8,*/*;q=0.5");
        int code = c.getResponseCode();
        if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
            String loc = c.getHeaderField("Location");
            c.disconnect();
            if (loc == null) throw new IOException("Weiterleitung ohne Ziel");
            return http(URI.create(url).resolve(loc).toString(), max, redirects + 1);
        }
        if (code == 204 || code == 404) throw new IOException("Nicht gefunden (HTTP " + code + ")");
        if (code / 100 != 2) throw new IOException("Server antwortet mit HTTP " + code);
        try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > max) throw new IOException("Datei zu groß");
            }
            return out.toByteArray();
        } finally {
            c.disconnect();
        }
    }

    private static String httpString(String url) throws IOException {
        return new String(http(url, 256 * 1024, 0), StandardCharsets.UTF_8);
    }

    /** [Skin-URL oder null, "slim"/"classic", UUID] eines Spielers. */
    private static String[] playerSkin(String name) throws IOException {
        String uuid = null;
        try {
            JsonObject o = JsonParser.parseString(httpString("https://api.mojang.com/users/profiles/minecraft/" + name)).getAsJsonObject();
            uuid = o.get("id").getAsString();
        } catch (IOException | RuntimeException first) {
            try {
                JsonObject o = JsonParser.parseString(httpString("https://api.minecraftservices.com/minecraft/profile/lookup/name/" + name)).getAsJsonObject();
                uuid = o.get("id").getAsString();
            } catch (IOException | RuntimeException second) {
                // Letzter Versuch ueber einen bekannten Skin-Dienst
                return new String[]{"https://mc-heads.net/skin/" + name, "auto", new UUID(0L, 0L).toString()};
            }
        }
        String dashed = uuid.length() == 32 ? uuid.replaceFirst("(\\w{8})(\\w{4})(\\w{4})(\\w{4})(\\w{12})", "$1-$2-$3-$4-$5") : uuid;
        JsonObject prof = JsonParser.parseString(httpString("https://sessionserver.mojang.com/session/minecraft/profile/" + uuid)).getAsJsonObject();
        if (prof.has("properties")) {
            for (JsonElement el : prof.getAsJsonArray("properties")) {
                JsonObject po = el.getAsJsonObject();
                if (!"textures".equals(po.get("name").getAsString())) continue;
                String decoded = new String(Base64.getDecoder().decode(po.get("value").getAsString()), StandardCharsets.UTF_8);
                JsonObject textures = JsonParser.parseString(decoded).getAsJsonObject().getAsJsonObject("textures");
                if (textures == null || !textures.has("SKIN")) return new String[]{null, "classic", dashed};
                JsonObject skin = textures.getAsJsonObject("SKIN");
                boolean slim = skin.has("metadata") && skin.getAsJsonObject("metadata").has("model")
                        && "slim".equals(skin.getAsJsonObject("metadata").get("model").getAsString());
                return new String[]{skin.get("url").getAsString(), slim ? "slim" : "classic", dashed};
            }
        }
        return new String[]{null, "classic", dashed};
    }

    private static String sha1(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] d = md.digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }
}
