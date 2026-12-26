package com.example.pingmod.client;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.chunk.SectionCopy;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

public final class CoveredBlockCheck {
    // One extra block on each side covers face, edge and corner samples.
    private static final int WIDTH = 16 + 2;
    private static final int PLANE = WIDTH * WIDTH;
    private static final int VOLUME = WIDTH * PLANE;
    private static final ThreadLocal<BlockPos.MutableBlockPos> NEIGHBOR_POS =
        ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);
    private static final ThreadLocal<CompileCache> COMPILE_CACHE = new ThreadLocal<>();

    private CoveredBlockCheck() {
    }

    public static boolean hasActiveCompile() {
        CompileCache cache = COMPILE_CACHE.get();
        return cache != null && cache.active;
    }

    public static boolean isSectionCacheActive() {
        CompileCache cache = COMPILE_CACHE.get();
        return cache != null && cache.stateCacheEnabled;
    }

    public static void beginCompile(RenderSectionRegion region, SectionPos sectionPos,
                                    boolean sectionCacheEnabled, boolean sixFaceEnabled) {
        CompileCache cache = COMPILE_CACHE.get();
        // A nested compile may start after both settings have been turned off.
        // Give it a scope of its own so its cleanup restores the outer snapshot.
        if (!sectionCacheEnabled && !sixFaceEnabled && (cache == null || !cache.active)) return;
        if (cache == null || cache.active) {
            CompileCache parent = cache;
            cache = new CompileCache();
            cache.parent = parent;
            COMPILE_CACHE.set(cache);
        }
        cache.begin(region, sectionPos, sectionCacheEnabled, sixFaceEnabled);
    }

    public static void endCompile() {
        CompileCache cache = COMPILE_CACHE.get();
        if (cache != null && cache.active) {
            cache.end();
            if (cache.parent != null) COMPILE_CACHE.set(cache.parent);
        }
    }

    public static BlockState getCompileBlockState(RenderSectionRegion region, BlockPos pos) {
        return compileState(region, pos, true);
    }

    // SectionCompiler already shares its cursor with the model check. Only
    // callers of isCurrentBlockCovered need a separate position snapshot.
    public static BlockState getTerrainState(RenderSectionRegion region, BlockPos pos) {
        return compileState(region, pos, false);
    }

    private static BlockState compileState(RenderSectionRegion region, BlockPos pos, boolean trackPosition) {
        CompileCache cache = COMPILE_CACHE.get();
        if (cache == null || !cache.active || cache.region != region) {
            return region.getBlockState(pos);
        }
        if (trackPosition && cache.sixFaceEnabled) {
            cache.currentPos.set(pos.getX(), pos.getY(), pos.getZ());
            cache.hasCurrentPos = true;
            cache.visibilityCheckDone = false;
        } else if (cache.hasCurrentPos) {
            cache.hasCurrentPos = false;
        }
        if (cache.stateCacheEnabled) {
            // A previous block's neighbor check often fetched this state already.
            int index = cache.paddedIndex(pos);
            if (index >= 0 && cache.states[index] != null) return cache.states[index];
        }
        return region.getBlockState(pos);
    }

    /** Shared by the compiler, model neighbors and fluid reads for this snapshot only. */
    public static BlockState readSection(RenderSectionRegion region, SectionCopy copy, BlockPos pos) {
        CompileCache cache = COMPILE_CACHE.get();
        if (cache == null || cache.region != region || !cache.stateCacheEnabled) {
            return copy.getBlockState(pos);
        }
        int index = cache.paddedIndex(pos);
        if (index < 0) return copy.getBlockState(pos);
        BlockState state = cache.states[index];
        if (state == null) cache.states[index] = state = copy.getBlockState(pos);
        return state;
    }

    public static boolean canSkipModel(BlockAndTintGetter level, BlockPos pos, BlockState state,
                                       BlockStateModelSet models) {
        // Only the separate opaque leaf option may reject leaf-to-leaf faces.
        return canSkipModel(level, pos, state, models, !(state.getBlock() instanceof LeavesBlock));
    }

    static boolean canSkipModel(BlockAndTintGetter level, BlockPos pos, BlockState state,
                                BlockStateModelSet models, boolean useFaceRules) {
        // A custom provider can change its answer on each call. Do not consume
        // its first result or assume that later blocks share the same geometry.
        if (models == null || models.getClass() != BlockStateModelSet.class) return false;
        CompileCache cache = COMPILE_CACHE.get();
        if (cache != null && (!cache.active || cache.region != level)) cache = null;
        if (!checkFullyOccluded(level, pos, cache, useFaceRules ? state : null)) return false;
        if (cache == null) return DirectionalModel.canCull(models.get(state));
        // Repeated stone, dirt, etc. reuse one decision. Never retain a model set across builds.
        if (cache.lastState != state || cache.lastModels != models) {
            boolean safe = state.getBlock() instanceof LeavesBlock
                    ? cache.canCullLeaf(state, models) : DirectionalModel.canCull(models.get(state));
            cache.lastState = state;
            cache.lastModels = models;
            cache.lastCanCull = safe;
        }
        return cache.lastCanCull;
    }

    public static boolean isCurrentBlockCovered() {
        CompileCache cache = COMPILE_CACHE.get();
        if (cache == null || !cache.active || !cache.sixFaceEnabled
                || !cache.hasCurrentPos || cache.region == null) {
            return false;
        }
        if (!cache.visibilityCheckDone) {
            cache.currentBlockFullyOccluded = checkFullyOccluded(cache.region, cache.currentPos, cache, null);
            cache.visibilityCheckDone = true;
        }
        return cache.currentBlockFullyOccluded;
    }

    public static boolean isFullyOccluded(BlockAndTintGetter level, BlockPos pos) {
        CompileCache cache = COMPILE_CACHE.get();
        boolean isCurrentCompileBlock = cache != null && cache.active
            && cache.region == level
            && cache.hasCurrentPos
            && cache.currentPos.equals(pos);
        if (isCurrentCompileBlock && cache.visibilityCheckDone) {
            return cache.currentBlockFullyOccluded;
        }

        boolean fullyOccluded = checkFullyOccluded(level, pos, cache, null);
        if (isCurrentCompileBlock) {
            cache.currentBlockFullyOccluded = fullyOccluded;
            cache.visibilityCheckDone = true;
        }
        return fullyOccluded;
    }

    private static boolean checkFullyOccluded(BlockAndTintGetter level, BlockPos pos, CompileCache cache,
                                               BlockState center) {
        int i = cache != null && cache.stateCacheEnabled && cache.region == level
                ? cache.interiorIndex(pos) : -1;
        if (i >= 0) {
            // Only interior centers may use fixed strides. All six neighbors
            // are then valid, including those in the adjacent section.
            // The compiler walks positive coordinates. Test previously visited
            // neighbors first so an opening can avoid fetching new states.
            return cache.hidden(i - 1, pos, center, Direction.WEST)
                && cache.hidden(i - PLANE, pos, center, Direction.DOWN)
                && cache.hidden(i - WIDTH, pos, center, Direction.NORTH)
                && cache.hidden(i + PLANE, pos, center, Direction.UP)
                && cache.hidden(i + 1, pos, center, Direction.EAST)
                && cache.hidden(i + WIDTH, pos, center, Direction.SOUTH);
        }

        BlockPos.MutableBlockPos neighbor = NEIGHBOR_POS.get();
        for (Direction face : FACES) {
            neighbor.setWithOffset(pos, face);
            if (!hidden(level, neighbor, cache, center, face)) return false;
        }
        return true;
    }

    private static final Direction[] FACES = { Direction.UP, Direction.EAST, Direction.WEST,
            Direction.SOUTH, Direction.NORTH, Direction.DOWN };

    private static boolean hidden(BlockState center, BlockState neighbor, Direction face, CompileCache cache) {
        if (neighbor.isSolidRender()) return true;
        if (center == null || neighbor.isAir()) return false;
        if (cache != null && cache.stateCacheEnabled && center.canOcclude() && neighbor.canOcclude()) {
            return cache.partialFaceHidden(center, neighbor, face);
        }
        return !Block.shouldRenderFace(center, neighbor, face);
    }

    private static boolean hidden(BlockAndTintGetter level, BlockPos pos, CompileCache cache,
                                  BlockState center, Direction face) {
        if (cache != null && cache.active && cache.sixFaceEnabled && !cache.stateCacheEnabled && cache.region == level) {
            int index = cache.indexOrMinusOne(pos);
            if (index >= 0) {
                byte cached = cache.solidRender[index];
                if (cached == 2) return true;
                if (cached == 1 && center == null) return false;
                BlockState state = level.getBlockState(pos);
                // Never reuse a pair-specific face decision for a different center or direction.
                cache.solidRender[index] = (byte) (state.isSolidRender() ? 2 : 1);
                return hidden(center, state, face, null);
            }
        }
        return hidden(center, level.getBlockState(pos), face, null);
    }

    private static final class CompileCache {
        private static final int LEAF_SLOTS = 64;
        private BlockState[] leafStates;
        private BlockStateModelSet leafModels;
        private long safeLeaves;
        private static final int PAIR_SLOTS = 128;
        private BlockState[] centers;
        private BlockState[] neighbors;
        private byte[] visible;
        private boolean usedPairs;
        private BlockState[] states;
        private CompileCache parent;
        private byte[] solidRender;
        private RenderSectionRegion region;
        private BlockState lastState;
        private BlockStateModelSet lastModels;
        private boolean lastCanCull;
        private int minX;
        private int minY;
        private int minZ;

        private boolean active;
        private boolean stateCacheEnabled;
        private boolean sixFaceEnabled;
        private final BlockPos.MutableBlockPos currentPos = new BlockPos.MutableBlockPos();
        private final BlockPos.MutableBlockPos neighborPos = new BlockPos.MutableBlockPos();
        private boolean hasCurrentPos;
        private boolean visibilityCheckDone;
        private boolean currentBlockFullyOccluded;

        private void begin(RenderSectionRegion region, SectionPos sectionPos,
                           boolean stateCacheEnabled, boolean sixFaceEnabled) {
            this.region = region;
            this.active = true;
            this.stateCacheEnabled = stateCacheEnabled;
            this.sixFaceEnabled = sixFaceEnabled;
            this.hasCurrentPos = false;
            this.visibilityCheckDone = false;
            if (stateCacheEnabled && this.states == null) this.states = new BlockState[VOLUME];

            // isSolidRender() is a field read on the cached BlockState. Only
            // keep a separate byte cache when block-state caching is off.
            if (sixFaceEnabled && !stateCacheEnabled) {
                if (this.solidRender == null) {
                    this.solidRender = new byte[4096];
                } else {
                    java.util.Arrays.fill(this.solidRender, (byte) 0);
                }
            }

            this.minX = sectionPos.minBlockX();
            this.minY = sectionPos.minBlockY();
            this.minZ = sectionPos.minBlockZ();
        }

        private void end() {
            if (leafModels != null) {
                java.util.Arrays.fill(leafStates, null);
                leafModels = null;
            }
            // Release snapshot references on success, cancellation and failure.
            if (this.stateCacheEnabled) java.util.Arrays.fill(this.states, null);
            if (usedPairs) {
                java.util.Arrays.fill(centers, null);
                java.util.Arrays.fill(neighbors, null);
                usedPairs = false;
            }
            this.active = false;
            this.stateCacheEnabled = false;
            this.sixFaceEnabled = false;
            this.hasCurrentPos = false;
            this.region = null;
            this.lastState = null;
            this.lastModels = null;
        }

        // Distance, waterlogging and species can all change the model. Cache
        // exact state identities only, with bounded probes for mixed canopies.
        private boolean canCullLeaf(BlockState state, BlockStateModelSet models) {
            if (leafModels != models) {
                if (leafStates == null) leafStates = new BlockState[LEAF_SLOTS];
                else if (leafModels != null) java.util.Arrays.fill(leafStates, null);
                leafModels = models;
                safeLeaves = 0;
            }
            int start = System.identityHashCode(state);
            int slot = start & (LEAF_SLOTS - 1);
            for (int probe = 0; probe < 4; probe++) {
                slot = (start + probe) & (LEAF_SLOTS - 1);
                if (leafStates[slot] == state) return (safeLeaves & (1L << slot)) != 0;
                if (leafStates[slot] == null) break;
            }
            boolean safe = DirectionalModel.canCull(models.get(state));
            leafStates[slot] = state;
            long bit = 1L << slot;
            safeLeaves = safe ? safeLeaves | bit : safeLeaves & ~bit;
            return safe;
        }

        private boolean hidden(int index, BlockPos pos, BlockState center, Direction face) {
            BlockState state = states[index];
            if (state == null) {
                neighborPos.setWithOffset(pos, face);
                // Keep vanilla region lookup on misses. The snapshot hook fills the slot.
                state = region.getBlockState(neighborPos);
            }
            return CoveredBlockCheck.hidden(center, state, face, this);
        }

        // Partial shapes can make vanilla allocate a shape-pair key for every test.
        // Remember only visible faces. A hit always falls back to normal rendering.
        private boolean partialFaceHidden(BlockState center, BlockState neighbor, Direction face) {
            if (centers == null) {
                centers = new BlockState[PAIR_SLOTS];
                neighbors = new BlockState[PAIR_SLOTS];
                visible = new byte[PAIR_SLOTS];
            }
            int slot = (31 * System.identityHashCode(center) + System.identityHashCode(neighbor)) & (PAIR_SLOTS - 1);
            // Two frequent pairs can hash to the same slot. Give the second
            // pair one alternative without growing the table or probing a chain.
            if (centers[slot] != null && (centers[slot] != center || neighbors[slot] != neighbor)) {
                slot = (slot + 1) & (PAIR_SLOTS - 1);
            }
            int bit = 1 << face.ordinal();
            boolean match = centers[slot] == center && neighbors[slot] == neighbor;
            if (match && (visible[slot] & bit) != 0) return false;
            if (!Block.shouldRenderFace(center, neighbor, face)) return true;
            if (!match) {
                centers[slot] = center;
                neighbors[slot] = neighbor;
                visible[slot] = 0;
                usedPairs = true;
            }
            visible[slot] |= (byte) bit;
            return false;
        }

        private int paddedIndex(BlockPos pos) {
            int x = pos.getX() - minX + 1;
            int y = pos.getY() - minY + 1;
            int z = pos.getZ() - minZ + 1;
            if ((x | y | z) < 0 || x >= WIDTH || y >= WIDTH || z >= WIDTH) return -1;
            return y * PLANE + z * WIDTH + x;
        }

        private int interiorIndex(BlockPos pos) {
            int x = pos.getX() - minX;
            int y = pos.getY() - minY;
            int z = pos.getZ() - minZ;
            // Every coordinate must fit four unsigned bits, including at negative world origins.
            if (((x | y | z) & ~15) != 0) return -1;
            return (y + 1) * PLANE + (z + 1) * WIDTH + x + 1;
        }

        private int indexOrMinusOne(BlockPos pos) {
            int x = pos.getX() - this.minX;
            int y = pos.getY() - this.minY;
            int z = pos.getZ() - this.minZ;
            if (((x | y | z) & ~15) != 0) return -1;
            return (y << 8) | (z << 4) | x;
        }
    }
}
