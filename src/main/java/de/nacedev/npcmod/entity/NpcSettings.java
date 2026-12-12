package de.nacedev.npcmod.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.TextColor;

/**
 * Alles, was man im NPC-Editor einstellen kann. Wird zwischen Client und Server als NBT verschickt.
 */
public final class NpcSettings {
    public static final int MAX_NAME = 48;
    public static final int MAX_SKIN = 30000;
    public static final int MAX_GREETING = 200;
    /** Groesster einstellbarer Arbeitsradius (begrenzter Arbeitsbereich). */
    public static final int MAX_RADIUS = 9999;

    /** Arbeitsbereich: Standard (Spieler-NPCs unbegrenzt, alle anderen begrenzt). */
    public static final int AREA_DEFAULT = -1;
    public static final int AREA_LIMITED = 0;
    public static final int AREA_UNLIMITED = 1;

    public static final int MODEL_AUTO = 0;
    public static final int MODEL_CLASSIC = 1;
    public static final int MODEL_SLIM = 2;

    public String name = "NPC";
    /** HTML-Farbcode fuer den Namen, z.B. #FF5555 (oder ein Farbname wie "gold"). */
    public String nameColor = "#FFFFFF";
    public boolean showName = true;
    /** Spielername, Bild-Link, HTML-Code mit &lt;img src=...&gt;, data:image/png;base64,... oder file:name.png */
    public String skin = "";
    public int model = MODEL_AUTO;
    public float scale = 1.0F;
    public float maxHealth = 20.0F;
    public boolean invulnerable = false;
    public boolean defend = true;
    public boolean lookAtPlayers = true;
    public boolean showStatus = true;
    public boolean chat = true;
    public boolean dropItems = true;
    public NpcJob job = NpcJob.STAND;
    public int radius = 16;
    /** Begrenzt (Umkreis 'radius' um die Heimat) oder unbegrenzt - siehe AREA_*. */
    public int area = AREA_DEFAULT;
    public boolean sprint = false;
    public int mineY = 16;
    public String greeting = "";
    public final NpcPath path = new NpcPath();
    public final Dialog dialog = new Dialog();
    /** Taetigkeiten, die ein Spieler-NPC ueberspringen soll (mit dem Zauberstab einstellbar). */
    public final java.util.Set<String> disabledSkills = new java.util.TreeSet<>();

    /** Darf er ueberall hin (kein Arbeitsradius)? */
    public boolean unlimited() {
        return area == AREA_DEFAULT ? job == NpcJob.PLAYER : area == AREA_UNLIMITED;
    }

    public void setUnlimited(boolean free) {
        area = free ? AREA_UNLIMITED : AREA_LIMITED;
    }

    public boolean skillDisabled(String skill) {
        return disabledSkills.contains(skill);
    }

    public void setSkillDisabled(String skill, boolean off) {
        if (off) disabledSkills.add(skill);
        else disabledSkills.remove(skill);
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putString("Name", name);
        t.putString("NameColor", nameColor);
        t.putBoolean("ShowName", showName);
        t.putString("Skin", skin);
        t.putInt("Model", model);
        t.putFloat("Scale", scale);
        t.putFloat("MaxHealth", maxHealth);
        t.putBoolean("Invulnerable", invulnerable);
        t.putBoolean("Defend", defend);
        t.putBoolean("LookAtPlayers", lookAtPlayers);
        t.putBoolean("ShowStatus", showStatus);
        t.putBoolean("Chat", chat);
        t.putBoolean("DropItems", dropItems);
        t.putString("Job", job.id());
        t.putInt("Radius", radius);
        t.putInt("Area", area);
        t.putBoolean("Sprint", sprint);
        t.putInt("MineY", mineY);
        t.putString("Greeting", greeting);
        t.put("Path", path.save());
        t.put("Dialog", dialog.save());
        t.putString("DisabledSkills", String.join(",", disabledSkills));
        return t;
    }

