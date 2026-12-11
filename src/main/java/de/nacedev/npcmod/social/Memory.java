package de.nacedev.npcmod.social;

import net.minecraft.nbt.CompoundTag;

import javax.annotation.Nullable;
import java.util.UUID;

/** Eine Erinnerung an ein Erlebnis (fuer Entscheidungen, Gespraeche und Geruechte). */
public final class Memory {
    public enum Kind {
        HURT_ME, KILLED_ME, HELPED_ME, GIFT_TO_ME, NICE_TALK, INSULTED_ME, STOLE_FROM_ME, BETRAYED_ME,
        SAW_ATTACK, SAW_KILL, SAW_THEFT, SAW_GIFT, HEARD, I_KILLED, I_STOLE, I_HELPED, I_BETRAYED,
        JOINED, LEFT, EXPELLED, WAR, PEACE, ACCUSED_ME
    }

    public final Kind kind;
    public final UUID who;
    public final String whoName;
    @Nullable
    public final UUID other;
    public final String otherName;
    public final long time;

    public Memory(Kind kind, UUID who, String whoName, @Nullable UUID other, String otherName, long time) {
        this.kind = kind;
        this.who = who;
        this.whoName = whoName;
        this.other = other;
        this.otherName = otherName == null ? "" : otherName;
        this.time = time;
    }

    /** Als Gedanke in Ich-Form. */
    public String thought() {
        return switch (kind) {
            case HURT_ME -> whoName + " hat mich angegriffen.";
            case KILLED_ME -> whoName + " hat mich getötet!";
            case HELPED_ME -> whoName + " hat mir im Kampf geholfen.";
            case GIFT_TO_ME -> whoName + " hat mir etwas geschenkt.";
            case NICE_TALK -> "Nettes Gespräch mit " + whoName + ".";
            case INSULTED_ME -> whoName + " hat mich beleidigt.";
            case STOLE_FROM_ME -> whoName + " hat mich bestohlen!";
            case BETRAYED_ME -> whoName + " hat mich verraten!";
            case SAW_ATTACK -> "Ich habe gesehen, wie " + whoName + " " + otherName + " angegriffen hat.";
            case SAW_KILL -> "Ich habe gesehen, wie " + whoName + " " + otherName + " getötet hat.";
            case SAW_THEFT -> "Ich habe gesehen, wie " + whoName + " gestohlen hat.";
            case SAW_GIFT -> whoName + " war großzügig zu " + otherName + ".";
            case HEARD -> whoName + " hat mir etwas über " + otherName + " erzählt.";
            case I_KILLED -> "Ich habe " + whoName + " besiegt.";
            case I_STOLE -> "Ich habe heimlich bei " + whoName + " etwas mitgenommen...";
            case I_HELPED -> "Ich habe " + whoName + " geholfen.";
            case I_BETRAYED -> "Ich habe " + whoName + " verraten.";
            case JOINED -> "Ich bin dem " + otherName + " beigetreten.";
            case LEFT -> "Ich habe den " + otherName + " verlassen.";
            case EXPELLED -> "Ich wurde aus dem " + otherName + " geworfen.";
            case WAR -> "Krieg gegen den " + otherName + ".";
            case PEACE -> "Frieden mit dem " + otherName + ".";
            case ACCUSED_ME -> whoName + " hat mich des Diebstahls beschuldigt.";
        };
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putString("K", kind.name());
        t.putUUID("W", who);
        t.putString("WN", whoName);
        if (other != null) t.putUUID("O", other);
        t.putString("ON", otherName);
        t.putLong("T", time);
        return t;
    }

    @Nullable
    public static Memory load(CompoundTag t) {
        try {
            return new Memory(Kind.valueOf(t.getString("K")), t.getUUID("W"), t.getString("WN"),
                    t.hasUUID("O") ? t.getUUID("O") : null, t.getString("ON"), t.getLong("T"));
        } catch (RuntimeException e) {
            return null;
        }
    }
}
