package dev.visualclient;

import net.minecraft.client.gui.DrawContext;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Новогоднее оформление меню и HUD: гирлянды, снег на панелях, снегопад и колпак. */
public final class Festive {
    private static final int[] BULBS = {0xFFFF4D5E, 0xFFFFD35A, 0xFF55E080, 0xFF4FA3FF, 0xFFFF6CC8};

    public static boolean on() {
        return Module.FESTIVE.enabled;
    }

    /** Мигающая гирлянда вдоль верхнего края панели. */
    public static void garland(DrawContext c, int x, int y, int w) {
        if (!on()) return;
        long t = System.currentTimeMillis() / 450;
        int i = 0;
        for (int gx = x + 6; gx < x + w - 6; gx += 10, i++) {
            c.fill(gx - 5, y - 1, gx, y, 0xFF2E6B45);
            c.fill(gx, y, gx + 5, y + 1, 0xFF2E6B45);
            int col = BULBS[i % BULBS.length];
            boolean lit = (i + t) % 3 != 0;
            if (lit) c.fill(gx - 1, y, gx + 3, y + 4, Ui.alpha(col, 0x40));
            c.fill(gx, y + 1, gx + 2, y + 3, lit ? col : Ui.mix(col, 0xFF101010, 0.55f));
        }
    }

    /** Снег на углах панели. */
    public static void snowCap(DrawContext c, int x, int y, int w) {
        if (!on()) return;
        int white = 0xF0FFFFFF;
        c.fill(x + 3, y - 2, x + 16, y, white);
        c.fill(x + 1, y - 1, x + 3, y + 2, white);
        c.fill(x + 16, y - 1, x + 21, y, white);
        c.fill(x + w - 14, y - 2, x + w - 4, y, white);
        c.fill(x + w - 4, y - 1, x + w - 1, y + 2, white);
    }

    /** Лёгкий снегопад по всему экрану. Положение считается от времени, состояние не хранится. */
    public static void snow(DrawContext c, int w, int h) {
        if (!on() || w <= 0 || h <= 0) return;
        double t = System.currentTimeMillis() / 1000.0;
        for (int i = 0; i < 70; i++) {
            double speed = 12 + (i * 7) % 20;
            int y = (int) ((t * speed + i * 53) % h);
            int x = Math.floorMod((int) (i * 97 + Math.sin(t + i) * 8), w);
            int s = i % 9 == 0 ? 2 : 1;
            c.fill(x, y, x + s, y + s, Ui.alpha(0xFFFFFF, 0x70 + (i % 4) * 0x20));
        }
    }

    /** Колпак Деда Мороза над левым верхним углом логотипа. */
    public static void hat(DrawContext c, int x, int y) {
        if (!on()) return;
        int red = 0xFFE53B3B, white = 0xFFFFFFFF;
        c.fill(x + 3, y - 4, x + 10, y - 2, red);
        c.fill(x + 1, y - 2, x + 12, y, red);
        c.fill(x + 9, y - 6, x + 13, y - 4, red);
        c.fill(x + 12, y - 7, x + 15, y - 4, white);
        c.fill(x, y, x + 13, y + 2, white);
    }

    public static String greeting() {
        LocalDate now = LocalDate.now();
        if (now.getMonthValue() == 1 && now.getDayOfMonth() <= 14) return "С Новым годом!";
        long d = ChronoUnit.DAYS.between(now, LocalDate.of(now.getYear() + 1, 1, 1));
        return "До Нового года: " + d + " дн.";
    }
}
