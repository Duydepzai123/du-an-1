package com.example.autobuild;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Entrypoint client cho Fabric 26.3 (Mojang mappings, không obfuscated).
 * Đã sửa so với hướng dẫn gốc:
 * - Đổi MinecraftClient -> Minecraft, client.world -> client.level
 * - Tự động dọn hàng đợi Rust khi ngắt kết nối server (DISCONNECT)
 * - Bỏ qua an toàn nếu thư viện native chưa được nạp
 */
public class AutoBuildClient implements ClientModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger("autobuild-rust");

    public static volatile boolean enabled = false;
    public static volatile double reach = 4.5;
    public static volatile int maxPerTick = 2;     // An toàn chống kick trên server Paper
    public static volatile int tickInterval = 2;   // Đặt mỗi 2 tick

    @Override
    public void onInitializeClient() {
        if (!RustBridge.isLoaded()) {
            LOGGER.warn("AutoBuild Rust chưa sẵn sàng vì thiếu file native ({}). Mod vẫn chạy nhưng tính năng tự đặt sẽ tạm tắt.",
                NativeLoader.detectLibraryFileName());
        } else {
            LOGGER.info("AutoBuild Rust 26.3 đã khởi tạo thành công!");
        }

        // Luôn dọn sạch hàng đợi khi thoát server / đổi thế giới để tránh rò rỉ bộ nhớ & đặt nhầm block
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            enabled = false;
            if (RustBridge.isLoaded()) {
                RustBridge.clearQueue();
            }
        });

        ClientTickEvents.END_CLIENT_TICK.register(this::onEndClientTick);
    }

    private void onEndClientTick(Minecraft client) {
        if (!enabled || !RustBridge.isLoaded() || client.player == null || client.level == null) {
            return;
        }

        int[] nextBlocks = RustBridge.getNextBlocksToPlace(
            client.player.getX(),
            client.player.getEyeY(),
            client.player.getZ(),
            reach,
            maxPerTick,
            tickInterval
        );

        if (nextBlocks == null || nextBlocks.length == 0) {
            return;
        }

        // Đọc từng cụm 4 số: [x, y, z, blockId]
        for (int i = 0; i + 3 < nextBlocks.length; i += 4) {
            int x = nextBlocks[i];
            int y = nextBlocks[i + 1];
            int z = nextBlocks[i + 2];
            int blockId = nextBlocks[i + 3];
            placeBlockAt(client, x, y, z, blockId);
        }
    }

    private void placeBlockAt(Minecraft client, int x, int y, int z, int blockId) {
        if (client.level == null || client.player == null) {
            return;
        }

        BlockPos pos = new BlockPos(x, y, z);
        if (!client.level.getBlockState(pos).isAir()) {
            return;
        }

        // TODO: Nối với mapping blockId <-> BlockState từ Litematica schematic:
        // 1. Tìm đúng slot hotbar có item tương ứng
        // 2. Xoay hướng nhìn (nếu server có Anti-Cheat như GrimAC)
        // 3. Gọi client.gameMode.useItemOn(...) hoặc gửi lệnh /setblock (khi có quyền OP)
        LOGGER.debug("Sẵn sàng đặt blockId={} tại ({}, {}, {})", blockId, x, y, z);
    }
}
