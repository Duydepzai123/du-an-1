package com.example.autobuild.process;

import com.example.autobuild.RustBridge;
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
 * Bộ xử lý xây tách riêng (học theo cấu trúc BuilderProcess của Baritone).
 * Quản lý trạng thái, nhịp đặt chống kick và 2 chế độ: SINHTON / LENH (/setblock).
 */
public final class AutoBuildProcess {
    private static final Logger LOGGER = LoggerFactory.getLogger("autobuild-vn");

    public enum PlaceMode {
        SINHTON("Sinh tồn (hotbar)"),
        LENH("Lệnh /setblock (OP)");

        public final String label;

        PlaceMode(String label) {
            this.label = label;
        }
    }

    private volatile boolean enabled = false;
    private volatile PlaceMode mode = PlaceMode.SINHTON;
    private volatile double reach = 4.5;
    private volatile int maxPerTick = 2;     // Mặc định an toàn cho server Paper
    private volatile int tickInterval = 2;   // Đặt mỗi 2 tick
    private volatile long placedCount = 0;
    private volatile String activeSchematicName = "(chưa nạp)";

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public PlaceMode getMode() { return mode; }
    public void setMode(PlaceMode mode) { this.mode = mode; }

    public double getReach() { return reach; }
    public void setReach(double reach) { this.reach = reach; }

    public int getMaxPerTick() { return maxPerTick; }
    public int getTickInterval() { return tickInterval; }
    public void setRate(int maxPerTick, int tickInterval) {
        this.maxPerTick = maxPerTick;
        this.tickInterval = tickInterval;
    }

    public long getPlacedCount() { return placedCount; }
    public String getActiveSchematicName() { return activeSchematicName; }
    public void setActiveSchematicName(String name) { this.activeSchematicName = name; }

    public void reset() {
        enabled = false;
        placedCount = 0;
        activeSchematicName = "(chưa nạp)";
        if (RustBridge.isLoaded()) {
            RustBridge.clearQueue();
        }
    }

    public void onTick(Minecraft client) {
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

        for (int i = 0; i + 3 < nextBlocks.length; i += 4) {
            placeBlockAt(client, nextBlocks[i], nextBlocks[i + 1], nextBlocks[i + 2], nextBlocks[i + 3]);
        }

        if (RustBridge.getQueueSize() == 0 && enabled) {
            enabled = false;
            sendChat(client, "§a[Tự Xây] Đã hoàn tất hàng đợi! Tổng cộng đã xử lý: §e" + placedCount + " block.");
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

        if (mode == PlaceMode.LENH) {
            ClientPacketListener conn = client.getConnection();
            if (conn != null) {
                Identifier key = BuiltInRegistries.BLOCK.getKey(block);
                conn.sendCommand("setblock " + x + " " + y + " " + z + " " + key);
                placedCount++;
            }
            return;
        }

        if (client.gameMode == null) {
            return;
        }

        Item targetItem = block.asItem();
        if (targetItem == Items.AIR) {
            return;
        }

        int slot = findHotbarSlot(client, targetItem);
        if (slot == -1) {
            LOGGER.debug("Thiếu vật phẩm {} trên hotbar cho ô ({}, {}, {})", targetItem, x, y, z);
            return;
        }

        if (client.player.getInventory().getSelectedSlot() != slot) {
            client.player.getInventory().setSelectedSlot(slot);
        }

        Vec3 hitVec = new Vec3(x + 0.5, y + 0.5, z + 0.5);
        BlockHitResult hit = new BlockHitResult(hitVec, Direction.UP, pos, false);
        client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND, hit);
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
            client.player.sendSystemMessage(Component.literal(msg));
        }
    }
}