    public void load(CompoundTag t) {
        if (t.contains("Name")) name = Dialog.cut(t.getString("Name"), MAX_NAME);
        if (t.contains("NameColor")) nameColor = Dialog.cut(t.getString("NameColor"), 24);
        if (t.contains("ShowName")) showName = t.getBoolean("ShowName");
        if (t.contains("Skin")) skin = Dialog.cut(t.getString("Skin"), MAX_SKIN);
        if (t.contains("Model")) model = t.getInt("Model");
        if (t.contains("Scale")) scale = t.getFloat("Scale");
        if (t.contains("MaxHealth")) maxHealth = t.getFloat("MaxHealth");
        if (t.contains("Invulnerable")) invulnerable = t.getBoolean("Invulnerable");
        if (t.contains("Defend")) defend = t.getBoolean("Defend");
        if (t.contains("LookAtPlayers")) lookAtPlayers = t.getBoolean("LookAtPlayers");
        if (t.contains("ShowStatus")) showStatus = t.getBoolean("ShowStatus");
        if (t.contains("Chat")) chat = t.getBoolean("Chat");
        if (t.contains("DropItems")) dropItems = t.getBoolean("DropItems");
        if (t.contains("Job")) job = NpcJob.byId(t.getString("Job"));
        if (t.contains("Radius")) radius = t.getInt("Radius");
        if (t.contains("Area")) area = t.getInt("Area");
        if (t.contains("Sprint")) sprint = t.getBoolean("Sprint");
        if (t.contains("MineY")) mineY = t.getInt("MineY");
        if (t.contains("Greeting")) greeting = Dialog.cut(t.getString("Greeting"), MAX_GREETING);
        if (t.contains("Path")) path.load(t.getCompound("Path"));
        if (t.contains("Dialog")) dialog.load(t.getCompound("Dialog"));
        if (t.contains("DisabledSkills")) {
            disabledSkills.clear();
            for (String x : Dialog.cut(t.getString("DisabledSkills"), 2000).split(",")) if (!x.isBlank()) disabledSkills.add(x.trim());
        }
        clamp();
    }

    /** Werte in gueltige Bereiche bringen. */
    public void clamp() {
        if (name == null || name.isBlank()) name = "NPC";
        if (model < MODEL_AUTO || model > MODEL_SLIM) model = MODEL_AUTO;
        if (!(scale >= 0.25F)) scale = 0.25F;
        if (scale > 3.0F) scale = 3.0F;
        if (!(maxHealth >= 1.0F)) maxHealth = 1.0F;
        if (maxHealth > 1024.0F) maxHealth = 1024.0F;
        radius = Math.max(2, Math.min(MAX_RADIUS, radius));
        if (area < AREA_DEFAULT || area > AREA_UNLIMITED) area = AREA_DEFAULT;
        mineY = Math.max(-60, Math.min(250, mineY));
        disabledSkills.removeIf(x -> {
            for (de.nacedev.npcmod.ai.Skill sk : de.nacedev.npcmod.ai.Skill.values()) if (sk.name().equals(x)) return false;
            return true;
        });
    }

    /** Befehle in Dialog-Antworten entfernen (wenn der Bearbeiter keine Rechte dafuer hat). */
    public void stripCommands() {
        for (Dialog.Page p : dialog.pages) {
            for (Dialog.Option o : p.options) o.command = "";
        }
    }

    public boolean hasCommands() {
        for (Dialog.Page p : dialog.pages) {
            for (Dialog.Option o : p.options) {
                if (!o.command.isBlank()) return true;
            }
        }
        return false;
    }

    public NpcSettings copy() {
        NpcSettings s = new NpcSettings();
        s.load(save());
        return s;
    }

    /** Liest einen HTML-Farbcode (#RGB, #RRGGBB, RRGGBB) oder Farbnamen. Ungueltig = weiss. */
    public static int parseColor(String s) {
        if (s == null) return 0xFFFFFF;
        String v = s.trim();
        if (v.isEmpty()) return 0xFFFFFF;
        if (v.startsWith("#")) v = v.substring(1);
        if (v.matches("[0-9a-fA-F]{3}")) {
            int r = Integer.parseInt(v.substring(0, 1), 16);
            int g = Integer.parseInt(v.substring(1, 2), 16);
            int b = Integer.parseInt(v.substring(2, 3), 16);
            return (r * 17) << 16 | (g * 17) << 8 | (b * 17);
        }
        if (v.matches("[0-9a-fA-F]{6}")) return Integer.parseInt(v, 16);
        if (s.trim().startsWith("#") || !v.matches("[a-zA-Z_]+")) return 0xFFFFFF;
        TextColor named = TextColor.parseColor(v.toLowerCase(java.util.Locale.ROOT));
        return named != null ? named.getValue() : 0xFFFFFF;
    }

    public static boolean isValidColor(String s) {
        if (s == null) return false;
        String v = s.trim();
        if (v.startsWith("#")) v = v.substring(1);
        if (v.matches("[0-9a-fA-F]{3}") || v.matches("[0-9a-fA-F]{6}")) return true;
        if (s.trim().startsWith("#") || !v.matches("[a-zA-Z_]+")) return false;
        return TextColor.parseColor(v.toLowerCase(java.util.Locale.ROOT)) != null;
    }
}
