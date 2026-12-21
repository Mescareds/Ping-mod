import com.example.pingmod.client.CoveredBlockCheck;
import com.example.pingmod.client.SectionRows;
import java.util.Random;
import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;

/** Compare worker results with direct reads of all six neighbors, including section seams. */
public final class SectionRowsCheck {
    static final class Region implements BlockAndTintGetter {
        final BlockState[] blocks = new BlockState[18 * 18 * 18];
        final SectionPos section = SectionPos.of(-11, -2, 24);
        final BlockPos origin = section.origin();
        int reads;

        int slot(BlockPos pos) {
            int dx = pos.getX() - origin.getX() + 1, dy = pos.getY() - origin.getY() + 1;
            int dz = pos.getZ() - origin.getZ() + 1;
            if (dx < 0 || dx >= 18 || dy < 0 || dy >= 18 || dz < 0 || dz >= 18) {
                throw new AssertionError("Out of region " + pos);
            }
            return (dy * 18 + dz) * 18 + dx;
        }

        public BlockState getBlockState(BlockPos pos) { reads++; return blocks[slot(pos)]; }
        public BlockEntity getBlockEntity(BlockPos pos) { return null; }
        public int getHeight() { return 384; }
        public int getMinY() { return -64; }
        public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
        public LevelLightEngine getLightEngine() { throw new AssertionError(); }
        public CardinalLighting cardinalLighting() { throw new AssertionError(); }
        public int getBlockTint(BlockPos pos, ColorResolver resolver) { throw new AssertionError(); }

        void fill(int mode, Random r) {
            BlockState stone = Blocks.STONE.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
            BlockState[] open = {air, Blocks.GLASS.defaultBlockState(), Blocks.WATER.defaultBlockState(),
                Blocks.OAK_LEAVES.defaultBlockState(), Blocks.STONE_SLAB.defaultBlockState()};
            for (int i = 0; i < blocks.length; i++) {
                int x = i % 18, z = i / 18 % 18, y = i / 324;
                boolean solid = switch (mode) {
                    case 0 -> true;
                    case 1 -> false;
                    case 2 -> y < 9;
                    case 3 -> (y - 8) * (y - 8) + (x - 8) * (x - 8) > 16;
                    case 4 -> x > 0 && y > 0 && z > 0 && x < 17 && y < 17 && z < 17;
                    case 5 -> r.nextInt(50) == 0;
                    default -> r.nextInt(100) < mode;
                };
                blocks[i] = solid ? stone : mode < 6 ? air : open[r.nextInt(open.length)];
            }
        }
    }

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError("Section coverage mismatch");
    }

    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Region region = new Region();
        BlockPos origin = region.origin;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        boolean[] expected = new boolean[4096];
        int[] order = new int[4096];
        Random random = new Random(263);
        SectionRows rows = new SectionRows();
        region.fill(1, random);
        rows.begin(origin.getX(), origin.getY(), origin.getZ(), false);
        check(!rows.enclosed(region, 0x888) && region.reads == 1);
        int tested = 0;
        for (int mode = 0; mode <= 100; mode++) {
            region.fill(mode, random);
            for (int i = 0; i < 4096; i++) {
                pos.setWithOffset(origin, i & 15, i >>> 8, i >>> 4 & 15);
                expected[i] = CoveredBlockCheck.isFullyOccluded(region, pos);
                int j = random.nextInt(i + 1);
                order[i] = order[j];
                order[j] = i;
            }
            rows.begin(origin.getX(), origin.getY(), origin.getZ(), false);
            check(!rows.enclosed(region, rows.index(origin.west())));
            for (int flags = 0; flags < 4; flags++) {
                boolean cache = (flags & 1) != 0, cull = (flags & 2) != 0;
                CoveredBlockCheck.beginCompile(region, region.section, cache, cull);
                region.reads = 0;
                for (int i : order) {
                    pos.setWithOffset(origin, i & 15, i >>> 8, i >>> 4 & 15);
                    check(CoveredBlockCheck.getCompileBlockState(region, pos) == region.blocks[region.slot(pos)]);
                    check(CoveredBlockCheck.isCurrentBlockCovered() == (cull && expected[i]));
                    if (flags == 0) check(rows.enclosed(region, rows.index(pos)) == expected[i]);
                    tested++;
                }
                if (cache && cull) check(region.reads <= 4096 + 6 * 256);
                CoveredBlockCheck.endCompile();
                check(!CoveredBlockCheck.isCurrentBlockCovered());
            }
        }
        System.out.println("PASS: " + tested + " state and coverage checks in shuffled order, negative coordinates and chunk borders");
    }
}
