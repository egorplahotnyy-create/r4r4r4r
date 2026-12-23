package dev.visualclient;

import dev.visualclient.gui.JudeGuiScreen;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.AnvilScreen;
import net.minecraft.client.gui.screen.ingame.CreativeInventoryScreen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

/** Ходьба с открытым инвентарём. На серверах выключено: там это нечестное преимущество. */
public final class GuiMove {
    public static void tick(MinecraftClient mc) {
        if (!Module.GUI_MOVE.enabled || Panic.on || mc.player == null || !mc.isInSingleplayer()) return;
        Screen s = mc.currentScreen;
        boolean fits = s instanceof JudeGuiScreen || s instanceof HandledScreen<?>
                && !(s instanceof AnvilScreen) && !(s instanceof CreativeInventoryScreen);
        if (!fits) return;
        boolean typing = s.getFocused() instanceof TextFieldWidget;
        long window = GLFW.glfwGetCurrentContext();
        var o = mc.options;
        for (KeyBinding k : new KeyBinding[]{o.forwardKey, o.backKey, o.leftKey, o.rightKey, o.jumpKey, o.sprintKey}) {
            InputUtil.Key key = KeyBindingHelper.getBoundKeyOf(k);
            if (key.getCategory() == InputUtil.Type.KEYSYM) {
                k.setPressed(!typing && GLFW.glfwGetKey(window, key.getCode()) == GLFW.GLFW_PRESS);
            }
        }
    }
}
