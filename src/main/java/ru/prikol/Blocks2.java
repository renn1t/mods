package ru.prikol;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Временные изменения мира: всё, что убрано или поставлено, потом возвращается. */
public final class Blocks2 {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final List<Job> JOBS = new ArrayList<>();
    private static final Set<BlockPos> BUSY = new HashSet<>();

    private static final class Job {
        ServerLevel level;
        int wait;
        int speed;
        boolean push;
        final TreeMap<Integer, Map<BlockPos, BlockState>> layers = new TreeMap<>();
    }

    private static Job job(ServerLevel level, int wait, int speed, boolean push) {
        Job j = new Job();
        j.level = level; j.wait = wait; j.speed = speed; j.push = push;
        JOBS.add(j);
        return j;
    }

    /** Сундуки, печки, бедрок и порталы не трогаем, чтобы ничего не пропало. */
    private static boolean canTouch(ServerLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        return !BUSY.contains(pos) && level.getBlockEntity(pos) == null
            && !s.is(Blocks.END_PORTAL) && !s.is(Blocks.END_PORTAL_FRAME) && !s.is(Blocks.NETHER_PORTAL);
    }

    private static void swap(Job j, BlockPos pos, BlockState to) {
        BlockPos p = pos.immutable();
        j.layers.computeIfAbsent(p.getY(), y -> new HashMap<>()).put(p, j.level.getBlockState(p));
        BUSY.add(p);
        j.level.setBlock(p, to, FLAGS);
    }

    /** Дыра 1x1 насквозь, включая бедрок. */
    public static void hole(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Job j = job(level, 100, 8, true);
        BlockPos top = player.blockPosition();
        for (ServerPlayer p : level.players())
            if (p.blockPosition().getX() == top.getX() && p.blockPosition().getZ() == top.getZ()) Prikol.protect(p);
        for (int y = top.getY(); y >= level.getMinBuildHeight(); y--) {
            BlockPos p = new BlockPos(top.getX(), y, top.getZ());
            if (!level.getBlockState(p).isAir() && canTouch(level, p)) swap(j, p, Blocks.AIR.defaultBlockState());
        }
    }

    /** Весь чанк исчезает до бедрока, через 2.5 секунды растёт обратно слой за слоем. */
    public static void chunk(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Job j = job(level, 50, 4, true);
        int x0 = player.chunkPosition().getMinBlockX();
        int z0 = player.chunkPosition().getMinBlockZ();
        for (ServerPlayer p : level.players())
            if (p.chunkPosition().equals(player.chunkPosition())) Prikol.protect(p);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = level.getMinBuildHeight(); y < level.getMaxBuildHeight(); y++)
            for (int x = x0; x < x0 + 16; x++)
                for (int z = z0; z < z0 + 16; z++) {
                    BlockState s = level.getBlockState(p.set(x, y, z));
                    if (!s.isAir() && !s.is(Blocks.BEDROCK) && canTouch(level, p)) swap(j, p, Blocks.AIR.defaultBlockState());
                }
    }

    /** Временный блок только в пустом месте. */
    public static void place(ServerLevel level, BlockPos pos, BlockState state, int ticks) {
        if (level.getBlockState(pos).isAir() && !BUSY.contains(pos)) swap(job(level, ticks, 8, false), pos, state);
    }

    /** Временная замена твёрдого блока (лёд, слизь). */
    public static void paint(ServerLevel level, BlockPos pos, BlockState state, int ticks) {
        if (!level.getBlockState(pos).isAir() && !level.getBlockState(pos).is(Blocks.BEDROCK) && canTouch(level, pos))
            swap(job(level, ticks, 8, false), pos, state);
    }

    private static void layer(Job j) {
        Map.Entry<Integer, Map<BlockPos, BlockState>> e = j.layers.pollFirstEntry();
        e.getValue().forEach((pos, old) -> {
            BlockState now = j.level.getBlockState(pos);
            // если игрок успел что-то поставить на это место, предмет выпадет, а не пропадёт
            if (j.push && !now.isAir() && now.getFluidState().isEmpty()) j.level.destroyBlock(pos, true);
            j.level.setBlock(pos, old, FLAGS);
            BUSY.remove(pos);
            if (old.isAir())
                for (ServerPlayer p : j.level.players())
                    if (p.blockPosition().below().equals(pos)) Prikol.protect(p);
        });
        if (!j.push) return;
        int y = e.getKey();
        for (ServerPlayer p : j.level.players()) {
            BlockPos feet = p.blockPosition();
            boolean inside = e.getValue().containsKey(new BlockPos(feet.getX(), y, feet.getZ()));
            if (inside && p.getY() < y + 1 && p.getY() > y - 2) {
                p.teleportTo(p.getX(), y + 1.05, p.getZ());
                Prikol.protect(p);
            }
        }
    }

    public static void tick() {
        for (Iterator<Job> it = JOBS.iterator(); it.hasNext(); ) {
            Job j = it.next();
            if (j.wait-- > 0) continue;
            for (int i = 0; i < j.speed && !j.layers.isEmpty(); i++) layer(j);
            if (j.layers.isEmpty()) it.remove();
        }
    }

    public static void restoreAll() {
        for (Job j : JOBS) while (!j.layers.isEmpty()) layer(j);
        JOBS.clear();
        BUSY.clear();
    }
}
