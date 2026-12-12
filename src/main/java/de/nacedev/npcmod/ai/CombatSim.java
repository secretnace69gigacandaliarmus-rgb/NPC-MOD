package de.nacedev.npcmod.ai;

import java.util.Random;

/**
 * "Training im Kopf": ein kleiner, schneller Kampf-Simulator. Das Kampf-Gehirn spielt darin tausende Kaempfe gegen
 * Zombies, Skelette, Creeper, Spinnen, Endermen, Bosse und andere Spieler durch - mit denselben 40 Merkmalen, die es
 * auch im echten Kampf spuert, und derselben Belohnung (Schaden austeilen +, einstecken -, Sieg ++, Tod --).
 * Fest steht nur, wie die Welt funktioniert (Reichweite, Abklingzeit, Creeper-Zuendschnur, Pfeile, Schild, Ruestung) -
 * WIE man kaempft, findet das Gehirn selbst heraus. Was in echten Kaempfen passiert, lernt es weiter dazu.
 */
public final class CombatSim {
    private static final CombatBrain.Move[] MOVES = CombatBrain.Move.values();
    private static final float ME_REACH = 3.0F;

    private final Random rnd;
    // ich
    float hp;
    float maxHp = 20.0F;
    float food;
    float armor;
    float dmg;
    int cooldownMax;
    int cooldown;
    boolean bow;
    int arrows;
    boolean shield;
    int foodItems;
    boolean airborne;
    int airTicks;
    int blockTicks;
    int eatTicks;
    int drawTicks;
    // Gegner
    CombatBrain.Foe foe;
    float fHp;
    float fMax;
    float fArmor;
    float fDmg;
    float fSpeed;
    float fReach;
    int fCooldownMax;
    int fCooldown;
    int fHurt = 99;
    int swell;
    boolean swellingUp;
    boolean swellingDown;
    float approach;
    // Lage
    float dist;
    int ticks;
    int lastHitTick;
    int hp2sTick;
    float hp2s;
    float takenRate;
    float dealtRate;
    boolean night;
    int lastMove = -1;
    // Ergebnis
    boolean over;
    boolean won;
    boolean died;
    boolean exploded;
    float pending;

    public CombatSim(long seed) {
        this.rnd = new Random(seed);
    }

