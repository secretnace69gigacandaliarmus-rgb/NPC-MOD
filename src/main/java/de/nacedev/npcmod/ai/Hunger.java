package de.nacedev.npcmod.ai;

import de.nacedev.npcmod.entity.NpcEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;

/**
 * Hunger wie bei einem Spieler: Nahrung (0-20), Saettigung und Erschoepfung. Rennen, Springen, Kaempfen, Abbauen
 * und Verletzungen machen hungrig. Nur mit vollem Magen heilt der NPC von selbst; mit leerem Magen verhungert er
 * (je nach Schwierigkeit) - genau wie ein Spieler.
 */
public final class Hunger {
    public int food = 20;
    public float saturation = 5.0F;
    public float exhaustion;
    private int timer;

    public void addExhaustion(float f) {
        exhaustion = Math.min(40.0F, exhaustion + f);
    }

    public void eat(int nutrition, float saturationModifier) {
        food = Math.min(20, food + nutrition);
        saturation = Math.min(food, saturation + nutrition * saturationModifier * 2.0F);
    }

    public boolean hungry() {
        return food < 20;
    }

    public void tick(NpcEntity npc) {
        Difficulty d = npc.level().getDifficulty();
        if (exhaustion > 4.0F) {
            exhaustion -= 4.0F;
            if (saturation > 0.0F) saturation = Math.max(0.0F, saturation - 1.0F);
            else if (d != Difficulty.PEACEFUL) food = Math.max(0, food - 1);
        }
        boolean regen = npc.level().getGameRules().getBoolean(GameRules.RULE_NATURAL_REGENERATION);
        boolean hurt = npc.getHealth() > 0.0F && npc.getHealth() < npc.getMaxHealth();
        if (regen && saturation > 0.0F && hurt && food >= 20) {
            if (++timer >= 10) {
                float f = Math.min(saturation, 6.0F);
                npc.heal(f / 6.0F);
                addExhaustion(f);
                timer = 0;
            }
        } else if (regen && food >= 18 && hurt) {
            if (++timer >= 80) {
                npc.heal(1.0F);
                addExhaustion(6.0F);
                timer = 0;
            }
        } else if (food <= 0) {
            if (++timer >= 80) {
                if (npc.getHealth() > 10.0F || d == Difficulty.HARD || npc.getHealth() > 1.0F && d == Difficulty.NORMAL) {
                    npc.hurt(npc.damageSources().starve(), 1.0F);
                }
                timer = 0;
            }
        } else {
            timer = 0;
        }
        if (d == Difficulty.PEACEFUL && npc.tickCount % 20 == 0 && food < 20) food++;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putInt("Food", food);
        t.putFloat("Saturation", saturation);
        t.putFloat("Exhaustion", exhaustion);
        return t;
    }

    public void load(CompoundTag t) {
        if (!t.contains("Food")) return;
        food = t.getInt("Food");
        saturation = t.getFloat("Saturation");
        exhaustion = t.getFloat("Exhaustion");
    }
}
