package dev.visualclient;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.item.CrossbowItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Траектория полёта: предпросмотр для предмета в руке (лук, арбалет, трезубец, жемчуг, зелья, снежки)
 * и путь уже летящих стрел, жемчуга, зелий и т.д.
 * Рисуется поверх экрана: 3D-точки проецируются на экран по позиции и углам камеры.
 */
public final class Trajectory {
    /** Вертикальный FOV последнего кадра мира. Пишется из GameRendererMixin. */
    public static volatile float fov = 70f;

    private static final int MAX_STEPS = 160;
    private static final int MAX_ENTITIES = 12;
    /** Пути летящих снарядов считаются раз в тик, а не каждый кадр. */
    private static final java.util.Map<Integer, Path> CACHE = new java.util.HashMap<>();
    private static long cacheTime = Long.MIN_VALUE;

    private record Shot(double speed, double gravity, double drag, double water, float pitchOffset, int color) { }

    private record Path(List<Vec3d> points, Vec3d end, Entity hit) { }

    private static final Shot ARROW = new Shot(3.0, 0.05, 0.99, 0.6, 0f, 0xFFFFFFFF);
    private static final Shot CROSSBOW = new Shot(3.15, 0.05, 0.99, 0.6, 0f, 0xFFFFFFFF);
    private static final Shot TRIDENT = new Shot(2.5, 0.05, 0.99, 0.99, 0f, 0xFF35D0FF);
    private static final Shot PEARL = new Shot(1.5, 0.03, 0.99, 0.8, 0f, 0xFFB06CFF);
    private static final Shot SNOW = new Shot(1.5, 0.03, 0.99, 0.8, 0f, 0xFFE8F4FF);
    private static final Shot POTION = new Shot(0.5, 0.05, 0.99, 0.8, -20f, 0xFFFF6CC8);
    private static final Shot XP = new Shot(0.7, 0.07, 0.99, 0.8, -20f, 0xFF7CFF7C);

    public static void render(DrawContext ctx, MinecraftClient mc, RenderTickCounter counter) {
        if (!Module.TRAJECTORY.enabled || mc.player == null || mc.world == null) return;
        if (!mc.options.getPerspective().isFirstPerson()) return;
        float tp = counter.getTickProgress(true);
        Cam cam = new Cam(mc, ctx, tp);
        ClientPlayerEntity p = mc.player;

        if (Config.trajMode != 2) {
            Shot shot = heldShot(p);
            if (shot != null) {
                Vec3d lp = p.getLerpedPos(tp);
                Vec3d start = new Vec3d(lp.x, cam.eye.y - 0.1, lp.z);
                double yaw = Math.toRadians(p.getYaw(tp));
                double pitch = Math.toRadians(p.getPitch(tp));
                double pitchShot = Math.toRadians(p.getPitch(tp) + shot.pitchOffset);
                Vec3d dir = new Vec3d(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitchShot),
                        Math.cos(yaw) * Math.cos(pitch)).normalize().multiply(shot.speed);
                Vec3d pv = p.getVelocity();
                dir = dir.add(pv.x, p.isOnGround() ? 0 : pv.y, pv.z);
                Path path = simulate(mc, p, start, dir, shot, true);
                draw(ctx, mc, cam, path, -1, true);
            }
        }

