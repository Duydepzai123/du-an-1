package com.example.autobuild;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * Bộ lệnh client /ab để điều khiển AutoBuild Rust Core trực tiếp trong chat Minecraft 26.3.
 */
public final class AutoBuildCommands {
    private static final int MAX_BATCH_BLOCKS = 50_000;

    private AutoBuildCommands() {}

    public static void register(
        CommandDispatcher<FabricClientCommandSource> dispatcher,
        CommandBuildContext registryAccess
    ) {
        dispatcher.register(
            ClientCommands.literal("ab")
                .executes(AutoBuildCommands::cmdStatus)
                .then(ClientCommands.literal("status").executes(AutoBuildCommands::cmdStatus))
                .then(ClientCommands.literal("help").executes(AutoBuildCommands::cmdHelp))
                .then(ClientCommands.literal("on").executes(ctx -> {
                    if (!RustBridge.isLoaded()) {
                        ctx.getSource().sendError(Component.literal("§c[AutoBuild] Lõi Rust (.dll/.so) chưa nạp được!"));
                        return 0;
                    }
                    AutoBuildClient.enabled = true;
                    ctx.getSource().sendFeedback(Component.literal(
                        "§a[AutoBuild] ĐÃ BẬT §7(chế độ: §e" + AutoBuildClient.mode +
                        "§7, hàng đợi: §e" + RustBridge.getQueueSize() + " block§7)"
                    ));
                    return 1;
                }))
                .then(ClientCommands.literal("off").executes(ctx -> {
                    AutoBuildClient.enabled = false;
                    ctx.getSource().sendFeedback(Component.literal("§e[AutoBuild] ĐÃ TẠM DỪNG."));
                    return 1;
                }))
                .then(ClientCommands.literal("clear").executes(ctx -> {
                    AutoBuildClient.enabled = false;
                    AutoBuildClient.placedCount = 0;
                    if (RustBridge.isLoaded()) {
                        RustBridge.clearQueue();
                    }
                    ctx.getSource().sendFeedback(Component.literal("§a[AutoBuild] Đã xóa sạch hàng đợi Rust."));
                    return 1;
                }))
                .then(ClientCommands.literal("mode")
                    .then(ClientCommands.literal("survival").executes(ctx -> {
                        AutoBuildClient.mode = AutoBuildClient.PlaceMode.SURVIVAL;
                        ctx.getSource().sendFeedback(Component.literal("§a[AutoBuild] Chế độ: §eSURVIVAL §7(tự tìm block trên hotbar)."));
                        return 1;
                    }))
                    .then(ClientCommands.literal("setblock").executes(ctx -> {
                        AutoBuildClient.mode = AutoBuildClient.PlaceMode.SETBLOCK;
                        ctx.getSource().sendFeedback(Component.literal("§a[AutoBuild] Chế độ: §eSETBLOCK §7(dùng lệnh /setblock khi có quyền OP)."));
                        return 1;
                    }))
                )
                .then(ClientCommands.literal("reach")
                    .then(ClientCommands.argument("value", DoubleArgumentType.doubleArg(1.0, 10.0))
                        .executes(ctx -> {
                            double val = DoubleArgumentType.getDouble(ctx, "value");
                            AutoBuildClient.reach = val;
                            ctx.getSource().sendFeedback(Component.literal("§a[AutoBuild] Đã đặt tầm reach = §e" + val));
                            return 1;
                        }))
                )
                .then(ClientCommands.literal("rate")
                    .then(ClientCommands.argument("maxPerTick", IntegerArgumentType.integer(1, 16))
                        .then(ClientCommands.argument("tickInterval", IntegerArgumentType.integer(1, 40))
                            .executes(ctx -> {
                                int max = IntegerArgumentType.getInteger(ctx, "maxPerTick");
                                int interval = IntegerArgumentType.getInteger(ctx, "tickInterval");
                                AutoBuildClient.maxPerTick = max;
                                AutoBuildClient.tickInterval = interval;
                                ctx.getSource().sendFeedback(Component.literal(
                                    "§a[AutoBuild] Tốc độ: §e" + max + " block §7mỗi §e" + interval + " tick"
                                ));
                                return 1;
                            })))
                )
                .then(ClientCommands.literal("wall")
                    .then(ClientCommands.argument("block", StringArgumentType.word())
                        .then(ClientCommands.argument("length", IntegerArgumentType.integer(1, 32))
                            .then(ClientCommands.argument("height", IntegerArgumentType.integer(1, 16))
                                .executes(AutoBuildCommands::cmdWall))))
                )
                .then(ClientCommands.literal("fill")
                    .then(ClientCommands.argument("x1", IntegerArgumentType.integer())
                        .then(ClientCommands.argument("y1", IntegerArgumentType.integer())
                            .then(ClientCommands.argument("z1", IntegerArgumentType.integer())
                                .then(ClientCommands.argument("x2", IntegerArgumentType.integer())
                                    .then(ClientCommands.argument("y2", IntegerArgumentType.integer())
                                        .then(ClientCommands.argument("z2", IntegerArgumentType.integer())
                                            .then(ClientCommands.argument("block", StringArgumentType.word())
                                                .executes(AutoBuildCommands::cmdFill))))))))
                )
        );
    }

