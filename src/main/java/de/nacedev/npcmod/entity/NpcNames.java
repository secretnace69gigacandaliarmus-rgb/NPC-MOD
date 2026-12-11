package de.nacedev.npcmod.entity;

import net.minecraft.util.RandomSource;

/** Zufaellige Namen fuer frisch gespawnte NPCs. */
public final class NpcNames {
    private NpcNames() {}

    private static final String[] NAMES = {
            "Max", "Lena", "Paul", "Mia", "Leon", "Emma", "Finn", "Hannah", "Jonas", "Lea", "Noah", "Sophie",
            "Elias", "Marie", "Ben", "Clara", "Luis", "Ida", "Felix", "Nele", "Tim", "Lina", "Anton", "Frieda",
            "Jakob", "Greta", "Emil", "Mila", "Theo", "Paula", "Karl", "Rosa", "Oskar", "Lotta", "Henry", "Ella"
    };

    public static String random(RandomSource r) {
        return NAMES[r.nextInt(NAMES.length)];
    }
}
