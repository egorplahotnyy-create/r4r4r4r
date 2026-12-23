package dev.visualclient;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.TntEntity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

import java.util.List;

/** Функции v42: предупреждения об опасности и полезные сведения. */
public final class Sense {
    private static final int[] wait = new int[8];
    private static float lastHealth = -1, lastDamage;
    private static int hostiles, mobs, items, stopwatch;
    private static double travelled;
    private static Vec3d last, base;

    private static void warn(MinecraftClient mc, int id, boolean active, String text) {
        if (!active || wait[id] > 0) return;
        wait[id] = 60;
        mc.player.sendMessage(Text.literal(text), true);
        mc.getSoundManager().play(PositionedSoundInstance.master(
                SoundEvent.of(Identifier.of("minecraft", "block.note_block.pling")), 1.3f));
    }

    public static void tick(MinecraftClient mc) {
        ClientPlayerEntity p = mc.player;
        if (p == null || mc.world == null || Panic.on) {
            lastHealth = -1;
            last = null;
            base = null;
            stopwatch = 0;
            travelled = 0;
            return;
        }
        for (int i = 0; i < wait.length; i++) if (wait[i] > 0) wait[i]--;

        float health = p.getHealth();
        if (lastHealth >= 0 && health < lastHealth) lastDamage = lastHealth - health;
        lastHealth = health;

        Vec3d now = new Vec3d(p.getX(), p.getY(), p.getZ());
        // Скачок больше 10 блоков за тик: это телепорт, а не ходьба.
        if (last != null && now.distanceTo(last) < 10) travelled += now.distanceTo(last);
        last = now;

        stopwatch = Module.STOPWATCH.enabled ? stopwatch + 1 : 0;
        if (!Module.BASE_DIST.enabled) base = null;
        else if (base == null) base = now;

        boolean arrow = false, pearl = false, creeper = false;
        int fuse = -1;
        hostiles = mobs = items = 0;
        for (Entity e : mc.world.getEntities()) {
            if (e == p) continue;
            double d = p.distanceTo(e);
            if (d > 32) continue;
            if (e instanceof HostileEntity) hostiles++;
            if (e instanceof net.minecraft.entity.mob.MobEntity) mobs++;
            if (e instanceof ItemEntity) items++;
            if (e instanceof CreeperEntity && d < 6) creeper = true;
            if (e instanceof TntEntity tnt && d < 8) fuse = tnt.getFuse();
            if (e.getType() == EntityType.ENDER_PEARL && d < 24) pearl = true;
            if ((e.getType() == EntityType.ARROW || e.getType() == EntityType.SPECTRAL_ARROW) && d < 20) {
                Vec3d v = e.getVelocity();
                Vec3d toMe = now.add(0, 1, 0).subtract(e.getX(), e.getY(), e.getZ());
                // Стрела быстрая и летит почти прямо в игрока.
                if (v.lengthSquared() > 0.5 && v.normalize().dotProduct(toMe.normalize()) > 0.95) arrow = true;
            }
        }

        warn(mc, 0, Module.ARROW_WARN.enabled && arrow, "§cВ вас летит стрела!");
        warn(mc, 1, Module.PEARL_WARN.enabled && pearl, "§dРядом летит эндер-жемчуг");
        warn(mc, 2, Module.CREEPER_WARN.enabled && creeper, "§aРядом крипер!");
        warn(mc, 3, Module.TNT_WARN.enabled && fuse >= 0,
                String.format("§cДинамит рядом: %.1f с", fuse / 20.0));
        warn(mc, 4, Module.FALL_WARN.enabled && p.fallDistance > 8 && !p.isGliding() && !p.getAbilities().flying,
                "§cОпасное падение!");
        warn(mc, 5, Module.FIRE_WARN.enabled && p.isOnFire(), "§6Вы горите!");
        warn(mc, 6, Module.AIR_WARN.enabled && p.getAir() < p.getMaxAir() / 4, "§bЗаканчивается воздух!");
        warn(mc, 7, Module.HUNGER_WARN.enabled && p.getHungerManager().getFoodLevel() <= 6, "§eПора поесть");
    }

    private static int count(ClientPlayerEntity p, Item item) {
        int n = 0;
        for (int i = 0; i < 36; i++) {
            if (p.getInventory().getStack(i).isOf(item)) n += p.getInventory().getStack(i).getCount();
        }
        return n;
    }

    /** Строки для InfoPanel. */
    public static void lines(MinecraftClient mc, ClientPlayerEntity p, List<String> lines) {
        if (Module.LAST_DAMAGE.enabled) lines.add(String.format("Последний урон: %.1f", lastDamage));
        if (Module.MOB_COUNT.enabled) lines.add("Враждебных мобов рядом: " + hostiles);
        if (Module.ENTITY_COUNT.enabled) lines.add("Всего мобов рядом: " + mobs);
        if (Module.DROP_COUNT.enabled) lines.add("Предметов на земле: " + items);
        if (Module.XP_INFO.enabled) {
            lines.add("Уровень " + p.experienceLevel + " (" + (int) (p.experienceProgress * 100) + "%)");
        }
        if (Module.WEATHER.enabled) {
            lines.add("Погода: " + (mc.world.isThundering() ? "гроза" : mc.world.isRaining() ? "дождь" : "ясно"));
        }
        long day = mc.world.getTimeOfDay() % 24000;
        if (Module.DAY_TIMER.enabled) {
            boolean night = day >= 13000 && day < 23000;
            long left = ((night ? 23000 : 13000) - day + 24000) % 24000 / 20;
            lines.add((night ? "До утра: " : "До ночи: ") + String.format("%d:%02d", left / 60, left % 60));
        }
        if (Module.SLEEP_INFO.enabled) {
            lines.add(day >= 12542 && day < 23460 || mc.world.isThundering() ? "Можно спать" : "Спать пока рано");
        }
        if (Module.STOPWATCH.enabled) {
            lines.add(String.format("Секундомер: %d:%02d", stopwatch / 1200, stopwatch / 20 % 60));
        }
        if (Module.TRAVELLED.enabled) lines.add(String.format("Пройдено: %.0f м", travelled));
        if (Module.BASE_DIST.enabled && base != null) {
            lines.add(String.format("До базы: %.0f м", Math.hypot(p.getX() - base.x, p.getZ() - base.z)));
        }
        if (Module.ORES.enabled) {
            lines.add("Алмазы: " + count(p, Items.DIAMOND) + "  Изумруды: " + count(p, Items.EMERALD));
            lines.add("Железо: " + count(p, Items.IRON_INGOT) + "  Золото: " + count(p, Items.GOLD_INGOT));
        }
    }
}
