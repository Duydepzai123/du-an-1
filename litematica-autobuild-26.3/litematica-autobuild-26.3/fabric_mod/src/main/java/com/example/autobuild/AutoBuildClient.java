package com.example.autobuild;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Entrypoint client cho Fabric 26.3 (Mojang mappings, Java 25).
 * v0.3.0:
 * - Đăng ký bộ lệnh /ab qua ClientCommandRegistrationCallback + ClientCommands
 * - Hỗ trợ 2 chế độ đặt: SURVIVAL (tìm item hotbar + useItemOn) và SETBLOCK (OP/Sáng tạo)
 * - Tự động dọn hàng đợi Rust khi DISCONNECT khỏi server
 */
public class AutoBuildClient implements ClientModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger("autobuild-rust");

    public enum PlaceMode {
        SURVIVAL,
        SETBLOCK
    }

    public static volatile boolean enabled = false;
    public static volatile PlaceMode mode = PlaceMode.SURVIVAL;
    public static volatile double reach = 4.5;
    public static volatile int maxPerTick = 2;     // An toàn chống kick trên server Paper
    public static volatile int tickInterval = 2;   // Đặt mỗi 2 tick
    public static volatile long placedCount = 0;

    @Override
    public void onInitializeClient() {
        if (!RustBridge.isLoaded()) {
            LOGGER.warn("AutoBuild Rust chưa sẵn sàng vì thiếu file native ({}).",
                NativeLoader.detectLibraryFileName());
        } else {
            LOGGER.info("AutoBuild Rust 26.3 (v0.3.0) đã khởi tạo thành công!");
        }

        // Đăng ký bộ lệnh client /ab
        ClientCommandRegistrationCallback.EVENT.register(AutoBuildCommands::register);

        // Luôn dọn sạch hàng đợi khi thoát server / đổi thế giới
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            enabled = false;
            placedCount = 0;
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

        if (RustBridge.getQueueSize() == 0 && enabled) {
            enabled = false;
            sendChat(client, "§a[AutoBuild] Đã hoàn tất hàng đợi! Tổng cộng đã xử lý: §e" + placedCount + " block.");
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

        Block block = BuiltInRegistries.BLOCK.byId(blockId);
        if (block == null || block == Blocks.AIR) {
            return;
        }

        if (mode == PlaceMode.SETBLOCK) {
            ClientPacketListener conn = client.getConnection();
            if (conn != null) {
                Identifier key = BuiltInRegistries.BLOCK.getKey(block);
                conn.sendCommand("setblock " + x + " " + y + " " + z + " " + key);
                placedCount++;
            }
            return;
        }

        // Chế độ SURVIVAL: tìm item tương ứng trên hotbar (slot 0..8)
        if (client.gameMode == null) {
            return;
        }

        Item targetItem = block.asItem();
        if (targetItem == Items.AIR) {
            return;
        }

        int slot = findHotbarSlot(client, targetItem);
        if (slot == -1) {
            LOGGER.debug("Không tìm thấy item {} trên hotbar cho ô ({}, {}, {})", targetItem, x, y, z);
            return;
        }

        int prevSlot = client.player.getInventory().getSelectedSlot();
        if (prevSlot != slot) {
            client.player.getInventory().setSelectedSlot(slot);
        }

        Vec3 hitVec = new Vec3(x + 0.5, y + 0.5, z + 0.5);
        BlockHitResult hit = new BlockHitResult(hitVec, Direction.UP, pos, false);
        client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND, hit);
        client.player.swing(InteractionHand.MAIN_HAND);
        placedCount++;
    }

    private int findHotbarSlot(Minecraft client, Item targetItem) {
        if (client.player == null) {
            return -1;
        }
        for (int i = 0; i < 9; i++) {
            ItemStack stack = client.player.getInventory().getItem(i);
            if (!stack.isEmpty() && stack.is(targetItem)) {
                return i;
            }
        }
        return -1;
    }

    public static void sendChat(Minecraft client, String msg) {
        if (client.player != null) {
            client.player.displayClientMessage(Component.literal(msg), false);
        }
    }
}
