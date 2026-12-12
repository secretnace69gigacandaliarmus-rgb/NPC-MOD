package de.nacedev.npcmod.entity.job.player;

import de.nacedev.npcmod.entity.NpcEntity;
import de.nacedev.npcmod.social.AllianceData;
import de.nacedev.npcmod.social.Conversation;
import de.nacedev.npcmod.social.SocialMind;
import de.nacedev.npcmod.social.SocialWorld;
import de.nacedev.npcmod.util.Inv;
import de.nacedev.npcmod.util.Mover;
import de.nacedev.npcmod.util.Storage;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/** Schritte des Soziallebens im Spieler-Modus: hingehen und reden, schenken, heimlich stehlen, das Buendnis besuchen. */
final class SocialSteps {
    private SocialSteps() {}

    /** Zu jemandem gehen und sich unterhalten. */
    static final class Talk implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        private final UUID target;
        private final String targetName;
        private int phase;
        private int walk;
        private int wait;
        private int idx;
        @Nullable
        private List<Conversation.Line> lines;
        @Nullable
        private java.util.concurrent.CompletableFuture<Void> rewrite;
        private int rewriteWait;

        Talk(PlayerJob job, LivingEntity target) {
            this.job = job;
            this.npc = job.npc();
            this.target = target.getUUID();
            this.targetName = SocialWorld.nameOf(target);
        }

        @Override
        public String name() {
            return phase == 0 ? "Geht zu " + targetName : "Unterhält sich mit " + targetName;
        }

        @Override
        public int tick() {
            npc.setStatus(name());
            LivingEntity t = SocialWorld.find(job.level(), target);
            if (t == null || !t.isAlive()) return end(FAILED);
            double d = t.distanceToSqr(npc);
            if (phase == 0) {
                if (d < 3.5D * 3.5D && npc.hasLineOfSight(t)) {
                    phase = 1;
                    job.mover().stop();
                    lines = Conversation.plan(npc.mind(), t);
                    // Eigene Worte: das Gespraech vom Sprachmodell neu formulieren lassen (gleicher Ablauf)
                    rewrite = de.nacedev.npcmod.ai.llm.Voice.rewrite(npc, t, lines);
                    int ticks = lines.size() * gap() + 60 + (rewrite != null ? 300 : 0);
                    npc.mind().beginTalk(t, ticks);
                    SocialMind om = SocialWorld.mind(t);
                    if (om != null) om.beginTalk(npc, ticks);
                    wait = 5;
                    return RUNNING;
                }
                int r = job.mover().near(t.blockPosition(), 2.5D, false);
                if (r == Mover.FAILED || ++walk > 700) return end(FAILED);
                return RUNNING;
            }
            npc.getNavigation().stop();
            npc.getLookControl().setLookAt(t, 30.0F, 30.0F);
            if (d > 10.0D * 10.0D) return end(FAILED);
            if (--wait > 0) return RUNNING;
            if (rewrite != null && !rewrite.isDone() && ++rewriteWait < 300) return RUNNING;
            if (lines == null || idx >= lines.size()) return end(DONE);
            lines.get(idx++).say();
            wait = gap();
            return RUNNING;
        }

        private int gap() {
            return npc.mind().debugFast ? 8 : 45;
        }

        private int end(int result) {
            npc.mind().endTalk();
            npc.mind().talked();
            if (phase == 1 && job.level() != null) {
                SocialMind om = SocialWorld.mind(SocialWorld.find(job.level(), target));
                if (om != null) om.endTalk();
            }
            return result;
        }

