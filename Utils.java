package dev.visualclient;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.DeathScreen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;

import java.util.function.Predicate;

/** AutoTool, ElytraHelp (надеть/снять элитру), AutoWeapon, AutoGapple, AutoEat, AutoArmor, AutoRespawn. */
public final class Utils {
    private static int toolSlot = -1, useSlot = -1, armorWait;
    private static Module using;

    public static void tick(MinecraftClient mc) {
        ClientPlayerEntity p = mc.player;
        if (p == null || mc.world == null || mc.interactionManager == null || Panic.on) {
            stopUsing(mc);
            toolSlot = -1;
            return;
        }
        if (Module.AUTO_RESPAWN.enabled && mc.currentScreen instanceof DeathScreen) {
            p.requestRespawn();
            mc.setScreen(null);
            return;
        }
        if (mc.currentScreen != null || !p.isAlive()) {
            stopUsing(mc);
            return;
        }
        autoTool(mc, p);
        autoWeapon(mc, p);
        autoUse(mc, p);
        autoArmor(mc, p);
    }

    private static int hotbar(PlayerInventory inv, Predicate<ItemStack> test) {
        for (int i = 0; i < 9; i++) {
            if (test.test(inv.getStack(i))) return i;
        }
        return -1;
    }

    /** Пока ломаете блок, берёт самый быстрый инструмент из хотбара, потом возвращает слот. */
    private static void autoTool(MinecraftClient mc, ClientPlayerEntity p) {
        PlayerInventory inv = p.getInventory();
        boolean mining = Module.AUTO_TOOL.enabled && mc.options.attackKey.isPressed()
                && mc.crosshairTarget instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK;
        if (!mining) {
            if (toolSlot != -1) inv.setSelectedSlot(toolSlot);
            toolSlot = -1;
            return;
        }
        var state = mc.world.getBlockState(((BlockHitResult) mc.crosshairTarget).getBlockPos());
        int current = inv.getSelectedSlot(), best = current;
        float speed = inv.getStack(current).getMiningSpeedMultiplier(state);
        for (int i = 0; i < 9; i++) {
            float s = inv.getStack(i).getMiningSpeedMultiplier(state);
            if (s > speed) {
                speed = s;
                best = i;
            }
        }
        if (best != current) {
            if (toolSlot == -1) toolSlot = current;
            inv.setSelectedSlot(best);
        }
    }

    /** При ударе по существу берёт меч, а если меча нет, топор. */
    private static void autoWeapon(MinecraftClient mc, ClientPlayerEntity p) {
        if (!Module.AUTO_WEAPON.enabled || !mc.options.attackKey.isPressed()) return;
        if (!(mc.crosshairTarget instanceof EntityHitResult hit) || !(hit.getEntity() instanceof LivingEntity)) return;
        int slot = hotbar(p.getInventory(), s -> s.isIn(ItemTags.SWORDS));
        if (slot < 0) slot = hotbar(p.getInventory(), s -> s.isIn(ItemTags.AXES));
        if (slot >= 0) p.getInventory().setSelectedSlot(slot);
    }

    private static boolean isGapple(ItemStack s) {
        return s.isOf(Items.GOLDEN_APPLE) || s.isOf(Items.ENCHANTED_GOLDEN_APPLE);
    }

    private static boolean isFood(ItemStack s) {
        return s.get(DataComponentTypes.FOOD) != null && !isGapple(s) && !s.isOf(Items.CHORUS_FRUIT)
                && !s.isOf(Items.ROTTEN_FLESH) && !s.isOf(Items.SPIDER_EYE) && !s.isOf(Items.PUFFERFISH)
                && !s.isOf(Items.POISONOUS_POTATO);
    }

