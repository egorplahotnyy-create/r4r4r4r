package dev.visualclient;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.fluid.Fluids;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** Build: каркасы блоков в мире показывают, что и куда поставить. Блоки ставит сам игрок. */
public final class Build {
    public static final String[] NAMES = {"Дом", "Пшеница", "Тростник", "Загон", "Башня", "Колодец", "Мост"};
    private static final String[] IDS = {"house", "wheat", "cane", "pen", "tower", "well", "bridge"};

    private enum Kind {
        PLANKS("доски", 0xFFE0A860, s -> s.isIn(BlockTags.PLANKS)),
        LOG("брёвна", 0xFFB07840, s -> s.isIn(BlockTags.LOGS)),
        STONE("камень", 0xFFB8B8C0, s -> s.isOf(Blocks.COBBLESTONE) || s.isOf(Blocks.STONE) || s.isOf(Blocks.STONE_BRICKS)),
        GLASS("стекло", 0xFF9CE8FF, s -> s.isOf(Blocks.GLASS) || s.isOf(Blocks.GLASS_PANE)),
        TORCH("факел", 0xFFFFD040, s -> s.isOf(Blocks.TORCH) || s.isOf(Blocks.WALL_TORCH)),
        FENCE("забор", 0xFFD09060, s -> s.isIn(BlockTags.FENCES)),
        GATE("калитка", 0xFFFF9050, s -> s.isIn(BlockTags.FENCE_GATES)),
        SOIL("грядка (мотыга)", 0xFF9A6A3A, s -> s.isOf(Blocks.FARMLAND)),
        WATER("вода", 0xFF4090FF, s -> s.getFluidState().isOf(Fluids.WATER)),
        DIRT("земля", 0xFF8A6A40, s -> s.isOf(Blocks.DIRT) || s.isOf(Blocks.GRASS_BLOCK) || s.isOf(Blocks.COARSE_DIRT)
                || s.isOf(Blocks.PODZOL) || s.isOf(Blocks.SAND) || s.isOf(Blocks.MUD)),
        CANE("тростник", 0xFF60E060, s -> s.isOf(Blocks.SUGAR_CANE));

        final String title;
        final int color;
        final Predicate<BlockState> matches;

        Kind(String title, int color, Predicate<BlockState> matches) {
            this.title = title;
            this.color = color;
            this.matches = matches;
        }
    }

    private record Part(int x, int y, int z, Kind kind) { }

    public static int selected;
    private static int planned = -1;
    private static BlockPos anchor;
    private static Direction facing;
    private static Object world;
    private static List<Part> plan = new ArrayList<>();

    public static boolean select(String id) {
        for (int i = 0; i < IDS.length; i++) {
            if (IDS[i].equalsIgnoreCase(id) || NAMES[i].equalsIgnoreCase(id)) {
                selected = i;
                anchor = null;
                Module.BUILD.enabled = true;
                return true;
            }
        }
        return false;
    }

    private static void add(int x, int y, int z, Kind k) {
        plan.add(new Part(x, y, z, k));
    }

    private static boolean edge(int x, int z, int w, int d) {
        return Math.abs(x) == w || z == 0 || z == d;
    }

    /** x вправо от игрока, y вверх (0: на уровне ног), z вперёд. */
    private static void make(int type) {
        plan = new ArrayList<>();
        switch (type) {
            case 0 -> {
                for (int x = -3; x <= 3; x++) for (int z = 0; z <= 6; z++) {
                    add(x, 0, z, Kind.PLANKS);
                    add(x, 4, z, Kind.PLANKS);
                    if (!edge(x, z, 3, 6)) continue;
                    boolean corner = Math.abs(x) == 3 && (z == 0 || z == 6);
                    for (int y = 1; y <= 3; y++) {
                        if (z == 0 && x == 0 && y < 3) continue; // проём для двери
                        boolean window = y == 2 && !corner && (z == 3 || (z == 6 && x == 0) || (z == 0 && Math.abs(x) == 2));
                        add(x, y, z, corner ? Kind.LOG : window ? Kind.GLASS : Kind.PLANKS);
                    }
                }
                add(0, 1, 5, Kind.TORCH);
            }
            case 1 -> {
                for (int x = -5; x <= 5; x++) for (int z = 0; z <= 10; z++) {
                    if (edge(x, z, 5, 10)) add(x, 0, z, x == 0 && z == 0 ? Kind.GATE : Kind.FENCE);
                    else add(x, -1, z, x == 0 && z == 5 ? Kind.WATER : Kind.SOIL);
                }
                for (int x : new int[]{-5, 5}) for (int z : new int[]{0, 10}) add(x, 1, z, Kind.TORCH);
            }
            case 2 -> {
                for (int z = 0; z < 9; z++) {
                    add(0, -1, z, Kind.WATER);
                    for (int x : new int[]{-1, 1}) {
                        add(x, -1, z, Kind.DIRT);
                        add(x, 0, z, Kind.CANE);
                    }
                }
            }
            case 3 -> {
                for (int x = -4; x <= 4; x++) for (int z = 0; z <= 6; z++) {
                    if (edge(x, z, 4, 6)) add(x, 0, z, x == 0 && z == 0 ? Kind.GATE : Kind.FENCE);
                }
                for (int x : new int[]{-4, 4}) for (int z : new int[]{0, 6}) add(x, 1, z, Kind.TORCH);
            }
            case 4 -> {
                for (int x = -2; x <= 2; x++) for (int z = 0; z <= 4; z++) {
                    add(x, 7, z, Kind.PLANKS);
                    if (!edge(x, z, 2, 4)) continue;
                    for (int y = 0; y <= 6; y++) {
                        if (z == 0 && x == 0 && y < 2) continue;
                        add(x, y, z, Kind.STONE);
                    }
                    if ((x + z) % 2 == 0) add(x, 8, z, Kind.STONE);
                }
            }
            case 5 -> {
                for (int x = -1; x <= 1; x++) for (int z = 0; z <= 2; z++) {
                    boolean center = x == 0 && z == 1;
                    add(x, 0, z, center ? Kind.WATER : Kind.STONE);
                    add(x, 4, z, Kind.PLANKS);
                    if (Math.abs(x) == 1 && z != 1) for (int y = 1; y <= 3; y++) add(x, y, z, Kind.FENCE);
                }
            }
            default -> {
                for (int z = 0; z < 16; z++) {
                    for (int x = -1; x <= 1; x++) add(x, -1, z, Kind.PLANKS);
                    for (int x : new int[]{-1, 1}) add(x, 0, z, Kind.FENCE);
                }
            }
        }
        planned = type;
    }