    private static int cmdStatus(CommandContext<FabricClientCommandSource> ctx) {
        boolean loaded = RustBridge.isLoaded();
        int size = loaded ? RustBridge.getQueueSize() : 0;
        ctx.getSource().sendFeedback(Component.literal(
            "§b[AutoBuild Rust v0.3.0]\n" +
            "§7- Native: " + (loaded ? "§aOK" : "§cMISSING") + "\n" +
            "§7- Trạng thái: " + (AutoBuildClient.enabled ? "§aĐANG CHẠY" : "§eTẠM DỪNG") + "\n" +
            "§7- Chế độ: §e" + AutoBuildClient.mode + "\n" +
            "§7- Tầm reach: §e" + AutoBuildClient.reach + "\n" +
            "§7- Tốc độ: §e" + AutoBuildClient.maxPerTick + " block / " + AutoBuildClient.tickInterval + " tick\n" +
            "§7- Hàng đợi còn lại: §e" + size + " block §7(đã xử lý: §a" + AutoBuildClient.placedCount + "§7)"
        ));
        return 1;
    }

    private static int cmdHelp(CommandContext<FabricClientCommandSource> ctx) {
        ctx.getSource().sendFeedback(Component.literal(
            "§b[AutoBuild Hướng dẫn lệnh]\n" +
            "§e/ab status §7— Xem trạng thái\n" +
            "§e/ab on §7| §e/ab off §7| §e/ab clear\n" +
            "§e/ab mode <survival|setblock>\n" +
            "§e/ab reach <1.0..10.0>\n" +
            "§e/ab rate <maxPerTick> <tickInterval>\n" +
            "§e/ab wall <block> <dài> <cao> §7— Tạo tường thử ngay trước mặt\n" +
            "§e/ab fill <x1> <y1> <z1> <x2> <y2> <z2> <block>"
        ));
        return 1;
    }

    private static Block resolveBlock(String rawName) {
        String name = rawName.contains(":") ? rawName : "minecraft:" + rawName;
        Identifier id = Identifier.tryParse(name);
        if (id == null) {
            return null;
        }
        Block block = BuiltInRegistries.BLOCK.getValue(id);
        return (block == null || block == Blocks.AIR) ? null : block;
    }

