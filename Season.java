package dev.visualclient;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Зимние и реалистичные визуалы. Всё видно только на этом клиенте. */
public final class Season {
    private static final int[] LIGHTS = {0xFFFF4040, 0xFFFFD23F, 0xFF40E070, 0xFF40A0FF};
    private static boolean air;

    private static void add(MinecraftClient mc, ParticleEffect type, double x, double y, double z, double vx, double vy, double vz) {
        mc.particleManager.addParticle(type, x, y, z, vx, vy, vz);
    }

    private static double spread(double r) {
        return (Math.random() - 0.5) * 2 * r;
    }

    public static void tick(MinecraftClient mc, ClientPlayerEntity p, int tick) {
        double x = p.getX(), y = p.getY(), z = p.getZ();
        sky(mc, x, y, z, tick);
        if (Module.AMBIENCE.enabled && mc.world != null) mc.world.setTime(mc.world.getTime(), 18000, false);
        if (Module.SNOWFALL.enabled) {
            for (int i = 0; i < 12; i++) add(mc, ParticleTypes.SNOWFLAKE, x + spread(10), y + 3 + Math.random() * 4, z + spread(10), 0.02, -0.08, 0);
        }
        if (Module.NY_FIREWORKS.enabled && tick % 30 == 0) {
            double fx = x + spread(16), fy = y + 10 + Math.random() * 6, fz = z + spread(16);
            var color = new DustParticleEffect(LIGHTS[(tick / 30) % 4] & 0xFFFFFF, 2f);
            for (int i = 0; i < 80; i++) {
                double a = Math.random() * Math.PI * 2, h = spread(1), r = Math.sqrt(1 - h * h) * 3;
                add(mc, color, fx + Math.cos(a) * r, fy + h * 3, fz + Math.sin(a) * r, 0, 0, 0);
                if (i % 3 == 0) add(mc, ParticleTypes.FIREWORK, fx, fy, fz, Math.cos(a) * r * 0.08, h * 0.25, Math.sin(a) * r * 0.08);
            }
        }
        if (Module.CHINA_HAT.enabled && tick % 4 == 0) {
            var color = new DustParticleEffect(Config.accent() & 0xFFFFFF, 0.5f);
            for (int ring = 1; ring <= 3; ring++) {
                for (int i = 0; i < ring * 8; i++) {
                    double a = i * Math.PI / (ring * 4), r = ring * 0.2;
                    add(mc, color, x + Math.cos(a) * r, y + p.getHeight() + 0.45 - ring * 0.1, z + Math.sin(a) * r, 0, 0, 0);
                }
            }
        }
        if (Module.BREATH.enabled && tick % 60 < 8) {
            var look = p.getRotationVector();
            add(mc, ParticleTypes.CLOUD, x + look.x * 0.5, p.getEyeY() - 0.2 + look.y * 0.5, z + look.z * 0.5,
                    look.x * 0.03, 0.005, look.z * 0.03);
        }
        if (Module.LAND_DUST.enabled && air && p.isOnGround()) {
            for (int i = 0; i < 16; i++) add(mc, ParticleTypes.POOF, x + spread(0.5), y + 0.1, z + spread(0.5), spread(0.08), 0.01, spread(0.08));
        }
        air = !p.isOnGround();
        if (Module.SPLASH_FX.enabled && p.isTouchingWater() && p.getVelocity().horizontalLengthSquared() > 0.003) {
            for (int i = 0; i < 6; i++) add(mc, ParticleTypes.SPLASH, x + spread(0.4), y + 0.4, z + spread(0.4), 0, 0.1, 0);
        }
    }

