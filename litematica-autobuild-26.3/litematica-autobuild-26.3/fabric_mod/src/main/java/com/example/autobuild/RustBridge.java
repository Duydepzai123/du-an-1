package com.example.autobuild;

/**
 * Cầu nối JNI trực tiếp tới lõi Rust (litematica_autobuild_core).
 * Mọi tên hàm native phải khớp 1-1 với symbol Java_com_example_autobuild_RustBridge_* trong src/lib.rs.
 */
public final class RustBridge {
    private static final boolean LOADED;

    static {
        LOADED = NativeLoader.loadNativeLibrary();
    }

    private RustBridge() {}

    public static boolean isLoaded() {
        return LOADED;
    }

    public static native void clearQueue();

    public static native void addTargetBlock(int x, int y, int z, int blockId);

    /**
     * Nạp hàng loạt theo mảng phẳng [x, y, z, blockId, ...] để giảm JNI overhead khi schematic lớn.
     * @return số block thực tế được thêm (bỏ qua các tọa độ đã trùng).
     */
    public static native int addTargetBlocksBatch(int[] packed);

    public static native void removeTargetBlock(int x, int y, int z);

    public static native void sortQueueBottomUp();

    public static native int getQueueSize();

    public static native int[] getNextBlocksToPlace(
        double playerX,
        double playerY,
        double playerZ,
        double reach,
        int maxPerTick,
        int tickInterval
    );
}
