package net.primeclient.module;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.math.Vec3d;

import java.util.function.Predicate;

/** Inventar-Helfer für die Module. */
public final class Inv {
    private Inv() {}

    private static MinecraftClient mc() { return MinecraftClient.getInstance(); }

    public static Vec3d pos(Entity e) { return new Vec3d(e.getX(), e.getY(), e.getZ()); }

    public static int selected() { return mc().player.getInventory().getSelectedSlot(); }
    public static void select(int hotbarSlot) { mc().player.getInventory().setSelectedSlot(hotbarSlot); }

    /** Hotbar-Index (0..8) des ersten passenden Items oder -1. */
    public static int hotbar(Predicate<ItemStack> p) {
        for (int i = 0; i < 9; i++) if (p.test(mc().player.getInventory().getStack(i))) return i;
        return -1;
    }

    /** Slot-ID im Spieler-Container (Hotbar 36..44, Inventar 9..35) oder -1. */
    public static int screenSlot(Predicate<ItemStack> p) {
        for (int i = 0; i < 36; i++) {
            if (p.test(mc().player.getInventory().getStack(i))) return i < 9 ? 36 + i : i;
        }
        return -1;
    }

    public static void click(int slotId) {
        MinecraftClient mc = mc();
        mc.interactionManager.clickSlot(mc.player.playerScreenHandler.syncId, slotId, 0, SlotActionType.PICKUP, mc.player);
    }

    public static ItemStack chest() { return mc().player.getEquippedStack(EquipmentSlot.CHEST); }

    private static String path(ItemStack s) { return Registries.ITEM.getId(s.getItem()).getPath(); }

    public static boolean isMace(ItemStack s) { return s.isOf(Items.MACE); }
    public static boolean isCrystal(ItemStack s) { return s.isOf(Items.END_CRYSTAL); }
    public static boolean isTotem(ItemStack s) { return s.isOf(Items.TOTEM_OF_UNDYING); }
    public static boolean isElytra(ItemStack s) { return s.isOf(Items.ELYTRA); }
    public static boolean isChestplate(ItemStack s) { return path(s).endsWith("_chestplate"); }
    public static boolean isAxe(ItemStack s) { return path(s).endsWith("_axe"); }

    /** Tauscht Elytra <-> Brustplatte (Brustplatten-Slot = 6). Gibt false zurück, wenn nichts zum Tauschen da ist. */
    public static boolean swapChest() {
        Predicate<ItemStack> want = isElytra(chest()) ? Inv::isChestplate : Inv::isElytra;
        int slot = screenSlot(want);
        if (slot < 0) return false;
        click(slot);
        click(6);
        click(slot);
        return true;
    }
}