    private static void sky(MinecraftClient mc, double x, double y, double z, int tick) {
        if (Module.AURORA.enabled && tick % 8 == 0) {
            int[] colors = {0x30FF90, 0x30E0D0, 0x8060FF};
            for (int band = 0; band < 3; band++) {
                for (int i = -30; i <= 30; i += 2) {
                    double wave = Math.sin(i * 0.15 + tick * 0.02 + band * 2) * 5;
                    for (int k = 0; k < 4; k++) {
                        add(mc, new DustParticleEffect(colors[(band + k / 2) % 3], 4f), x + i, y + 24 + k * 1.5 + band * 2,
                                z - 24 + band * 14 + wave, 0, 0, 0);
                    }
                }
            }
        }
        if (Module.SPACE.enabled) {
            if (mc.world != null) mc.world.setTime(mc.world.getTime(), 18000, false);
            for (int i = 0; i < 6; i++) add(mc, ParticleTypes.END_ROD, x + spread(40), y + 18 + Math.random() * 14, z + spread(40), 0, 0, 0);
            if (tick % 3 == 0) {
                double a = Math.random() * Math.PI * 2, r = Math.random() * 14;
                add(mc, new DustParticleEffect(Math.random() < 0.5 ? 0x8040E0 : 0x3060FF, 4f),
                        x + Math.cos(a) * r * 2, y + 30 + spread(2), z + Math.sin(a) * r, 0, 0, 0);
            }
        }
        if (Module.COMETS.enabled && tick % 25 < 10) {
            int n = tick / 25;
            double sx = x + Math.sin(n * 7.3) * 25 + (tick % 25) * 1.6, sy = y + 30 - (tick % 25) * 0.7;
            for (int i = 0; i < 5; i++) add(mc, ParticleTypes.END_ROD, sx - i * 0.3, sy + i * 0.13, z + Math.cos(n * 4.1) * 25, 0, 0, 0);
        }
        if (Module.MIST.enabled) {
            for (int i = 0; i < 2; i++) add(mc, ParticleTypes.CLOUD, x + spread(14), y + 0.3, z + spread(14), spread(0.02), 0, spread(0.02));
        }
        if (Module.BLOCK_OVERLAY.enabled && tick % 6 == 0 && mc.crosshairTarget instanceof net.minecraft.util.hit.BlockHitResult hit
                && hit.getType() == net.minecraft.util.hit.HitResult.Type.BLOCK) {
            var b = hit.getBlockPos();
            var color = new DustParticleEffect(Config.accent() & 0xFFFFFF, 0.4f);
            for (int i = 0; i <= 6; i++) {
                double t = i / 6.0;
                for (int u = 0; u <= 1; u++) {
                    for (int v = 0; v <= 1; v++) {
                        add(mc, color, b.getX() + t, b.getY() + u, b.getZ() + v, 0, 0, 0);
                        add(mc, color, b.getX() + u, b.getY() + t, b.getZ() + v, 0, 0, 0);
                        add(mc, color, b.getX() + u, b.getY() + v, b.getZ() + t, 0, 0, 0);
                    }
                }
            }
        }
    }

    public static void render(DrawContext ctx, MinecraftClient mc) {
        int w = ctx.getScaledWindowWidth(), h = ctx.getScaledWindowHeight();
        if (Module.SHADER_HANDS.enabled && mc.options.getPerspective().isFirstPerson()) {
            float pulse = 0.7f + 0.3f * (float) Math.sin(System.currentTimeMillis() / 600.0);
            int color = Ui.fade(0x70000000 | (Config.accent() & 0xFFFFFF), pulse);
            for (int i = 0; i < w / 3; i += 3) {
                float k = 1f - i / (w / 3f);
                int c = Ui.fade(color, k * k);
                ctx.fillGradient(i, h - h / 3, i + 3, h, c & 0xFFFFFF, c);
                ctx.fillGradient(w - i - 3, h - h / 3, w - i, h, c & 0xFFFFFF, c);
            }
        }
        if (Module.VIGNETTE.enabled) {
            ctx.fill(0, 0, w, h / 12, 0xFF000000);
            ctx.fill(0, h - h / 12, w, h, 0xFF000000);
        }
        if (Module.FROST.enabled) {
            for (int i = 0; i < 24; i++) {
                int c = ((60 - i * 5 / 2) << 24) | 0xD8F0FF;
                ctx.fill(i, i, w - i, i + 1, c);
                ctx.fill(i, h - i - 1, w - i, h - i, c);
                ctx.fill(i, i + 1, i + 1, h - i - 1, c);
                ctx.fill(w - i - 1, i + 1, w - i, h - i - 1, c);
            }
        }
        if (Module.GARLAND.enabled) {
            long phase = System.currentTimeMillis() / 400;
            for (int x = 0; x < w; x += 4) {
                int y = (int) (Math.abs(Math.sin(x * Math.PI / 80)) * 7);
                ctx.fill(x, y, x + 4, y + 1, 0xFF1E5030);
                if (x % 20 == 0) {
                    int color = LIGHTS[(int) ((x / 20 + phase) % 4)];
                    Ui.rrect(ctx, x - 2, y, 8, 10, 4, color & 0x40FFFFFF);
                    Ui.rrect(ctx, x, y + 2, 4, 6, 2, color);
                }
            }
        }
        if (Module.NY_TIMER.enabled) {
            LocalDate now = LocalDate.now();
            long days = ChronoUnit.DAYS.between(now, LocalDate.of(now.getYear() + 1, 1, 1));
            String text = now.getDayOfYear() == 1 ? "С Новым годом!" : "До Нового года: " + days + " дн.";
            Ui.ctext(ctx, mc.textRenderer, text, w / 2, 16, 0xFFFFE08A);
        }
    }
}