    /** AutoGapple при низком HP, AutoEat при голоде: выбирает еду и держит «использовать». */
    private static void autoUse(MinecraftClient mc, ClientPlayerEntity p) {
        PlayerInventory inv = p.getInventory();
        Module want = null;
        int slot = -1;
        if (Module.AUTO_GAPPLE.enabled && p.getHealth() <= Config.opt("gapple.hp", 10)) {
            slot = hotbar(inv, Utils::isGapple);
            if (slot >= 0) want = Module.AUTO_GAPPLE;
        }
        if (want == null && Module.AUTO_EAT.enabled
                && p.getHungerManager().getFoodLevel() <= Config.opt("eat.level", 14)) {
            slot = hotbar(inv, Utils::isFood);
            if (slot >= 0) want = Module.AUTO_EAT;
        }
        if (want == null) {
            stopUsing(mc);
            return;
        }
        if (using == null) useSlot = inv.getSelectedSlot();
        using = want;
        inv.setSelectedSlot(slot);
        mc.options.useKey.setPressed(true);
    }

    private static void stopUsing(MinecraftClient mc) {
        if (using == null) return;
        using = null;
        mc.options.useKey.setPressed(false);
        if (mc.player != null && useSlot >= 0) mc.player.getInventory().setSelectedSlot(useSlot);
        useSlot = -1;
    }

    /** Надевает броню из инвентаря в пустые слоты (Shift-клик). */
    private static void autoArmor(MinecraftClient mc, ClientPlayerEntity p) {
        if (armorWait > 0) armorWait--;
        if (!Module.AUTO_ARMOR.enabled || armorWait > 0 || p.currentScreenHandler != p.playerScreenHandler) return;
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        var tags = java.util.List.of(ItemTags.HEAD_ARMOR, ItemTags.CHEST_ARMOR, ItemTags.LEG_ARMOR, ItemTags.FOOT_ARMOR);
        for (int a = 0; a < 4; a++) {
            if (!p.getEquippedStack(slots[a]).isEmpty()) continue;
            for (int i = 0; i < 36; i++) {
                if (!p.getInventory().getStack(i).isIn(tags.get(a))) continue;
                mc.interactionManager.clickSlot(p.playerScreenHandler.syncId, i < 9 ? 36 + i : i, 0,
                        SlotActionType.QUICK_MOVE, p);
                armorWait = 10;
                return;
            }
        }
    }

    /** ElytraHelp: по бинду меняет нагрудник на элитру и обратно. Берёт из хотбара или инвентаря. */
    public static void swapElytra(MinecraftClient mc) {
        ClientPlayerEntity p = mc.player;
        if (p == null || mc.interactionManager == null || p.currentScreenHandler != p.playerScreenHandler) return;
        boolean wearing = p.getEquippedStack(EquipmentSlot.CHEST).isOf(Items.ELYTRA);
        Predicate<ItemStack> test = wearing ? s -> s.isIn(ItemTags.CHEST_ARMOR) : s -> s.isOf(Items.ELYTRA);
        int found = -1;
        for (int i = 0; i < 36 && found < 0; i++) {
            if (test.test(p.getInventory().getStack(i))) found = i;
        }
        if (found < 0) {
            p.sendMessage(Text.literal(wearing ? "§cНагрудник не найден" : "§cЭлитра не найдена"), true);
            return;
        }
        int sync = p.playerScreenHandler.syncId, held = p.getInventory().getSelectedSlot();
        // Слот 6 в инвентаре игрока: нагрудник. SWAP меняет слот с ячейкой хотбара.
        if (found < 9) {
            mc.interactionManager.clickSlot(sync, 6, found, SlotActionType.SWAP, p);
        } else {
            mc.interactionManager.clickSlot(sync, found, held, SlotActionType.SWAP, p);
            mc.interactionManager.clickSlot(sync, 6, held, SlotActionType.SWAP, p);
            mc.interactionManager.clickSlot(sync, found, held, SlotActionType.SWAP, p);
        }
        p.sendMessage(Text.literal(wearing ? "§aНадет нагрудник" : "§aНадета элитра"), true);
    }
}