    private static BlockPos at(Part p) {
        return anchor.offset(facing, p.z).offset(facing.rotateYClockwise(), p.x).up(p.y);
    }

    public static void render(DrawContext ctx, MinecraftClient mc, RenderTickCounter counter) {
        if (!Module.BUILD.enabled || mc.world == null || mc.player == null) {
            anchor = null;
            return;
        }
        if (anchor == null || world != mc.world) {
            world = mc.world;
            facing = mc.player.getHorizontalFacing();
            anchor = mc.player.getBlockPos().offset(facing, 2);
        }
        if (planned != selected) make(selected);
        if (!mc.options.getPerspective().isFirstPerson()) return;

        // Показывается только нижний незаконченный слой: так строить понятнее.
        int layer = Integer.MAX_VALUE, bottom = 0, top = 0, left = 0;
        for (Part p : plan) {
            bottom = Math.min(bottom, p.y);
            top = Math.max(top, p.y);
            if (p.kind.matches.test(mc.world.getBlockState(at(p)))) continue;
            left++;
            layer = Math.min(layer, p.y);
        }
        Map<Kind, Integer> need = new LinkedHashMap<>();
        Trajectory.Cam cam = new Trajectory.Cam(mc, ctx, counter.getTickProgress(true));
        for (Part p : plan) {
            if (p.y != layer) continue;
            BlockPos pos = at(p);
            BlockState state = mc.world.getBlockState(pos);
            if (p.kind.matches.test(state)) continue;
            need.merge(p.kind, 1, Integer::sum);
            if (pos.getSquaredDistance(mc.player.getBlockPos()) > 32 * 32) continue;
            // Красным: в этом месте стоит не тот блок. Для грядки и воды земля на месте не ошибка.
            boolean wrong = !state.isReplaceable() && p.kind != Kind.SOIL && p.kind != Kind.WATER;
            box(ctx, cam, pos, wrong ? 0xFFFF3344 : p.kind.color);
        }

        List<String> lines = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        lines.add("Build: " + NAMES[selected]);
        colors.add(Config.accent());
        if (left == 0) {
            lines.add("Готово!");
            colors.add(0xFF55E080);
        } else {
            lines.add("Слой " + (layer - bottom + 1) + " из " + (top - bottom + 1) + ", всего осталось " + left);
            colors.add(0xFFFFFFFF);
            need.forEach((k, n) -> {
                lines.add("■ " + k.title + ": " + n);
                colors.add(k.color);
            });
        }
        int w = 0;
        for (String s : lines) w = Math.max(w, mc.textRenderer.getWidth(s));
        int y = 60;
        Ui.panel(ctx, 4, y, w + 12, lines.size() * 11 + 7);
        for (int i = 0; i < lines.size(); i++) {
            ctx.drawTextWithShadow(mc.textRenderer, lines.get(i), 10, y + 5 + i * 11, colors.get(i));
        }
    }

    private static void box(DrawContext ctx, Trajectory.Cam cam, BlockPos pos, int color) {
        double[][] c = new double[8][];
        for (int i = 0; i < 8; i++) {
            c[i] = cam.project(new Vec3d(pos.getX() + ((i & 1) == 0 ? 0.06 : 0.94),
                    pos.getY() + ((i & 2) == 0 ? 0.06 : 0.94), pos.getZ() + ((i & 4) == 0 ? 0.06 : 0.94)));
        }
        for (int i = 0; i < 8; i++) {
            for (int bit = 1; bit <= 4; bit <<= 1) {
                if ((i & bit) == 0 && c[i] != null && c[i | bit] != null) {
                    Trajectory.line(ctx, c[i], c[i | bit], 0.7f, color);
                }
            }
        }
    }

    public static void command(String[] a, java.util.function.Consumer<String> say) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (a.length > 1 && a[1].equalsIgnoreCase("off")) {
            Module.BUILD.enabled = false;
            say.accept("Build выключен");
        } else if (a.length > 1 && a[1].equalsIgnoreCase("here")) {
            anchor = null;
            say.accept("Схема переставлена перед вами");
        } else if (a.length > 1 && select(a[1])) {
            say.accept("Схема: " + NAMES[selected]);
        } else if (mc.player != null) {
            mc.player.sendMessage(Text.literal(".build " + String.join("|", IDS) + " | here | off"), false);
        }
    }
}
