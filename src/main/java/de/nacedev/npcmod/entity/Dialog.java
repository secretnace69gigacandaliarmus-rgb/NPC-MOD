package de.nacedev.npcmod.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/**
 * Dialog eines NPCs: mehrere Seiten, jede mit Text und bis zu {@link #MAX_OPTIONS} Antworten.
 * Platzhalter im Text: {player} = Name des Spielers, {npc} = Name des NPCs.
 */
public final class Dialog {
    public static final int MAX_PAGES = 32;
    public static final int MAX_OPTIONS = 3;
    public static final int MAX_TEXT = 600;
    public static final int MAX_LABEL = 60;
    public static final int MAX_COMMAND = 250;

    /** Antwort fuehrt zur naechsten Seite (oder beendet am Ende). */
    public static final int TARGET_NEXT = -2;
    /** Antwort beendet das Gespraech. */
    public static final int TARGET_END = -1;

    public static final class Option {
        public String label = "";
        public int target = TARGET_NEXT;
        public String command = "";

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putString("Label", label);
            t.putInt("Target", target);
            if (!command.isEmpty()) t.putString("Command", command);
            return t;
        }

        static Option load(CompoundTag t) {
            Option o = new Option();
            o.label = cut(t.getString("Label"), MAX_LABEL);
            o.target = t.contains("Target") ? t.getInt("Target") : TARGET_NEXT;
            o.command = cut(t.getString("Command"), MAX_COMMAND);
            return o;
        }

        public Option copy() {
            Option o = new Option();
            o.label = label;
            o.target = target;
            o.command = command;
            return o;
        }
    }

    public static final class Page {
        public String text = "";
        public final List<Option> options = new ArrayList<>();

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putString("Text", text);
            ListTag list = new ListTag();
            for (Option o : options) {
                if (!o.label.isBlank()) list.add(o.save());
            }
            t.put("Options", list);
            return t;
        }

        static Page load(CompoundTag t) {
            Page p = new Page();
            p.text = cut(t.getString("Text"), MAX_TEXT);
            ListTag list = t.getList("Options", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size() && i < MAX_OPTIONS; i++) p.options.add(Option.load(list.getCompound(i)));
            return p;
        }

        public Page copy() {
            Page p = new Page();
            p.text = text;
            for (Option o : options) p.options.add(o.copy());
            return p;
        }
    }

    public final List<Page> pages = new ArrayList<>();

    public boolean isEmpty() {
        for (Page p : pages) {
            if (!p.text.isBlank()) return false;
        }
        return true;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        ListTag list = new ListTag();
        for (Page p : pages) list.add(p.save());
        t.put("Pages", list);
        return t;
    }

    public void load(CompoundTag t) {
        pages.clear();
        ListTag list = t.getList("Pages", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size() && i < MAX_PAGES; i++) pages.add(Page.load(list.getCompound(i)));
    }

    public void copyFrom(Dialog o) {
        pages.clear();
        for (Page p : o.pages) pages.add(p.copy());
    }

    /** Ziel einer Antwort auf Seite {@code page} aufloesen: Seitennummer oder -1 fuer Ende. */
    public int resolve(int page, int target) {
        if (target == TARGET_END) return -1;
        if (target == TARGET_NEXT) return page + 1 < pages.size() ? page + 1 : -1;
        return target >= 0 && target < pages.size() ? target : -1;
    }

    static String cut(String s, int max) {
        if (s == null) return "";
        return s.length() > max ? s.substring(0, max) : s;
    }
}