    /** Einen zufaelligen neuen Kampf aufstellen. */
    public void reset() {
        over = won = died = exploded = false;
        pending = 0.0F;
        ticks = 0;
        lastHitTick = 0;
        lastMove = -1;
        hp = rnd.nextFloat() < 0.5F ? 20.0F : 3.0F + rnd.nextFloat() * 17.0F;
        hp2s = hp;
        hp2sTick = 0;
        food = 6.0F + rnd.nextInt(15);
        float[] armors = {0, 0, 5, 7, 11, 15, 15, 20};
        armor = armors[rnd.nextInt(armors.length)];
        int w = rnd.nextInt(7);
        // Faust, Holz-, Stein-, Eisen-, Diamantschwert, Eisenaxt
        float[] dmgs = {1.0F, 4.0F, 5.0F, 6.0F, 6.0F, 7.0F, 9.0F};
        int[] cds = {8, 13, 13, 13, 13, 13, 23};
        dmg = dmgs[w];
        cooldownMax = cds[w];
        cooldown = 0;
        bow = rnd.nextFloat() < 0.35F;
        arrows = bow ? 6 + rnd.nextInt(28) : 0;
        shield = rnd.nextFloat() < 0.45F;
        foodItems = rnd.nextFloat() < 0.65F ? 1 + rnd.nextInt(10) : 0;
        airborne = false;
        airTicks = blockTicks = eatTicks = drawTicks = 0;
        takenRate = dealtRate = 0.0F;
        night = rnd.nextBoolean();
        float f = rnd.nextFloat();
        foe = f < 0.28F ? CombatBrain.Foe.MELEE : f < 0.43F ? CombatBrain.Foe.RANGED : f < 0.58F ? CombatBrain.Foe.CREEPER
                : f < 0.68F ? CombatBrain.Foe.SPIDER : f < 0.74F ? CombatBrain.Foe.ENDERMAN : f < 0.84F ? CombatBrain.Foe.BOSS
                : f < 0.95F ? CombatBrain.Foe.PERSON : CombatBrain.Foe.OTHER;
        fArmor = 0.0F;
        fReach = 2.0F;
        switch (foe) {
            case MELEE, OTHER -> {
                fMax = 20.0F;
                fArmor = 2.0F;
                fDmg = 2.5F + rnd.nextFloat() * 1.5F;
                fCooldownMax = 20;
                fSpeed = 0.12F;
            }
            case RANGED -> {
                fMax = 20.0F;
                fDmg = 3.5F;
                fCooldownMax = 40;
                fSpeed = 0.12F;
            }
            case CREEPER -> {
                fMax = 20.0F;
                fDmg = 0.0F;
                fCooldownMax = 0;
                fSpeed = 0.11F;
            }
            case SPIDER -> {
                fMax = 16.0F;
                fDmg = 2.0F;
                fCooldownMax = 20;
                fSpeed = 0.17F;
            }
            case ENDERMAN -> {
                fMax = 40.0F;
                fDmg = 7.0F;
                fCooldownMax = 20;
                fSpeed = 0.22F;
                fReach = 2.5F;
            }
            case BOSS -> {
                fMax = 80.0F + rnd.nextInt(220);
                fArmor = rnd.nextInt(11);
                fDmg = 8.0F + rnd.nextFloat() * 8.0F;
                fCooldownMax = 30;
                fSpeed = 0.13F;
                fReach = 3.0F;
            }
            case PERSON -> {
                fMax = 20.0F;
                fArmor = armors[rnd.nextInt(armors.length)];
                fDmg = 4.0F + rnd.nextInt(4);
                fCooldownMax = 13;
                fSpeed = 0.2F;
                fReach = 3.0F;
            }
        }
        fHp = fMax * (rnd.nextFloat() < 0.8F ? 1.0F : 0.3F + rnd.nextFloat() * 0.7F);
        fCooldown = rnd.nextInt(Math.max(1, fCooldownMax));
        fHurt = 99;
        swell = 0;
        swellingUp = swellingDown = false;
        approach = 0.0F;
        dist = 3.0F + rnd.nextFloat() * 13.0F;
    }

    // ------------------------------------------------------------------ Was das Gehirn spuert (wie im echten Kampf)

    public float[] features() {
        float[] f = new float[CombatBrain.IN];
        f[0] = 1.0F;
        f[1] = hp / maxHp;
        f[2] = food / 20.0F;
        f[3] = Math.min(1.0F, armor / 20.0F);
        f[4] = Math.min(1.0F, dmg / 12.0F);
        f[5] = cooldown <= 0 ? 1.0F : 0.0F;
        f[6] = bow && arrows > 0 ? 1.0F : 0.0F;
        f[7] = shield ? 1.0F : 0.0F;
        f[8] = foodItems > 0 ? 1.0F : 0.0F;
        f[9] = airborne ? 0.0F : 1.0F;
        f[10] = 0.0F;
        f[11] = fHp / Math.max(1.0F, fMax);
        f[12] = (float) (Math.log(Math.max(1.0F, fMax)) / Math.log(300.0D));
        f[13] = Math.min(1.0F, fArmor / 20.0F);
        f[14] = Math.min(1.0F, dist / 16.0F);
        f[15] = 0.0F;
        f[16] = 1.0F;
        f[17] = 1.0F;
        f[18] = fHurt < 10 ? 1.0F : 0.0F;
        f[19] = Math.max(-1.0F, Math.min(1.0F, approach * 5.0F));
        f[20] = foe == CombatBrain.Foe.CREEPER ? Math.min(1.0F, swell / 30.0F) : 0.0F;
        f[21 + foe.ordinal()] = 1.0F;
        f[29] = foe == CombatBrain.Foe.PERSON ? 0.0F : 0.2F;
        f[30] = 0.0F;
        f[31] = Math.min(1.0F, ticks / 600.0F);
        f[32] = Math.min(1.0F, takenRate / 10.0F);
        f[33] = Math.min(1.0F, dealtRate / 10.0F);
        f[34] = 0.0F;
        f[35] = 0.0F;
        f[36] = night ? 1.0F : 0.0F;
        f[37] = Math.min(1.0F, (ticks - lastHitTick) / 100.0F);
        f[38] = lastMove < 0 ? 0.0F : (lastMove + 1) / (float) CombatBrain.OUT;
        f[39] = Math.max(-1.0F, Math.min(1.0F, (hp - hp2s) / 10.0F));
        return f;
    }