        if (Config.trajMode != 1) {
            int count = 0;
            long now = mc.world.getTime();
            if (now != cacheTime) {
                CACHE.clear();
                cacheTime = now;
            }
            for (Entity e : mc.world.getEntities()) {
                if (count >= MAX_ENTITIES) break;
                if (!(e instanceof ProjectileEntity)) continue;
                Shot shot = entityShot(e);
                if (shot == null) continue;
                Vec3d vel = e.getVelocity();
                if (vel.lengthSquared() < 0.01 || e.squaredDistanceTo(p) > 96 * 96) continue;
                count++;
                Path path = CACHE.computeIfAbsent(e.getId(),
                        id -> simulate(mc, e, e.getLerpedPos(tp), vel, shot, false));
                draw(ctx, mc, cam, path, shot.color, false);
            }
        }
    }

    private static Shot heldShot(ClientPlayerEntity p) {
        for (Hand hand : Hand.values()) {
            ItemStack st = p.getStackInHand(hand);
            if (st.isEmpty()) continue;
            if (st.isOf(Items.BOW)) {
                double power = 1.0;
                if (p.isUsingItem() && p.getActiveHand() == hand) {
                    double f = p.getItemUseTime() / 20.0;
                    power = Math.min(1.0, (f * f + f * 2.0) / 3.0);
                    if (power < 0.1) return null;
                }
                return new Shot(power * 3.0, 0.05, 0.99, 0.6, 0f, 0xFFFFFFFF);
            }
            if (st.isOf(Items.CROSSBOW)) return CrossbowItem.isCharged(st) ? CROSSBOW : null;
            if (st.isOf(Items.TRIDENT)) return TRIDENT;
            if (st.isOf(Items.ENDER_PEARL)) return PEARL;
            if (st.isOf(Items.SNOWBALL) || st.isOf(Items.EGG)) return SNOW;
            if (st.isOf(Items.SPLASH_POTION) || st.isOf(Items.LINGERING_POTION)) return POTION;
            if (st.isOf(Items.EXPERIENCE_BOTTLE)) return XP;
        }
        return null;
    }

    private static Shot entityShot(Entity e) {
        EntityType<?> t = e.getType();
        if (e instanceof PersistentProjectileEntity) return t == EntityType.TRIDENT ? TRIDENT : ARROW;
        if (t == EntityType.ENDER_PEARL) return PEARL;
        if (t == EntityType.SNOWBALL || t == EntityType.EGG) return SNOW;
        if (t == EntityType.SPLASH_POTION || t == EntityType.LINGERING_POTION) return POTION;
        if (t == EntityType.EXPERIENCE_BOTTLE) return XP;
        return null;
    }

    private static Path simulate(MinecraftClient mc, Entity src, Vec3d start, Vec3d startVel, Shot s,
                                 boolean checkEntities) {
        List<Vec3d> pts = new ArrayList<>();
        pts.add(start);
        Vec3d pos = start, vel = startVel;
        Entity hit = null;
        for (int i = 0; i < MAX_STEPS; i++) {
            Vec3d next = pos.add(vel);
            BlockHitResult bh = mc.world.raycast(new RaycastContext(pos, next,
                    RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, src));
            Vec3d end = next;
            boolean blockHit = bh.getType() != HitResult.Type.MISS;
            if (blockHit) end = bh.getPos();
            if (checkEntities) {
                Box box = new Box(pos, end).expand(1.0);
                double best = Double.MAX_VALUE;
                for (Entity e : mc.world.getOtherEntities(src, box,
                        x -> x instanceof LivingEntity && x.isAlive() && !x.isSpectator())) {
                    Optional<Vec3d> r = e.getBoundingBox().expand(0.3).raycast(pos, end);
                    if (r.isPresent()) {
                        double d = pos.squaredDistanceTo(r.get());
                        if (d < best) {
                            best = d;
                            hit = e;
                            end = r.get();
                        }
                    }
                }
            }
            pts.add(end);
            if (hit != null || blockHit) return new Path(pts, end, hit);
            pos = next;
            boolean water = mc.world.getFluidState(BlockPos.ofFloored(pos)).isIn(FluidTags.WATER);
            vel = vel.multiply(water ? s.water : s.drag).subtract(0, s.gravity, 0);
            if (pos.y < mc.world.getBottomY() - 8) break;
        }
        return new Path(pts, pts.get(pts.size() - 1), null);
    }

    /** color == -1: цвет из градиента темы. Свечение, яркая сердцевина, бегущие искры и кольцо в точке падения. */
    private static void draw(DrawContext ctx, MinecraftClient mc, Cam cam, Path path, int color, boolean mine) {
        List<Vec3d> pts = path.points;
        int n = pts.size();
        if (n < 2) return;
        double time = (System.currentTimeMillis() % 100000L) / 1000.0;
        // Три прохода: широкое свечение, ореол, тонкая сердцевина.
        float[][] layers = {{5.0f, 0.12f}, {2.6f, 0.30f}, {1.1f, 1.0f}};
        for (float[] layer : layers) {
            // FastMode: только сердцевина, без свечения и искр.
            if ((Module.FAST_MODE.enabled || Optimizer.level >= 2) && layer[0] > 2f) continue;
            double[] prev = cam.project(pts.get(0));
            for (int i = 1; i < n; i++) {
                double[] cur = cam.project(pts.get(i));
                if (prev != null && cur != null) {
                    float t = i / (float) n;
                    int c = color == -1 ? Config.grad(t) : color;
                    if (layer[0] < 2f) c = Ui.mix(c, 0xFFFFFFFF, 0.35f);
                    line(ctx, prev, cur, layer[0] * (1f - t * 0.45f), Ui.fade(c, layer[1] * (1f - t * 0.35f)));
                }
                prev = cur;
            }
        }
        // Искры бегут по пути в сторону падения: сразу видно направление полёта.
        for (double d = (time * 8.0) % 3.0; !Module.FAST_MODE.enabled && Optimizer.level < 2 && d < n - 1; d += 3.0) {
            int i = (int) d;
            double[] q = cam.project(pts.get(i).lerp(pts.get(i + 1), d - i));
            if (q != null) dot(ctx, q[0], q[1], 1.6f, 0xFFFFFFFF);
        }

        int c = path.hit != null ? 0xFFFF4455 : (color == -1 ? Config.accent() : color);
        // Кольцо лежит в мире горизонтально и пульсирует.
        double pulse = 0.5 + 0.5 * Math.sin(time * 5.0);
        ring(ctx, cam, path.end, 0.35, 1.8f, c);
        ring(ctx, cam, path.end, 0.55 + pulse * 0.25, 1.0f, Ui.fade(c, (float) (0.8 - pulse * 0.5)));

        double[] q = cam.project(path.end);
        if (q == null) return;
        int mx = (int) q[0], my = (int) q[1];
        dot(ctx, q[0], q[1], 3f, c);
        dot(ctx, q[0], q[1], 1.4f, 0xFFFFFFFF);
        // n - 1 шагов симуляции = тики полёта.
        String label = String.format(Locale.ROOT, "%.1fm · %.1fs", path.end.distanceTo(cam.eye), (n - 1) / 20.0);
        if (path.hit != null) label = path.hit.getName().getString() + "  " + label;
        int tw = mc.textRenderer.getWidth(label);
        Ui.rrect(ctx, mx - tw / 2 - 4, my + 8, tw + 8, 13, 3, 0xA0101018);
        ctx.drawCenteredTextWithShadow(mc.textRenderer, label, mx, my + 11, 0xFFFFFFFF);
    }

    static void ring(DrawContext ctx, Cam cam, Vec3d center, double radius, float width, int color) {
        double[] prev = null;
        for (int i = 0; i <= 32; i++) {
            double a = Math.PI * 2 * i / 32;
            double[] cur = cam.project(center.add(Math.cos(a) * radius, 0.03, Math.sin(a) * radius));
            if (prev != null && cur != null) line(ctx, prev, cur, width, color);
            prev = cur;
        }
    }

    /** Гладкий отрезок заданной толщины: повёрнутый прямоугольник с точностью в четверть пикселя. */
    static void line(DrawContext ctx, double[] a, double[] b, float width, int color) {
        double dx = b[0] - a[0], dy = b[1] - a[1];
        double len = Math.sqrt(dx * dx + dy * dy);
        if (len > 500 || len < 0.05) return;
        // Отрезки целиком за краем экрана не рисуются.
        int w = ctx.getScaledWindowWidth(), h = ctx.getScaledWindowHeight();
        if ((a[0] < 0 && b[0] < 0) || (a[1] < 0 && b[1] < 0) || (a[0] > w && b[0] > w) || (a[1] > h && b[1] > h)) return;
        var m = ctx.getMatrices();
        m.pushMatrix();
        m.translate((float) a[0], (float) a[1]);
        m.rotate((float) Math.atan2(dy, dx));
        m.scale(0.25f, 0.25f);
        int half = Math.max(1, Math.round(width * 2f));
        ctx.fill(0, -half, (int) Math.ceil(len * 4), half, color);
        m.popMatrix();
    }

    private static void dot(DrawContext ctx, double x, double y, float radius, int color) {
        var m = ctx.getMatrices();
        m.pushMatrix();
        m.translate((float) x, (float) y);
        m.rotate((float) (Math.PI / 4));
        m.scale(0.25f, 0.25f);
        int r = Math.round(radius * 3f);
        ctx.fill(-r, -r, r, r, color);
        m.popMatrix();
    }

    /** Полёт жемчуга. null, если точка падения не найдена (улетел за пределы расчёта). */
    static Landing pearlLanding(MinecraftClient mc, Entity src, Vec3d start, Vec3d velocity) {
        Path path = simulate(mc, src, start, velocity, PEARL, false);
        if (path.points.size() > MAX_STEPS) return null;
        return new Landing(path.end, path.points.size() - 1);
    }

    record Landing(Vec3d pos, int ticks) { }

    /** Камера от первого лица: проецирует точку мира в координаты экрана (масштабированные пиксели). */
    static final class Cam {
        final Vec3d eye;
        final double fx, fy, fz, rx, rz, ux, uy, uz, tan, aspect;
        final int w, h;

        Cam(MinecraftClient mc, DrawContext ctx, float tp) {
            ClientPlayerEntity p = mc.player;
            eye = p.getLerpedPos(tp).add(0, p.getEyeHeight(p.getPose()), 0);
            double yaw = Math.toRadians(p.getYaw(tp)), pitch = Math.toRadians(p.getPitch(tp));
            fx = -Math.sin(yaw) * Math.cos(pitch);
            fy = -Math.sin(pitch);
            fz = Math.cos(yaw) * Math.cos(pitch);
            rx = -Math.cos(yaw);
            rz = -Math.sin(yaw);
            // up = right x forward (right.y = 0)
            ux = -rz * fy;
            uy = rz * fx - rx * fz;
            uz = rx * fy;
            tan = Math.tan(Math.toRadians(fov) / 2.0);
            aspect = mc.getWindow().getFramebufferWidth() / (double) Math.max(1, mc.getWindow().getFramebufferHeight());
            w = ctx.getScaledWindowWidth();
            h = ctx.getScaledWindowHeight();
        }

        double[] project(Vec3d v) {
            double dx = v.x - eye.x, dy = v.y - eye.y, dz = v.z - eye.z;
            double z = dx * fx + dy * fy + dz * fz;
            if (z < 0.05) return null;
            double x = dx * rx + dz * rz;
            double y = dx * ux + dy * uy + dz * uz;
            double nx = x / (z * tan * aspect), ny = y / (z * tan);
            return new double[]{(nx * 0.5 + 0.5) * w, (0.5 - ny * 0.5) * h};
        }
    }
}
