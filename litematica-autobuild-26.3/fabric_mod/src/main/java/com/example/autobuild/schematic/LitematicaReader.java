package com.example.autobuild.schematic;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * Đọc trực tiếp file .litematic bằng NBT gốc của Minecraft 26.3.
 * Học theo cách giải mã LitematicaBitArray của Baritone:
 * - Không cần Meteor Client
 * - Không crash kể cả khi thiếu mod Litematica
 */
public final class LitematicaReader {
    private static final int MAX_BLOCKS_PER_LOAD = 200_000;

    private LitematicaReader() {}

    public static Path getSchematicsDir(Minecraft client) {
        return client.gameDirectory.toPath().resolve("schematics");
    }

    public static List<String> listSchematicFiles(Minecraft client) {
        Path dir = getSchematicsDir(client);
        List<String> files = new ArrayList<>();
        if (!Files.isDirectory(dir)) {
            return files;
        }
        try (Stream<Path> stream = Files.list(dir)) {
            stream.filter(Files::isRegularFile)
                .map(p -> p.getFileName().toString())
                .filter(name -> name.toLowerCase().endsWith(".litematic"))
                .sorted()
                .forEach(files::add);
        } catch (IOException ignored) {
            // Trả về danh sách rỗng nếu không đọc được thư mục
        }
        return files;
    }

    public record LoadResult(int[] packedBlocks, int totalSchematicBlocks, int skippedExisting, int skippedUnknown) {}

    public static LoadResult loadMissingBlocks(
        Minecraft client,
        Path file,
        int originX,
        int originY,
        int originZ
    ) throws IOException {
        CompoundTag root = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
        CompoundTag regions = root.getCompoundOrEmpty("Regions");
        if (regions.keySet().isEmpty()) {
            return new LoadResult(new int[0], 0, 0, 0);
        }

        List<Integer> packed = new ArrayList<>();
        int total = 0;
        int skippedExisting = 0;
        int skippedUnknown = 0;

        for (String regionName : regions.keySet()) {
            CompoundTag region = regions.getCompoundOrEmpty(regionName);
            CompoundTag posTag = region.getCompoundOrEmpty("Position");
            CompoundTag sizeTag = region.getCompoundOrEmpty("Size");
            ListTag paletteTag = region.getListOrEmpty("BlockStatePalette");
            Optional<long[]> statesOpt = region.getLongArray("BlockStates");

            if (paletteTag.isEmpty() || statesOpt.isEmpty()) {
                continue;
            }

            long[] states = statesOpt.get();
            int rawPosX = posTag.getIntOr("x", 0);
            int rawPosY = posTag.getIntOr("y", 0);
            int rawPosZ = posTag.getIntOr("z", 0);

            int sizeX = sizeTag.getIntOr("x", 0);
            int sizeY = sizeTag.getIntOr("y", 0);
            int sizeZ = sizeTag.getIntOr("z", 0);

            int width = Math.abs(sizeX);
            int height = Math.abs(sizeY);
            int length = Math.abs(sizeZ);

            // Nếu kích thước âm, dịch gốc về góc nhỏ nhất (giống quy ước Litematica)
            int minOffsetX = sizeX < 0 ? rawPosX + sizeX + 1 : rawPosX;
            int minOffsetY = sizeY < 0 ? rawPosY + sizeY + 1 : rawPosY;
            int minOffsetZ = sizeZ < 0 ? rawPosZ + sizeZ + 1 : rawPosZ;

            int paletteSize = paletteTag.size();
            Block[] palette = new Block[paletteSize];
            int[] paletteIds = new int[paletteSize];

            for (int i = 0; i < paletteSize; i++) {
                CompoundTag entry = paletteTag.getCompoundOrEmpty(i);
                String name = entry.getStringOr("Name", "minecraft:air");
                Identifier id = Identifier.tryParse(name);
                Block block = (id != null) ? BuiltInRegistries.BLOCK.getValue(id) : Blocks.AIR;
                palette[i] = (block != null) ? block : Blocks.AIR;
                paletteIds[i] = BuiltInRegistries.BLOCK.getId(palette[i]);
            }

            int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(Math.max(1, paletteSize - 1)));
            long mask = (1L << bits) - 1L;
            long volume = (long) width * height * length;

            for (int ry = 0; ry < height; ry++) {
                for (int rz = 0; rz < length; rz++) {
                    for (int rx = 0; rx < width; rx++) {
                        if (packed.size() >= MAX_BLOCKS_PER_LOAD * 4) {
                            break;
                        }
                        long index = ((long) ry * length + rz) * width + rx;
                        if (index >= volume) {
                            continue;
                        }

                        long bitOffset = index * bits;
                        int startLong = (int) (bitOffset >>> 6);
                        int endLong = (int) ((bitOffset + bits - 1) >>> 6);
                        if (startLong < 0 || startLong >= states.length) {
                            continue;
                        }

                        int startBit = (int) (bitOffset & 63L);
                        int paletteIdx;
                        if (startLong == endLong || endLong >= states.length) {
                            paletteIdx = (int) ((states[startLong] >>> startBit) & mask);
                        } else {
                            int endBit = 64 - startBit;
                            paletteIdx = (int) (((states[startLong] >>> startBit) | (states[endLong] << endBit)) & mask);
                        }

                        if (paletteIdx < 0 || paletteIdx >= paletteSize) {
                            skippedUnknown++;
                            continue;
                        }

                        Block target = palette[paletteIdx];
                        if (target == Blocks.AIR || target == Blocks.CAVE_AIR || target == Blocks.VOID_AIR) {
                            continue;
                        }

                        total++;
                        int wx = originX + minOffsetX + rx;
                        int wy = originY + minOffsetY + ry;
                        int wz = originZ + minOffsetZ + rz;

                        if (client.level != null) {
                            Block existing = client.level.getBlockState(new BlockPos(wx, wy, wz)).getBlock();
                            if (existing == target) {
                                skippedExisting++;
                                continue;
                            }
                        }

                        packed.add(wx);
                        packed.add(wy);
                        packed.add(wz);
                        packed.add(paletteIds[paletteIdx]);
                    }
                }
            }
        }

        int[] arr = new int[packed.size()];
        for (int i = 0; i < packed.size(); i++) {
            arr[i] = packed.get(i);
        }
        return new LoadResult(arr, total, skippedExisting, skippedUnknown);
    }
}