    public boolean[] allowed() {
        boolean[] ok = new boolean[CombatBrain.OUT];
        ok[CombatBrain.Move.ATTACK.ordinal()] = true;
        ok[CombatBrain.Move.CRIT.ordinal()] = !airborne;
        ok[CombatBrain.Move.STRAFE_LEFT.ordinal()] = true;
        ok[CombatBrain.Move.STRAFE_RIGHT.ordinal()] = true;
        ok[CombatBrain.Move.BACK_OFF.ordinal()] = true;
        ok[CombatBrain.Move.SHOOT.ordinal()] = bow && arrows > 0;
        ok[CombatBrain.Move.BLOCK.ordinal()] = shield;
        ok[CombatBrain.Move.RETREAT.ordinal()] = true;
        ok[CombatBrain.Move.EAT.ordinal()] = foodItems > 0 && (food < 20.0F || hp < maxHp);
        return ok;
    }

    /** Dasselbe angeborene Bauchgefuehl wie im echten Kampf. */
    public float[] prior() {
        float[] p = new float[CombatBrain.OUT];
        boolean reach = dist <= 2.5F + 0.6F;
        p[CombatBrain.Move.ATTACK.ordinal()] = 0.5F;
        p[CombatBrain.Move.CRIT.ordinal()] = reach && cooldown <= 0 ? 0.3F : 0.0F;
        p[CombatBrain.Move.STRAFE_LEFT.ordinal()] = 0.1F;
        p[CombatBrain.Move.STRAFE_RIGHT.ordinal()] = 0.1F;
        p[CombatBrain.Move.BACK_OFF.ordinal()] = reach && cooldown > 4 ? 0.2F : 0.0F;
        p[CombatBrain.Move.SHOOT.ordinal()] = bow && arrows > 0 && dist > 6.0F ? 0.6F : 0.0F;
        p[CombatBrain.Move.BLOCK.ordinal()] = 0.05F;
        return p;
    }

    // ------------------------------------------------------------------ Ablauf

    /**
     * Einen Zug ausfuehren (so lange wie im echten Kampf: 5 Ticks, Sprungangriff 14, Essen 34).
     * Gibt die Belohnung dieses Zuges zurueck; danach ist evtl. {@link #over}.
     */
    public float step(int move) {
        pending = 0.0F;
        CombatBrain.Move mv = MOVES[move];
        if (mv != CombatBrain.Move.BLOCK) blockTicks = 0;
        if (mv != CombatBrain.Move.SHOOT) drawTicks = 0;
        lastMove = move;
        if (mv == CombatBrain.Move.RETREAT) {
            over = true;
            return CombatBrain.RETREAT_COST;
        }
        int n = mv == CombatBrain.Move.CRIT ? 14 : mv == CombatBrain.Move.EAT ? 34 : 5;
        if (mv == CombatBrain.Move.EAT) eatTicks = 32;
        for (int i = 0; i < n && !over; i++) tick(mv);
        if (!over && ticks >= 1200) over = true;
        return pending;
    }

