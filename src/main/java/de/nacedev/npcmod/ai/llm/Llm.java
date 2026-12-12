package de.nacedev.npcmod.ai.llm;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.nacedev.npcmod.NpcConfig;
import de.nacedev.npcmod.NpcMod;
import de.nacedev.npcmod.entity.NpcEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Verbindung zu einem Sprachmodell (OpenAI-kompatible Chat-Schnittstelle, z.B. Ollama lokal auf dem eigenen PC).
 * Damit formulieren die NPCs ihre Saetze selbst und denken ueber ihre Lage nach. Ist kein Modell erreichbar,
 * passiert nichts Schlimmes: die NPCs reden dann wie vorher, und Operatoren bekommen einmal einen Hinweis.
 */
@Mod.EventBusSubscriber(modid = NpcMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class Llm {
    private static final Logger LOG = com.mojang.logging.LogUtils.getLogger();
    public static final String TEST_TAG = "npcmod_llm_test";
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).version(HttpClient.Version.HTTP_1_1).build();
    private static final AtomicInteger IN_FLIGHT = new AtomicInteger();
    public static final AtomicLong REQUESTS = new AtomicLong();
    public static final AtomicLong ANSWERS = new AtomicLong();
    public static final AtomicLong FAILED = new AtomicLong();
    private static volatile long downUntil;
    private static volatile int failures;
    private static volatile boolean everWorked;
    private static volatile boolean hinted;
    public static volatile String lastError = "";
    public static volatile long lastMillis;
    @Nullable
    private static volatile MinecraftServer server;

    private Llm() {}

    public record Msg(String role, String content) {
        public static Msg system(String c) {
            return new Msg("system", c);
        }

        public static Msg user(String c) {
            return new Msg("user", c);
        }

        public static Msg assistant(String c) {
            return new Msg("assistant", c);
        }
    }

    @SubscribeEvent
    public static void onStarted(ServerStartedEvent event) {
        server = event.getServer();
        downUntil = 0L;
        failures = 0;
        hinted = false;
    }

    @SubscribeEvent
    public static void onStopping(ServerStoppingEvent event) {
        server = null;
    }

    @Nullable
    public static MinecraftServer server() {
        return server;
    }

    /** Nur fuer Tests: andere Adresse/Modell (z.B. ein Test-Server im Spiel selbst). */
    @Nullable
    public static volatile String testUrl;
    @Nullable
    public static volatile String testModel;

    static String url() {
        String t = testUrl;
        return t != null ? t : NpcConfig.llmUrl();
    }

    static String model() {
        String t = testModel;
        return t != null ? t : NpcConfig.llmModel();
    }

    /** Darf dieser NPC gerade das Sprachmodell benutzen? */
    public static boolean usableFor(NpcEntity npc) {
        MinecraftServer s = server;
        if (s == null) return false;
        // In den automatischen Tests nur markierte NPCs (damit alle anderen Tests gleich ablaufen)
        boolean test = s instanceof net.minecraft.gametest.framework.GameTestServer || NpcConfig.llmTestOnly();
        if (test && !npc.getTags().contains(TEST_TAG)) return false;
        if (!test && !NpcConfig.llm()) return false;
        return System.currentTimeMillis() >= downUntil;
    }

    /** Nur fuer Tests: Fehlerzaehler zuruecksetzen. */
    public static void resetForTest() {
        downUntil = 0L;
        failures = 0;
    }

    public static boolean busy() {
        return IN_FLIGHT.get() >= NpcConfig.llmParallel();
    }

    public static boolean working() {
        return everWorked && System.currentTimeMillis() >= downUntil;
    }

    public static String state() {
        if (!NpcConfig.llm()) return "aus (Config)";
        if (System.currentTimeMillis() < downUntil) return "nicht erreichbar" + (lastError.isEmpty() ? "" : " (" + lastError + ")");
        if (everWorked) return "verbunden: " + model() + " (" + ANSWERS.get() + " Antworten, zuletzt " + lastMillis + " ms)";
        return "noch nicht benutzt (" + model() + ")";
    }

    /**
     * Fragt das Modell. Das Ergebnis kommt spaeter (auf einem anderen Thread!) - zum Weiterverarbeiten im Spiel
     * {@link #onServer} benutzen.
     */
    public static CompletableFuture<String> chat(List<Msg> messages, int maxTokens, float temperature, boolean json) {
        if (IN_FLIGHT.incrementAndGet() > NpcConfig.llmParallel()) {
            IN_FLIGHT.decrementAndGet();
            return CompletableFuture.failedFuture(new IllegalStateException("beschäftigt"));
        }
        JsonObject body = new JsonObject();
        body.addProperty("model", model());
        JsonArray arr = new JsonArray();
        for (Msg m : messages) {
            JsonObject o = new JsonObject();
            o.addProperty("role", m.role());
            o.addProperty("content", m.content());
            arr.add(o);
        }
        body.add("messages", arr);
        body.addProperty("temperature", temperature);
        body.addProperty("max_tokens", maxTokens);
        body.addProperty("stream", false);
        if (json) {
            JsonObject rf = new JsonObject();
            rf.addProperty("type", "json_object");
            body.add("response_format", rf);
        }
        HttpRequest.Builder rb;
        try {
            rb = HttpRequest.newBuilder(URI.create(url())).timeout(Duration.ofSeconds(90))
                    .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8));
        } catch (IllegalArgumentException e) {
            IN_FLIGHT.decrementAndGet();
            fail("ungültige Adresse", false);
            return CompletableFuture.failedFuture(e);
        }
        String key = NpcConfig.llmKey();
        if (!key.isBlank()) rb.header("Authorization", "Bearer " + key.trim());
        REQUESTS.incrementAndGet();
        long t0 = System.currentTimeMillis();
        return HTTP.sendAsync(rb.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)).handle((resp, err) -> {
            IN_FLIGHT.decrementAndGet();
            if (err != null) {
                fail(shortError(err), true);
                throw new CompletionException(err);
            }
            if (resp.statusCode() != 200) {
                String b = resp.body() == null ? "" : resp.body();
                boolean missing = resp.statusCode() == 404 && b.toLowerCase(java.util.Locale.ROOT).contains("not found");
                fail(missing ? "Modell " + model() + " fehlt (ollama pull " + model() + ")" : "HTTP " + resp.statusCode(), true);
                throw new CompletionException(new IllegalStateException("HTTP " + resp.statusCode() + ": " + cut(b, 200)));
            }
            String text = parse(resp.body());
            if (text == null) {
                FAILED.incrementAndGet();
                throw new CompletionException(new IllegalStateException("leere Antwort"));
            }
            lastMillis = System.currentTimeMillis() - t0;
            ANSWERS.incrementAndGet();
            failures = 0;
            if (!everWorked) {
                everWorked = true;
                LOG.info("[NPC-Mod] Sprachmodell verbunden: {} ({} ms)", model(), lastMillis);
            }
            return text;
        });
    }

    @Nullable
    private static String parse(String body) {
        try {
            JsonObject o = JsonParser.parseString(body).getAsJsonObject();
            JsonArray choices = o.getAsJsonArray("choices");
            if (choices == null || choices.isEmpty()) return null;
            JsonObject msg = choices.get(0).getAsJsonObject().getAsJsonObject("message");
            if (msg == null) return null;
            JsonElement c = msg.get("content");
            if (c == null || c.isJsonNull()) return null;
            String s = c.getAsString();
            // Denk-Modelle (z.B. qwen3, deepseek-r1) schreiben erst ihre Ueberlegungen - die gehoeren nicht in den Chat
            s = s.replaceAll("(?s)<think>.*?</think>", "");
            int open = s.indexOf("<think>");
            if (open >= 0) s = s.substring(0, open);
            s = s.trim();
            return s.isEmpty() ? null : s;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String shortError(Throwable t) {
        Throwable c = t;
        for (int i = 0; i < 10 && c != null; i++) {
            if (c instanceof java.net.ConnectException || c instanceof java.nio.channels.ClosedChannelException
                    || c instanceof java.net.http.HttpConnectTimeoutException || c instanceof java.net.UnknownHostException) {
                return "keine Verbindung zu " + url();
            }
            if (c instanceof java.net.http.HttpTimeoutException || c instanceof java.util.concurrent.TimeoutException) return "Zeitüberschreitung";
            if (c.getCause() == c) break;
            c = c.getCause();
        }
        Throwable root = t;
        while (root.getCause() != null && root.getCause() != root) root = root.getCause();
        return root.getClass().getSimpleName();
    }

    private static void fail(String why, boolean backoff) {
        FAILED.incrementAndGet();
        lastError = why;
        int f = ++failures;
        if (backoff) {
            long wait = everWorked ? Math.min(120_000L, 5_000L << Math.min(5, f - 1)) : Math.min(300_000L, 15_000L << Math.min(4, f - 1));
            downUntil = System.currentTimeMillis() + wait;
        } else {
            downUntil = System.currentTimeMillis() + 600_000L;
        }
        if (!hinted && (!everWorked || why.contains("fehlt"))) {
            hinted = true;
            LOG.info("[NPC-Mod] Sprachmodell nicht erreichbar ({}). NPCs reden ohne eigene Worte weiter.", why);
            onServer(() -> {
                MinecraftServer s = server;
                if (s == null) return;
                Component msg = Component.literal("[NPC-Mod] ").withStyle(ChatFormatting.GOLD)
                        .append(Component.literal("Kein Sprachmodell erreichbar (" + why + "). Für eigene Worte und Gedanken der NPCs: "
                                + "Ollama installieren (ollama.com) und \"ollama pull " + model() + "\" ausführen. "
                                + "Abschalten/ändern: config/npcmod-common.toml [ki].").withStyle(ChatFormatting.GRAY));
                for (ServerPlayer p : s.getPlayerList().getPlayers()) {
                    // Operatoren - und im Einzelspieler immer der Spieler selbst (auch ohne Cheats)
                    if (s.getPlayerList().isOp(p.getGameProfile()) || s.isSingleplayerOwner(p.getGameProfile())) p.sendSystemMessage(msg);
                }
            });
        }
    }

    /** Etwas im Spiel-Thread ausfuehren (Antworten kommen auf einem anderen Thread an). */
    public static void onServer(Runnable r) {
        MinecraftServer s = server;
        if (s != null && !s.isStopped()) s.execute(r);
    }

    static String cut(String s, int n) {
        return s.length() <= n ? s : s.substring(0, n);
    }
}
