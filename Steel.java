package dev.visualclient;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Steel: в момент выстрела из лука или броска трезубца наводит снаряд на игрока, ближайшего к прицелу.
 * Камера не поворачивается. Игроки из белого списка (.wl) пропускаются.
 */
public final class Steel {
    private static final double RANGE = 80, GRAVITY = 0.05, DRAG = 0.99;
    private static boolean aimed;

    /** Последние позиции игроков: по ним скорость считается ровнее, чем по одному тику. */
    private static final Map<UUID, Deque<Vec3d>> HISTORY = new HashMap<>();

    public static void tick(MinecraftClient mc) {
        if (!Module.STEEL.enabled || mc.world == null) {
            HISTORY.clear();
            return;
        }
        Map<UUID, Deque<Vec3d>> seen = new HashMap<>();
        for (PlayerEntity p : mc.world.getPlayers()) {
            Deque<Vec3d> d = HISTORY.getOrDefault(p.getUuid(), new ArrayDeque<>());
            Vec3d now = new Vec3d(p.getX(), p.getY(), p.getZ());
            // Телепорт (жемчуг, /spawn): старая история не годится.
            if (!d.isEmpty() && d.peekLast().squaredDistanceTo(now) > 64) d.clear();
            d.addLast(now);
            if (d.size() > 6) d.removeFirst();
            seen.put(p.getUuid(), d);
        }
        HISTORY.clear();
        HISTORY.putAll(seen);
    }

    /** Перед отпусканием предмета: отправляет серверу взгляд на цель. */
    public static void beforeRelease(PlayerEntity user) {
        aimed = false;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!Module.STEEL.enabled || user != mc.player || mc.world == null) return;
        ClientPlayerEntity me = mc.player;
        ItemStack stack = me.getActiveItem();
        double speed;
        if (stack.isOf(Items.BOW)) {
            double f = me.getItemUseTime() / 20.0;
            double power = Math.min(1.0, (f * f + f * 2.0) / 3.0);
            if (power < 0.1) return;
            speed = power * 3.0;
        } else if (stack.isOf(Items.TRIDENT)) {
            // Слишком короткий замах не бросает; с Тягуном летит сам игрок, его не наводим.
            if (me.getItemUseTime() < 10 || EnchantmentHelper.getTridentSpinAttackStrength(stack, me) > 0) return;
            speed = 2.5;
        } else {
            return;
        }