    private static int cmdWall(CommandContext<FabricClientCommandSource> ctx) {
        if (!RustBridge.isLoaded()) {
            ctx.getSource().sendError(Component.literal("§c[AutoBuild] Lõi Rust chưa nạp!"));
            return 0;
        }

        Minecraft client = ctx.getSource().getClient();
        if (client.player == null) {
            return 0;
        }

        String blockName = StringArgumentType.getString(ctx, "block");
        Block block = resolveBlock(blockName);
        if (block == null) {
            ctx.getSource().sendError(Component.literal("§c[AutoBuild] Không tìm thấy block: " + blockName));
            return 0;
        }

        int length = IntegerArgumentType.getInteger(ctx, "length");
        int height = IntegerArgumentType.getInteger(ctx, "height");
        int blockId = BuiltInRegistries.BLOCK.getId(block);

        Direction facing = client.player.getDirection();
        Direction right = facing.getClockWise();
        int baseX = client.player.getBlockX() + facing.getStepX() * 2;
        int baseY = client.player.getBlockY();
        int baseZ = client.player.getBlockZ() + facing.getStepZ() * 2;

        int total = length * height;
        int[] packed = new int[total * 4];
        int p = 0;
        int half = length / 2;

        for (int dy = 0; dy < height; dy++) {
            for (int dl = 0; dl < length; dl++) {
                int offset = dl - half;
                packed[p++] = baseX + right.getStepX() * offset;
                packed[p++] = baseY + dy;
                packed[p++] = baseZ + right.getStepZ() * offset;
                packed[p++] = blockId;
            }
        }

        int added = RustBridge.addTargetBlocksBatch(packed);
        RustBridge.sortQueueBottomUp();
        ctx.getSource().sendFeedback(Component.literal(
            "§a[AutoBuild] Đã nạp tường §e" + length + "x" + height + " §7(" + added + " block §e" + blockName +
            "§7). Gõ §e/ab on §7để bắt đầu xây!"
        ));
        return 1;
    }

    private static int cmdFill(CommandContext<FabricClientCommandSource> ctx) {
        if (!RustBridge.isLoaded()) {
            ctx.getSource().sendError(Component.literal("§c[AutoBuild] Lõi Rust chưa nạp!"));
            return 0;
        }

        int x1 = IntegerArgumentType.getInteger(ctx, "x1");
        int y1 = IntegerArgumentType.getInteger(ctx, "y1");
        int z1 = IntegerArgumentType.getInteger(ctx, "z1");
        int x2 = IntegerArgumentType.getInteger(ctx, "x2");
        int y2 = IntegerArgumentType.getInteger(ctx, "y2");
        int z2 = IntegerArgumentType.getInteger(ctx, "z2");
        String blockName = StringArgumentType.getString(ctx, "block");

        Block block = resolveBlock(blockName);
        if (block == null) {
            ctx.getSource().sendError(Component.literal("§c[AutoBuild] Không tìm thấy block: " + blockName));
            return 0;
        }

        int minX = Math.min(x1, x2), maxX = Math.max(x1, x2);
        int minY = Math.min(y1, y2), maxY = Math.max(y1, y2);
        int minZ = Math.min(z1, z2), maxZ = Math.max(z1, z2);

        long volume = (long) (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1);
        if (volume > MAX_BATCH_BLOCKS) {
            ctx.getSource().sendError(Component.literal("§c[AutoBuild] Quá giới hạn " + MAX_BATCH_BLOCKS + " block/lần (" + volume + ")."));
            return 0;
        }

        int blockId = BuiltInRegistries.BLOCK.getId(block);
        int[] packed = new int[(int) volume * 4];
        int p = 0;

        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    packed[p++] = x;
                    packed[p++] = y;
                    packed[p++] = z;
                    packed[p++] = blockId;
                }
            }
        }

        int added = RustBridge.addTargetBlocksBatch(packed);
        RustBridge.sortQueueBottomUp();
        ctx.getSource().sendFeedback(Component.literal(
            "§a[AutoBuild] Đã nạp §e" + added + " block " + blockName + " §7vào lõi Rust. Gõ §e/ab on §7để xây!"
        ));
        return 1;
    }
}
