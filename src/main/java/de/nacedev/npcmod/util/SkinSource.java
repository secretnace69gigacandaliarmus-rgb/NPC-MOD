package de.nacedev.npcmod.util;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Versteht, was im Skin-Feld steht:
 * <ul>
 *   <li>Spielername (z.B. {@code Notch}) - Skin wird von Mojang geladen</li>
 *   <li>Bild-Link (z.B. {@code https://i.imgur.com/abc.png}, auch NameMC-, minecraftskins.com- und imgur-Seiten)</li>
 *   <li>HTML-Code mit {@code <img src="...">} - der Link wird herausgezogen</li>
 *   <li>{@code data:image/png;base64,...} - Bild direkt eingebettet</li>
 *   <li>{@code file:meinskin.png} - Datei aus dem Ordner .minecraft/npcskins</li>
 * </ul>
 */
public final class SkinSource {
    private SkinSource() {}

    public enum Kind { DEFAULT, PLAYER, URL, DATA, FILE, INVALID }

    public record Parsed(Kind kind, String value) {
    }

    private static final Pattern IMG_SRC = Pattern.compile("(?i)\\bsrc\\s*=\\s*([\"'])(.*?)\\1");
    private static final Pattern IMG_SRC_BARE = Pattern.compile("(?i)\\bsrc\\s*=\\s*([^\\s>\"']+)");
    private static final Pattern HREF = Pattern.compile("(?i)\\bhref\\s*=\\s*([\"'])(.*?)\\1");
    private static final Pattern PLAYER = Pattern.compile("[A-Za-z0-9_]{1,16}");
    private static final Pattern NAMEMC_SKIN = Pattern.compile("(?i)^https?://(?:[a-z]{2}\\.)?(?:www\\.)?namemc\\.com/skin/([0-9a-f]{16})");
    private static final Pattern MCSKINS = Pattern.compile("(?i)^https?://(?:www\\.)?minecraftskins\\.com/skin/(\\d+)/");
    private static final Pattern IMGUR_PAGE = Pattern.compile("(?i)^https?://(?:www\\.)?imgur\\.com/([A-Za-z0-9]{5,10})$");
    private static final Pattern FILE_NAME = Pattern.compile("[A-Za-z0-9 _.\\-]{1,80}");

    public static Parsed parse(String raw) {
        if (raw == null) return new Parsed(Kind.DEFAULT, "");
        String s = raw.trim();
        if (s.isEmpty()) return new Parsed(Kind.DEFAULT, "");

        // HTML-Code: Link aus src="..." (oder href="...") holen
        if (s.contains("<") || s.toLowerCase(Locale.ROOT).contains("src=")) {
            String url = null;
            Matcher m = IMG_SRC.matcher(s);
            if (m.find()) url = m.group(2);
            if (url == null) {
                Matcher b = IMG_SRC_BARE.matcher(s);
                if (b.find()) url = b.group(1);
            }
            if (url == null) {
                Matcher h = HREF.matcher(s);
                if (h.find()) url = h.group(2);
            }
            if (url == null || url.contains("<")) return new Parsed(Kind.INVALID, "Im HTML-Code wurde kein Bild (src=\"...\") gefunden");
            return parse(url.replace("&amp;", "&"));
        }

        String lower = s.toLowerCase(Locale.ROOT);
        if (lower.startsWith("data:image")) {
            int comma = s.indexOf(',');
            if (comma < 0 || !lower.substring(0, comma).contains("base64")) return new Parsed(Kind.INVALID, "data:-Bild muss base64 sein");
            return new Parsed(Kind.DATA, s.substring(comma + 1).replaceAll("\\s", ""));
        }
        if (lower.startsWith("file:")) {
            String name = s.substring(5).trim();
            if (name.startsWith("//")) name = name.substring(2);
            if (!FILE_NAME.matcher(name).matches() || name.contains("..")) return new Parsed(Kind.INVALID, "Ungültiger Dateiname");
            if (!name.toLowerCase(Locale.ROOT).endsWith(".png")) name = name + ".png";
            return new Parsed(Kind.FILE, name);
        }
        if (lower.startsWith("http://") || lower.startsWith("https://")) return new Parsed(Kind.URL, normalizeUrl(s));
        if (PLAYER.matcher(s).matches()) return new Parsed(Kind.PLAYER, s);
        if (!s.contains(" ") && s.contains(".") && s.contains("/")) return new Parsed(Kind.URL, normalizeUrl("https://" + s));
        return new Parsed(Kind.INVALID, "Unbekanntes Format – gib einen Spielernamen, einen Bild-Link oder HTML-Code ein");
    }

    /** Bekannte Skin-Seiten in direkte Bild-Links umwandeln. */
    public static String normalizeUrl(String url) {
        String u = url.trim().replace(" ", "%20");
        Matcher m = NAMEMC_SKIN.matcher(u);
        if (m.find()) return "https://s.namemc.com/i/" + m.group(1) + ".png";
        m = MCSKINS.matcher(u);
        if (m.find()) return "https://www.minecraftskins.com/skin/download/" + m.group(1);
        m = IMGUR_PAGE.matcher(u);
        if (m.find()) return "https://i.imgur.com/" + m.group(1) + ".png";
        return u;
    }

    /** Kurze Beschreibung fuer den Editor. */
    public static String describe(Parsed p) {
        return switch (p.kind()) {
            case DEFAULT -> "Standard-Skin";
            case PLAYER -> "Skin des Spielers " + p.value();
            case URL -> "Bild-Link";
            case DATA -> "Eingebettetes Bild";
            case FILE -> "Datei npcskins/" + p.value();
            case INVALID -> "Fehler: " + p.value();
        };
    }
}