    private void tick(CombatBrain.Move mv) {
        ticks++;
        if (cooldown > 0) cooldown--;
        if (fCooldown > 0) fCooldown--;
        if (fHurt < 99) fHurt++;
        float distBefore = dist;
        float hpBefore = hp, fHpBefore = fHp;
        // --- ich
        if (eatTicks > 0) {
            if (--eatTicks == 0) {
                foodItems--;
                food = Math.min(20.0F, food + 6.0F);
            }
        } else {
            switch (mv) {
                case ATTACK -> {
                    if (dist > ME_REACH) dist = Math.max(ME_REACH - 0.4F, dist - 0.25F);
                    else hit(1.0F);
                }
                case CRIT -> {
                    if (!airborne) {
                        if (dist > ME_REACH) dist = Math.max(ME_REACH - 0.4F, dist - 0.25F);
                        else if (cooldown <= 0) {
                            airborne = true;
                            airTicks = 0;
                        }
                    } else {
                        airTicks++;
                        if (airTicks >= 6 && airTicks <= 9 && dist <= ME_REACH && cooldown <= 0) hit(1.5F);
                        if (airTicks >= 10) airborne = false;
                    }
                }
                case STRAFE_LEFT, STRAFE_RIGHT -> {
                    if (dist > 3.0F) dist -= 0.12F;
                    else if (dist < 2.0F) dist += 0.1F;
                    hit(1.0F);
                }
                case BACK_OFF -> {
                    dist += 0.2F;
                    hit(1.0F);
                }
                case SHOOT -> {
                    if (dist < 4.0F) dist += 0.1F;
                    if (++drawTicks >= 20 && arrows > 0) {
                        arrows--;
                        drawTicks = 0;
                        float chance = Math.max(0.25F, 0.95F - dist * 0.03F) * (foe == CombatBrain.Foe.RANGED ? 0.75F : 1.0F);
                        if (foe != CombatBrain.Foe.ENDERMAN && rnd.nextFloat() < chance) damageFoe(6.0F, 0.5F);
                    }
                }
                case BLOCK -> blockTicks++;
                default -> {
                }
            }
        }
        if (airborne && mv != CombatBrain.Move.CRIT && ++airTicks >= 10) airborne = false;
        // --- Gegner
        foeTick(mv);
        // --- Hunger-Heilung wie beim Spieler (nur satt)
        if (food >= 18.0F && hp < maxHp && hp > 0.0F) {
            hp = Math.min(maxHp, hp + 0.1F);
            food -= 0.025F;
        }
        approach = distBefore - dist;
        float taken = Math.max(0.0F, hpBefore - hp), dealt = Math.max(0.0F, fHpBefore - fHp);
        if (dealt > 0.0F) lastHitTick = ticks;
        pending += CombatBrain.dealtReward(dealt, fMax) - 0.35F * taken;
        dealtRate = dealtRate * 0.95F + dealt;
        takenRate = takenRate * 0.95F + taken;
        if (ticks - hp2sTick >= 40) {
            hp2s = hp;
            hp2sTick = ticks;
        }
        if (fHp <= 0.0F && !over) {
            over = true;
            won = true;
            pending += 5.0F + (float) (Math.log(Math.max(20.0F, fMax) / 20.0F) / Math.log(2.0D)) * 2.0F;
        } else if (hp <= 0.0F && !over) {
            over = true;
            died = true;
            pending -= 10.0F;
        } else if (exploded && !over) {
            over = true;
        }
    }

    private void hit(float mult) {
        if (dist > ME_REACH || cooldown > 0 || eatTicks > 0) return;
        damageFoe(dmg * mult, foe == CombatBrain.Foe.CREEPER ? 1.6F : foe == CombatBrain.Foe.BOSS ? 0.2F : 0.8F);
        cooldown = cooldownMax;
    }

    private void damageFoe(float amount, float knock) {
        fHp -= reduce(amount, fArmor);
        fHurt = 0;
        dist += knock;
    }

