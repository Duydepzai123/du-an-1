package com.example.autobuild.command;

import com.example.autobuild.AutoBuildClient;
import com.example.autobuild.RustBridge;
import com.example.autobuild.process.AutoBuildProcess;
import com.example.autobuild.schematic.LitematicaReader;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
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
 * Hệ thống lệnh tiếng Việt (/xay) + alias ngắn (/ab) cho người chơi Việt Nam.
 */
public final class AutoBuildCommands {
    private static final int MAX_BATCH_BLOCKS = 50_000;

    private AutoBuildCommands() {}

    public static void register(
        CommandDispatcher<FabricClientCommandSource> dispatcher,
        CommandBuildContext registryAccess
    ) {
        dispatcher.register(buildRoot("xay"));
        dispatcher.register(buildRoot("ab"));
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> buildRoot(String rootName) {
        return ClientCommands.literal(rootName)
            .executes(AutoBuildCommands::cmdStatus)
            .then(ClientCommands.literal("trangthai").executes(AutoBuildCommands::cmdStatus))
            .then(ClientCommands.literal("status").executes(AutoBuildCommands::cmdStatus))
            .then(ClientCommands.literal("huongdan").executes(AutoBuildCommands::cmdHelp))
            .then(ClientCommands.literal("help").executes(AutoBuildCommands::cmdHelp))
            .then(ClientCommands.literal("ds").executes(AutoBuildCommands::cmdList))
            .then(ClientCommands.literal("bat").executes(AutoBuildCommands::cmdOn))
            .then(ClientCommands.literal("on").executes(AutoBuildCommands::cmdOn))
            .then(ClientCommands.literal("tat").executes(AutoBuildCommands::cmdOff))
            .then(ClientCommands.literal("off").executes(AutoBuildCommands::cmdOff))
            .then(ClientCommands.literal("xoa").executes(AutoBuildCommands::cmdClear))
            .then(ClientCommands.literal("clear").executes(AutoBuildCommands::cmdClear))
            .then(ClientCommands.literal("chedo")
                .then(ClientCommands.literal("sinhton").executes(ctx -> setMode(ctx, AutoBuildProcess.PlaceMode.SINHTON)))
                .then(ClientCommands.literal("lenh").executes(ctx -> setMode(ctx, AutoBuildProcess.PlaceMode.LENH))))
            .then(ClientCommands.literal("mode")
                .then(ClientCommands.literal("survival").executes(ctx -> setMode(ctx, AutoBuildProcess.PlaceMode.SINHTON)))
                .then(ClientCommands.literal("setblock").executes(ctx -> setMode(ctx, AutoBuildProcess.PlaceMode.LENH))))
            .then(ClientCommands.literal("tam")
                .then(ClientCommands.argument("giaTri", DoubleArgumentType.doubleArg(1.0, 10.0))
                    .executes(AutoBuildCommands::cmdReach)))
            .then(ClientCommands.literal("reach")
                .then(ClientCommands.argument("giaTri", DoubleArgumentType.doubleArg(1.0, 10.0))
                    .executes(AutoBuildCommands::cmdReach)))
            .then(ClientCommands.literal("tocdo")
                .then(ClientCommands.argument("soBlock", IntegerArgumentType.integer(1, 16))
                    .then(ClientCommands.argument("soTick", IntegerArgumentType.integer(1, 40))
                        .executes(AutoBuildCommands::cmdRate))))
            .then(ClientCommands.literal("rate")
                .then(ClientCommands.argument("soBlock", IntegerArgumentType.integer(1, 16))
                    .then(ClientCommands.argument("soTick", IntegerArgumentType.integer(1, 40))
                        .executes(AutoBuildCommands::cmdRate))))
            .then(ClientCommands.literal("tai")
                .then(ClientCommands.argument("tenFile", StringArgumentType.string())
                    .executes(ctx -> cmdLoadSchematic(ctx, false))
                    .then(ClientCommands.argument("x", IntegerArgumentType.integer())
                        .then(ClientCommands.argument("y", IntegerArgumentType.integer())
                            .then(ClientCommands.argument("z", IntegerArgumentType.integer())
                                .executes(ctx -> cmdLoadSchematic(ctx, true)))))))
            .then(ClientCommands.literal("tuong")
                .then(ClientCommands.argument("block", StringArgumentType.word())
                    .then(ClientCommands.argument("dai", IntegerArgumentType.integer(1, 32))
                        .then(ClientCommands.argument("cao", IntegerArgumentType.integer(1, 16))
                            .executes(AutoBuildCommands::cmdWall)))))
            .then(ClientCommands.literal("khoi")
                .then(ClientCommands.argument("x1", IntegerArgumentType.integer())
                    .then(ClientCommands.argument("y1", IntegerArgumentType.integer())
                        .then(ClientCommands.argument("z1", IntegerArgumentType.integer())
                            .then(ClientCommands.argument("x2", IntegerArgumentType.integer())
                                .then(ClientCommands.argument("y2", IntegerArgumentType.integer())
                                    .then(ClientCommands.argument("z2", IntegerArgumentType.integer())
                                        .then(ClientCommands.argument("block", StringArgumentType.word())
                                            .executes(AutoBuildCommands::cmdFill)))))))));
    }

    private static int cmdOn(CommandContext<FabricClientCommandSource> ctx) {
        if (!RustBridge.isLoaded()) {
            ctx.getSource().sendError(Component.literal("§c[Tự Xây] Lõi Rust (.dll/.so) chưa nạp được!"));
            return 0;
        }
        AutoBuildProcess p = AutoBuildClient.PROCESS;
        p.setEnabled(true);
        ctx.getSource().sendFeedback(Component.literal(
            "§a[Tự Xây] ĐÃ BẬT §7(chế độ: §e" + p.getMode().label +
            "§7, hàng đợi: §e" + RustBridge.getQueueSize() + " block§7)"
        ));
        return 1;
    }

    private static int cmdOff(CommandContext<FabricClientCommandSource> ctx) {
        AutoBuildClient.PROCESS.setEnabled(false);
        ctx.getSource().sendFeedback(Component.literal("§e[Tự Xây] ĐÃ TẠM DỪNG."));
        return 1;
    }

    private static int cmdClear(CommandContext<FabricClientCommandSource> ctx) {
        AutoBuildClient.PROCESS.reset();
        ctx.getSource().sendFeedback(Component.literal("§a[Tự Xây] Đã xóa sạch hàng đợi."));
        return 1;
    }

    private static int setMode(CommandContext<FabricClientCommandSource> ctx, AutoBuildProcess.PlaceMode mode) {
        AutoBuildClient.PROCESS.setMode(mode);
        ctx.getSource().sendFeedback(Component.literal("§a[Tự Xây] Đã đổi chế độ sang: §e" + mode.label));
        return 1;
    }

    private static int cmdReach(CommandContext<FabricClientCommandSource> ctx) {
        double val = DoubleArgumentType.getDouble(ctx, "giaTri");
        AutoBuildClient.PROCESS.setReach(val);
        ctx.getSource().sendFeedback(Component.literal("§a[Tự Xây] Đã đặt tầm xây = §e" + val + " block"));
        return 1;
    }

    private static int cmdRate(CommandContext<FabricClientCommandSource> ctx) {
        int max = IntegerArgumentType.getInteger(ctx, "soBlock");
        int interval = IntegerArgumentType.getInteger(ctx, "soTick");
        AutoBuildClient.PROCESS.setRate(max, interval);
        ctx.getSource().sendFeedback(Component.literal(
            "§a[Tự Xây] Tốc độ: §e" + max + " block §7mỗi §e" + interval + " tick"
        ));
        return 1;
    }

    private static int cmdStatus(CommandContext<FabricClientCommandSource> ctx) {
        boolean loaded = RustBridge.isLoaded();
        int size = loaded ? RustBridge.getQueueSize() : 0;
        AutoBuildProcess p = AutoBuildClient.PROCESS;
        ctx.getSource().sendFeedback(Component.literal(
            "§b[AutoBuild VN v0.4.0 — Rust Core]\n" +
            "§7- Lõi Rust: " + (loaded ? "§aSẵn sàng" : "§cThiếu file native") + "\n" +
            "§7- Trạng thái: " + (p.isEnabled() ? "§aĐANG XÂY" : "§eTẠM DỪNG") + "\n" +
            "§7- Bản vẽ: §f" + p.getActiveSchematicName() + "\n" +
            "§7- Chế độ: §e" + p.getMode().label + "\n" +
            "§7- Tầm: §e" + p.getReach() + " §7| Tốc độ: §e" + p.getMaxPerTick() + " block / " + p.getTickInterval() + " tick\n" +
            "§7- Còn lại: §e" + size + " block §7(đã xử lý: §a" + p.getPlacedCount() + "§7)"
        ));
        return 1;
    }

    private static int cmdHelp(CommandContext<FabricClientCommandSource> ctx) {
        ctx.getSource().sendFeedback(Component.literal(
            "§b[AutoBuild VN — Danh sách lệnh (/xay hoặc /ab)]\n" +
            "§e/xay ds §7— Xem các file .litematic trong thư mục schematics/\n" +
            "§e/xay tai <\"ten.litematic\"> [x y z] §7— Nạp bản vẽ tại chân hoặc tọa độ\n" +
            "§e/xay bat §7| §e/xay tat §7| §e/xay xoa §7| §e/xay trangthai\n" +
            "§e/xay chedo sinhton|lenh §7— Đổi hotbar hoặc /setblock\n" +
            "§e/xay tam <1..10> §7| §e/xay tocdo <soBlock> <soTick>\n" +
            "§e/xay tuong <block> <dài> <cao> §7— Tạo tường thử ngay trước mặt\n" +
            "§e/xay khoi <x1 y1 z1 x2 y2 z2> <block> §7— Nạp khối 3D"
        ));
        return 1;
    }

    private static int cmdList(CommandContext<FabricClientCommandSource> ctx) {
        Minecraft client = ctx.getSource().getClient();
        List<String> files = LitematicaReader.listSchematicFiles(client);
        if (files.isEmpty()) {
            ctx.getSource().sendFeedback(Component.literal(
                "§e[Tự Xây] Chưa có file .litematic nào trong thư mục §fschematics/§e."
            ));
            return 1;
        }
        StringBuilder sb = new StringBuilder("§b[Tự Xây] Danh sách bản vẽ (.litematic):\n");
        for (String name : files) {
            sb.append("§7- §f").append(name).append("\n");
        }
        ctx.getSource().sendFeedback(Component.literal(sb.toString().trim()));
        return 1;
    }

    private static int cmdLoadSchematic(CommandContext<FabricClientCommandSource> ctx, boolean hasCoords) {
        if (!RustBridge.isLoaded()) {
            ctx.getSource().sendError(Component.literal("§c[Tự Xây] Lõi Rust chưa nạp!"));
            return 0;
        }

        Minecraft client = ctx.getSource().getClient();
        if (client.player == null) {
            return 0;
        }

        String rawName = StringArgumentType.getString(ctx, "tenFile");
        String fileName = rawName.toLowerCase().endsWith(".litematic") ? rawName : rawName + ".litematic";
        Path file = LitematicaReader.getSchematicsDir(client).resolve(fileName);
        if (!Files.exists(file)) {
            ctx.getSource().sendError(Component.literal("§c[Tự Xây] Không thấy file: §fschematics/" + fileName));
            return 0;
        }

        int ox = hasCoords ? IntegerArgumentType.getInteger(ctx, "x") : client.player.getBlockX();
        int oy = hasCoords ? IntegerArgumentType.getInteger(ctx, "y") : client.player.getBlockY();
        int oz = hasCoords ? IntegerArgumentType.getInteger(ctx, "z") : client.player.getBlockZ();

        try {
            LitematicaReader.LoadResult res = LitematicaReader.loadMissingBlocks(client, file, ox, oy, oz);
            AutoBuildClient.PROCESS.reset();
            int added = RustBridge.addTargetBlocksBatch(res.packedBlocks());
            RustBridge.sortQueueBottomUp();
            AutoBuildClient.PROCESS.setActiveSchematicName(fileName);
            ctx.getSource().sendFeedback(Component.literal(
                "§a[Tự Xây] Đã nạp §f" + fileName + " §7tại (§e" + ox + ", " + oy + ", " + oz + "§7)\n" +
                "§7- Cần đặt: §e" + added + " block §7| Đã có sẵn: §a" + res.skippedExisting() +
                " §7| Bỏ qua: §7" + res.skippedUnknown() + "\n" +
                "§7Gõ §e/xay bat §7để bắt đầu xây từ dưới lên!"
            ));
            return 1;
        } catch (IOException e) {
            ctx.getSource().sendError(Component.literal("§c[Tự Xây] Lỗi đọc file .litematic: " + e.getMessage()));
            return 0;
        }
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
            ctx.getSource().sendError(Component.literal("§c[Tự Xây] Lõi Rust chưa nạp!"));
            return 0;
        }

        Minecraft client = ctx.getSource().getClient();
        if (client.player == null) {
            return 0;
        }

        String blockName = StringArgumentType.getString(ctx, "block");
        Block block = resolveBlock(blockName);
        if (block == null) {
            ctx.getSource().sendError(Component.literal("§c[Tự Xây] Không tìm thấy block: " + blockName));
            return 0;
        }

        int length = IntegerArgumentType.getInteger(ctx, "dai");
        int height = IntegerArgumentType.getInteger(ctx, "cao");
        int blockId = BuiltInRegistries.BLOCK.getId(block);

        Direction facing = client.player.getDirection();
        Direction right = facing.getClockWise();
        int baseX = client.player.getBlockX() + facing.getStepX() * 2;
        int baseY = client.player.getBlockY();
        int baseZ = client.player.getBlockZ() + facing.getStepZ() * 2;

        int[] packed = new int[length * height * 4];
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
        AutoBuildClient.PROCESS.setActiveSchematicName("Tường " + length + "x" + height + " (" + blockName + ")");
        ctx.getSource().sendFeedback(Component.literal(
            "§a[Tự Xây] Đã nạp tường §e" + length + "x" + height + " §7(" + added + " block §e" + blockName +
            "§7). Gõ §e/xay bat §7để xây!"
        ));
        return 1;
    }

    private static int cmdFill(CommandContext<FabricClientCommandSource> ctx) {
        if (!RustBridge.isLoaded()) {
            ctx.getSource().sendError(Component.literal("§c[Tự Xây] Lõi Rust chưa nạp!"));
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
            ctx.getSource().sendError(Component.literal("§c[Tự Xây] Không tìm thấy block: " + blockName));
            return 0;
        }

        int minX = Math.min(x1, x2), maxX = Math.max(x1, x2);
        int minY = Math.min(y1, y2), maxY = Math.max(y1, y2);
        int minZ = Math.min(z1, z2), maxZ = Math.max(z1, z2);

        long volume = (long) (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1);
        if (volume > MAX_BATCH_BLOCKS) {
            ctx.getSource().sendError(Component.literal("§c[Tự Xây] Vượt giới hạn " + MAX_BATCH_BLOCKS + " block/lần (" + volume + ")."));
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
        AutoBuildClient.PROCESS.setActiveSchematicName("Khối " + added + " (" + blockName + ")");
        ctx.getSource().sendFeedback(Component.literal(
            "§a[Tự Xây] Đã nạp §e" + added + " block " + blockName + " §7vào lõi Rust. Gõ §e/xay bat §7để xây!"
        ));
        return 1;
    }
}