        @Override
        public void abort() {
            end(FAILED);
        }
    }

    /** Einem Freund etwas schenken. */
    static final class Gift implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        private final UUID target;
        private final String targetName;
        private int walk;

        Gift(PlayerJob job, LivingEntity target) {
            this.job = job;
            this.npc = job.npc();
            this.target = target.getUUID();
            this.targetName = SocialWorld.nameOf(target);
        }

        @Override
        public String name() {
            return "Bringt " + targetName + " ein Geschenk";
        }

        @Override
        public int tick() {
            npc.setStatus(name());
            LivingEntity t = SocialWorld.find(job.level(), target);
            if (t == null) return FAILED;
            if (t.distanceToSqr(npc) > 3.0D * 3.0D) {
                int r = job.mover().near(t.blockPosition(), 2.0D, false);
                if (r == Mover.FAILED || ++walk > 600) return FAILED;
                return RUNNING;
            }
            ItemStack gift = chooseGift();
            if (gift.isEmpty()) return FAILED;
            npc.getLookControl().setLookAt(t, 30.0F, 30.0F);
            npc.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            String what = gift.getCount() + "x " + gift.getHoverName().getString();
            int value = SocialWorld.value(gift);
            if (t instanceof NpcEntity other) {
                ItemStack rest = Inv.give(other, gift);
                if (!rest.isEmpty()) other.spawnAtLocation(rest);
                SocialMind om = SocialWorld.mind(other);
                if (om != null) {
                    om.onGift(npc, value);
                    other.chatNear(Conversation.pick(other.getRandom(), new String[]{"Danke, " + npc.settings.name + "!", "Oh, wie nett von dir!", "Das ist ja lieb!"}), 48.0D);
                }
            } else if (t instanceof Player p) {
                ItemEntity item = new ItemEntity(npc.level(), p.getX(), p.getY() + 0.3D, p.getZ(), gift);
                item.setPickUpDelay(10);
                npc.level().addFreshEntity(item);
            }
            npc.chatNear(Conversation.pick(npc.getRandom(), new String[]{"Hier, " + targetName + ", das ist für dich: " + what + ".",
                    targetName + ", ich habe dir " + what + " mitgebracht."}), 48.0D);
            SocialMind me = npc.mind();
            me.goodDeeds++;
            me.reward(0.1F + (me.traits.kindness - me.traits.greed * 0.5F) * 0.4F, de.nacedev.npcmod.social.Experience.Action.GIFT);
            for (SocialMind w : SocialWorld.witnesses(npc, t, 16.0D)) w.witnessGift(npc, t);
            return DONE;
        }

        /** Etwas, wovon ich genug habe: Essen, Erz, Kohle - nie Werkzeug. */
        private ItemStack chooseGift() {
            Container inv = npc.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack s = inv.getItem(i);
                if (s.isEmpty() || s.isDamageableItem() || SocialWorld.value(s) <= 0) continue;
                int total = Inv.count(inv, x -> x.is(s.getItem()));
                if (total >= 4) return inv.removeItem(i, Math.max(1, Math.min(total / 3, 8)));
            }
            return ItemStack.EMPTY;
        }
    }

    /** Heimlich aus einer fremden Kiste nehmen - nur wenn keiner hinsieht. */
    static final class Steal implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        private final BlockPos chest;
        private int phase;
        private int timer;
        private int waited;

        Steal(PlayerJob job, BlockPos chest) {
            this.job = job;
            this.npc = job.npc();
            this.chest = chest;
        }

        @Override
        public String name() {
            return "Schleicht herum";
        }

        @Override
        public int tick() {
            npc.setStatus(name());
            ServerLevel level = job.level();
            if (Storage.containerAt(level, chest) == null) return FAILED;
            if (phase == 0) {
                int r = job.mover().near(chest, 2.5D, false);
                if (r == Mover.FAILED) return FAILED;
                if (r != Mover.ARRIVED) return RUNNING;
                phase = 1;
            }
            if (phase == 1) {
                // Nur wenn mich keiner sieht, der mit der Kiste zu tun hat
                if (watched()) {
                    if (++waited > 240) {
                        npc.mind().giveUpTheft();
                        return FAILED;
                    }
                    return RUNNING;
                }
                Storage.setOpen(level, chest, true);
                phase = 2;
                timer = 0;
            }
            npc.markWorking();
            npc.getLookControl().setLookAt(chest.getX() + 0.5D, chest.getY() + 0.5D, chest.getZ() + 0.5D, 30.0F, 30.0F);
            if (++timer == 10) {
                Container c = Storage.containerAt(level, chest);
                if (c != null) Storage.take(npc, c, SocialWorld::valuable, 24);
                Owner o = owner();
                npc.mind().onStole(chest, o.id, o.name);
            }
            if (timer >= 20) {
                Storage.setOpen(level, chest, false);
                // Wurde ich doch erwischt?
                Owner o = owner();
                List<SocialMind> seen = SocialWorld.witnesses(npc, null, 16.0D);
                for (SocialMind w : seen) w.witnessTheft(npc, o.id, o.name);
                if (!seen.isEmpty()) npc.mind().caughtStealing();
                return DONE;
            }
            return RUNNING;
        }

        private boolean watched() {
            return !SocialWorld.witnesses(npc, null, 16.0D).isEmpty()
                    || !npc.level().getEntitiesOfClass(Player.class, npc.getBoundingBox().inflate(16.0D),
                    p -> !p.isSpectator() && p.distanceToSqr(npc) < 16 * 16 && p.hasLineOfSight(npc)).isEmpty();
        }

        private record Owner(@Nullable UUID id, String name) {}

        private Owner owner() {
            ServerLevel level = job.level();
            AllianceData.Alliance a = npc.mind().alliance();
            if (a != null && chest.equals(a.chest) && a.leader != null) return new Owner(a.leader, a.leaderName());
            for (NpcEntity n : level.getEntitiesOfClass(NpcEntity.class, npc.getBoundingBox().inflate(64.0D))) {
                if (n.npcBrain().job() instanceof PlayerJob pj && chest.equals(pj.chestPos())) return new Owner(n.getUUID(), n.settings.name);
            }
            return new Owner(null, "jemand");
        }

        @Override
        public void abort() {
            if (phase == 2) Storage.setOpen(job.level(), chest, false);
        }
    }

    /** Gelernt: nachts im Haus bleiben. */
    static final class Shelter implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        private final BlockPos inside;
        private int timer;

        Shelter(PlayerJob job, BlockPos inside) {
            this.job = job;
            this.npc = job.npc();
            this.inside = inside;
        }

        @Override
        public String name() {
            return "Bleibt nachts im Haus";
        }

        @Override
        public int tick() {
            npc.setStatus(name());
            if (!job.level().isNight() || ++timer > 1200) return DONE;
            if (npc.blockPosition().distSqr(inside) > 2) {
                int r = job.mover().stand(inside, false);
                if (r == Mover.FAILED && timer > 200) return FAILED;
            }
            return RUNNING;
        }
    }

    /** Zum Buendnis gehen und dort Zeit verbringen. */
    static final class Visit implements Step {
        private final PlayerJob job;
        private final NpcEntity npc;
        private final BlockPos base;
        private final String allianceName;
        private int timer;
        private int walk;

        Visit(PlayerJob job, BlockPos base, String allianceName) {
            this.job = job;
            this.npc = job.npc();
            this.base = base;
            this.allianceName = allianceName;
        }

        @Override
        public String name() {
            return "Besucht den " + allianceName;
        }

        @Override
        public int tick() {
            npc.setStatus(name());
            if (npc.blockPosition().distSqr(base) > 6 * 6) {
                int r = job.mover().near(base, 5.0D, false);
                if (r == Mover.FAILED || ++walk > 1200) return FAILED;
                return RUNNING;
            }
            if (++timer > (npc.mind().debugFast ? 40 : 300)) {
                npc.mind().wantCompany();
                return DONE;
            }
            if (timer % 80 == 1) job.mover().stand(base.offset(npc.getRandom().nextInt(7) - 3, 0, npc.getRandom().nextInt(7) - 3), false, Mover.STROLL);
            return RUNNING;
        }
    }
}
