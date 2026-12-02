package net.primeclient.module.impl;

import net.minecraft.block.Blocks;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.primeclient.module.Feature;
import net.primeclient.module.Inv;

/** Setzt End Crystals auf Obsidian/Bedrock neben dem nächsten Spieler und zerstört sie (einfache Variante ohne Schadensberechnung). */
public final class AutoCrystal extends Feature {
    private int cooldown;
    private int prevSlot = -1;

    public AutoCrystal() {
        super("autocrystal", "AutoCrystal", Category.COMBAT, "Setzt End Crystals neben Gegnern und zerstört sie.");
        bool("place", "Platzieren", true);
        bool("breakCrystals", "Zerstören", true);
        bool("autoSwitch", "Auto-Wechsel zu Crystals", true);
        bool("switchBack", "Zurückwechseln", true);
        number("targetRange", "Zielreichweite", 3, 12, 8);
        number("placeRange", "Reichweite", 2, 6, 4.5);
        number("delay", "Verzögerung (Ticks)", 0, 10, 2);
        number("minSelfDistance", "Mindestabstand zu dir", 1, 6, 2.5);
    }

    @Override
    public void onTick() {
        ClientPlayerEntity p = mc.player;
        ClientWorld w = mc.world;
        if (p == null || w == null || mc.interactionManager == null) return;

        if (prevSlot >= 0) {
            if (getBool("switchBack")) Inv.select(prevSlot);
            prevSlot = -1;
        }
        if (cooldown > 0) { cooldown--; return; }

        double range = getNum("placeRange");
        double minSelf = getNum("minSelfDistance");
        Vec3d eye = p.getEyePos();
        Vec3d me = Inv.pos(p);

        if (getBool("breakCrystals")) {
            EndCrystalEntity best = null;
            double bd = Double.MAX_VALUE;
            for (EndCrystalEntity c : w.getEntitiesByClass(EndCrystalEntity.class, p.getBoundingBox().expand(range + 1), e -> e.isAlive())) {
                Vec3d cp = Inv.pos(c);
                double d = eye.distanceTo(cp);
                if (d > range || me.distanceTo(cp) < minSelf) continue;
                if (d < bd) { bd = d; best = c; }
            }
            if (best != null) {
                mc.interactionManager.attackEntity(p, best);
                p.swingHand(Hand.MAIN_HAND);
                cooldown = (int) getNum("delay");
                return;
            }
        }
        if (!getBool("place")) return;

        PlayerEntity target = null;
        double td = Double.MAX_VALUE;
        for (PlayerEntity o : w.getPlayers()) {
            if (o == p || !o.isAlive() || o.isSpectator()) continue;
            double d = p.distanceTo(o);
            if (d <= getNum("targetRange") && d < td) { td = d; target = o; }
        }
        if (target == null) return;

        Vec3d tpos = Inv.pos(target);
        BlockPos tp = target.getBlockPos();
        BlockPos bestPos = null;
        double bestScore = Double.MAX_VALUE;
        for (int dx = -3; dx <= 3; dx++)
            for (int dy = -3; dy <= 0; dy++)
                for (int dz = -3; dz <= 3; dz++) {
                    BlockPos base = tp.add(dx, dy, dz);
                    var st = w.getBlockState(base);
                    if (!(st.isOf(Blocks.OBSIDIAN) || st.isOf(Blocks.BEDROCK))) continue;
                    if (!w.getBlockState(base.up()).isAir() || !w.getBlockState(base.up(2)).isAir()) continue;
                    if (eye.distanceTo(Vec3d.ofCenter(base)) > range) continue;
                    Vec3d center = Vec3d.ofCenter(base.up());
                    double selfD = me.distanceTo(center);
                    if (selfD < minSelf) continue;
                    double tD = tpos.distanceTo(center);
                    if (tD > 3.5) continue;
                    if (!w.getOtherEntities(null, new Box(base.up())).isEmpty()) continue;
                    double score = tD - selfD * 0.15;
                    if (score < bestScore) { bestScore = score; bestPos = base; }
                }
        if (bestPos == null) return;

        Hand hand = null;
        if (p.getOffHandStack().isOf(Items.END_CRYSTAL)) hand = Hand.OFF_HAND;
        else if (p.getMainHandStack().isOf(Items.END_CRYSTAL)) hand = Hand.MAIN_HAND;
        else if (getBool("autoSwitch")) {
            int s = Inv.hotbar(Inv::isCrystal);
            if (s >= 0) { prevSlot = Inv.selected(); Inv.select(s); hand = Hand.MAIN_HAND; }
        }
        if (hand == null) return;

        BlockHitResult hit = new BlockHitResult(Vec3d.ofCenter(bestPos).add(0, 0.5, 0), Direction.UP, bestPos, false);
        mc.interactionManager.interactBlock(p, hand, hit);
        p.swingHand(hand);
        cooldown = (int) getNum("delay");
    }

    @Override
    public void onDisable() { prevSlot = -1; }
}