    private void foeTick(CombatBrain.Move mv) {
        boolean blocking = mv == CombatBrain.Move.BLOCK && blockTicks >= 5 && eatTicks == 0;
        boolean strafing = (mv == CombatBrain.Move.STRAFE_LEFT || mv == CombatBrain.Move.STRAFE_RIGHT) && eatTicks == 0;
        switch (foe) {
            case RANGED -> {
                // Skelett: haelt Abstand und schiesst
                if (dist < 6.0F) dist += 0.08F;
                else if (dist > 14.0F) dist -= fSpeed;
                if (fCooldown <= 0 && dist < 16.0F) {
                    fCooldown = fCooldownMax;
                    float chance = blocking ? 0.0F : strafing ? 0.35F : 0.8F;
                    if (rnd.nextFloat() < chance) hurtMe(fDmg + rnd.nextFloat() * 1.5F - 0.75F);
                }
            }
            case CREEPER -> {
                // Wie in Minecraft: unter 3 Bloecken faengt er an zu zischen und bleibt dabei stehen;
                // erst ab 7 Bloecken Abstand hoert er auf und laeuft wieder hinterher
                if (dist < 3.0F && !swellingDown) swellingUp = true;
                if (dist > 7.0F) swellingUp = false;
                if (swellingUp) {
                    swell++;
                } else {
                    swell = Math.max(0, swell - 1);
                    if (dist > 2.5F) dist = Math.max(2.5F, dist - fSpeed);
                }
                if (swell >= 30) {
                    exploded = true;
                    if (!blocking) {
                        float impact = Math.max(0.0F, 1.0F - dist / 6.0F);
                        float raw = impact <= 0.0F ? 0.0F : (impact * impact + impact) / 2.0F * 42.0F + 1.0F;
                        hurtMe(raw);
                    }
                    fHp = Math.max(0.001F, fHp);
                }
            }
            default -> {
                if (dist > fReach) {
                    float speed = foe == CombatBrain.Foe.SPIDER && rnd.nextInt(20) == 0 ? fSpeed * 4.0F : fSpeed;
                    dist = Math.max(fReach - 0.3F, dist - speed);
                } else if (fCooldown <= 0) {
                    fCooldown = fCooldownMax;
                    if (blocking) {
                        dist += 1.0F;
                    } else {
                        float chance = strafing ? 0.75F : 1.0F;
                        if (rnd.nextFloat() < chance) {
                            hurtMe(fDmg);
                            dist += 0.5F;
                        }
                    }
                }
            }
        }
    }

    private void hurtMe(float amount) {
        hp -= reduce(amount, armor);
        if (eatTicks > 0 && rnd.nextFloat() < 0.3F) eatTicks = 0;
    }

    /** Ruestung wie in Minecraft (ohne Haerte). */
    static float reduce(float damage, float armor) {
        float a = Math.min(20.0F, Math.max(armor / 5.0F, armor - damage / 2.0F));
        return damage * (1.0F - a / 25.0F);
    }

    /**
     * Probe-Kaempfe ohne Ausprobieren: {Siege, Tode} von n Kaempfen. alwaysAttack = zum Vergleich einfach immer
     * zuschlagen (wie ein simpler Bot).
     */
    public static int[] evaluate(CombatBrain cb, long seed, int n, boolean alwaysAttack) {
        CombatSim ev = new CombatSim(seed);
        int wins = 0, deaths = 0;
        for (int i = 0; i < n; i++) {
            ev.reset();
            while (!ev.over) ev.step(alwaysAttack ? CombatBrain.Move.ATTACK.ordinal() : cb.best(ev.features(), ev.allowed()));
            if (ev.won) wins++;
            if (ev.died) deaths++;
        }
        return new int[]{wins, deaths};
    }

    /** Eine Lage zum Pruefen: fast tot, ohne Essen, vor einem Boss. */
    public static CombatSim bossLowHealth() {
        CombatSim s = new CombatSim(1L);
        s.reset();
        s.hp = 4.0F;
        s.hp2s = 8.0F;
        s.armor = 0.0F;
        s.dmg = 6.0F;
        s.cooldownMax = 13;
        s.cooldown = 0;
        s.bow = false;
        s.arrows = 0;
        s.shield = false;
        s.foodItems = 0;
        s.food = 20.0F;
        s.airborne = false;
        s.ticks = 40;
        s.lastHitTick = 0;
        s.foe = CombatBrain.Foe.BOSS;
        s.fMax = 200.0F;
        s.fHp = 200.0F;
        s.fDmg = 14.0F;
        s.fArmor = 0.0F;
        s.dist = 3.0F;
        return s;
    }

    /** Wie im echten Kampf: bei einer Explosion gibt es keinen Sieg. */
    public boolean exploded() {
        return exploded;
    }
}
