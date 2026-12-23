package dev.visualclient;

import net.minecraft.client.MinecraftClient;

/**
 * Заголовок окна: всегда «Jude Client», без адреса сервера (поэтому режим стримера его не требует).
 * Скорборд при режиме стримера скрывается в VisualClient.
 */
public final class Streamer {
    private static boolean applied;
    private static int ticks;

    public static void tick(MinecraftClient mc) {
        // Игра сама переписывает заголовок при входе в мир и на сервер, поэтому ставим его регулярно.
        if (!applied || ++ticks % 20 == 0) mc.getWindow().setTitle(Brand.VERSION_TEXT);
        applied = true;
    }
}