        float[] look = null;
        double bestAngle = Double.MAX_VALUE;
        Vec3d view = me.getRotationVec(1.0f);
        for (PlayerEntity p : mc.world.getPlayers()) {
            if (!Killer.isTarget(me, p) || me.distanceTo(p) > RANGE || !me.canSee(p)) continue;
            Vec3d to = new Vec3d(p.getX(), p.getY() + p.getHeight() * 0.6, p.getZ()).subtract(me.getEyePos());
            double angle = Math.acos(Math.max(-1, Math.min(1, view.dotProduct(to.normalize()))));
            if (angle >= bestAngle) continue;
            float[] solved = solve(me, p, speed);
            if (solved != null) {
                bestAngle = angle;
                look = solved;
            }
        }
        if (look == null) return;
        send(me, look[0], look[1]);
        aimed = true;
    }

    /** После отпускания: возвращает серверу настоящий взгляд. */
    public static void afterRelease() {
        ClientPlayerEntity me = MinecraftClient.getInstance().player;
        if (aimed && me != null) send(me, me.getYaw(), me.getPitch());
        aimed = false;
    }

    private static void send(ClientPlayerEntity me, float yaw, float pitch) {
        if (me.networkHandler == null) return;
        me.networkHandler.sendPacket(new PlayerMoveC2SPacket.LookAndOnGround(yaw, pitch, me.isOnGround(), me.horizontalCollision));
    }

    /** {yaw, pitch} с упреждением и учётом падения; null, если не долетит или путь закрыт блоком. */
    private static float[] solve(ClientPlayerEntity me, PlayerEntity target, double speed) {
        MinecraftClient mc = MinecraftClient.getInstance();
        Vec3d start = new Vec3d(me.getX(), me.getEyeY() - 0.1, me.getZ());
        // Сервер добавляет снаряду реальное перемещение стрелка за тик.
        Vec3d own = new Vec3d(me.getX() - me.lastX, me.isOnGround() ? 0 : me.getY() - me.lastY, me.getZ() - me.lastZ);

        // Задержка: пинг плюс сглаживание чужих игроков на клиенте.
        PlayerListEntry entry = mc.getNetworkHandler() == null ? null
                : mc.getNetworkHandler().getPlayerListEntry(me.getUuid());
        double lag = Math.min(500, entry == null ? 0 : entry.getLatency()) / 50.0 + 2;

        double ticks = start.distanceTo(predict(mc, target, lag)) / speed;
        double yaw = 0, pitch = 0;
        for (int pass = 0; pass < 10; pass++) {
            double carried = (1 - Math.pow(DRAG, ticks)) / (1 - DRAG);
            Vec3d d = predict(mc, target, ticks + lag).subtract(own.multiply(carried)).subtract(start);
            double flat = Math.sqrt(d.x * d.x + d.z * d.z);
            // Идём снизу вверх по градусу, пока не достанем цель: так берётся настильная траектория.
            double high = Double.NaN;
            for (int deg = -89; deg <= 75; deg++) {
                double[] hit = fly(speed, Math.toRadians(deg), flat);
                if (hit != null && hit[0] >= d.y) {
                    high = Math.toRadians(deg);
                    break;
                }
            }
            if (Double.isNaN(high)) return null;
            double low = high - Math.toRadians(1);
            for (int i = 0; i < 20; i++) {
                double mid = (low + high) / 2;
                double[] hit = fly(speed, mid, flat);
                if (hit == null || hit[0] < d.y) low = mid;
                else high = mid;
            }
            double[] hit = fly(speed, high, flat);
            if (hit == null || Math.abs(hit[0] - d.y) > 0.5) return null;
            ticks = hit[1];
            yaw = Math.toDegrees(Math.atan2(d.z, d.x)) - 90;
            pitch = -Math.toDegrees(high);
        }
        if (blocked(mc, me, start, own, speed, Math.toRadians(yaw), Math.toRadians(pitch), ticks)) return null;
        return new float[]{(float) yaw, (float) pitch};
    }

    /** Где окажется середина цели через ticks тиков. */
    private static Vec3d predict(MinecraftClient mc, PlayerEntity t, double ticks) {
        Vec3d now = new Vec3d(t.getX(), t.getY(), t.getZ());
        Deque<Vec3d> h = HISTORY.get(t.getUuid());
        Vec3d vel = Vec3d.ZERO, last = Vec3d.ZERO;
        if (h != null && h.size() > 1) {
            vel = now.subtract(h.peekFirst()).multiply(1.0 / (h.size() - 1));
            last = now.subtract(new Vec3d(t.lastX, t.lastY, t.lastZ));
        }
        double x = vel.x * ticks, z = vel.z * ticks, y = 0;
        if (t.isGliding()) {
            y = vel.y * ticks;
        } else if (!t.isOnGround()) {
            // Прыжок или падение: гравитация игрока до первого блока под ногами.
            double vy = last.y;
            Box box = t.getBoundingBox();
            for (int i = 1; i <= ticks; i++) {
                vy = (vy - 0.08) * 0.98;
                double k = i / ticks;
                if (!mc.world.isSpaceEmpty(t, box.offset(x * k, y + vy, z * k))) break;
                y += vy;
            }
        }
        return now.add(x, y + t.getHeight() * 0.5, z);
    }

    /** Есть ли блок на пути снаряда. */
    private static boolean blocked(MinecraftClient mc, ClientPlayerEntity me, Vec3d pos, Vec3d own,
                                   double speed, double yaw, double pitch, double ticks) {
        Vec3d vel = new Vec3d(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch))
                .multiply(speed).add(own);
        for (double t = 0; t < ticks; t++) {
            Vec3d next = pos.add(vel.multiply(Math.min(1, ticks - t)));
            if (mc.world.raycast(new RaycastContext(pos, next, RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.NONE, me)).getType() != HitResult.Type.MISS) return true;
            pos = next;
            vel = vel.multiply(DRAG).subtract(0, GRAVITY, 0);
        }
        return false;
    }

    /** {высота, тики} в момент, когда снаряд пролетел flat блоков; null, если не долетает. */
    private static double[] fly(double speed, double elevation, double flat) {
        double vx = speed * Math.cos(elevation), vy = speed * Math.sin(elevation);
        double x = 0, y = 0;
        for (int t = 0; t < 160; t++) {
            if (x + vx >= flat) {
                double part = (flat - x) / vx;
                return new double[]{y + vy * part, t + part};
            }
            x += vx;
            y += vy;
            vx *= DRAG;
            vy = vy * DRAG - GRAVITY;
        }
        return null;
    }
}
