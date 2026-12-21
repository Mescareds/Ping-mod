import com.example.pingmod.client.CoveredBlockCheck;
import java.lang.reflect.Proxy;
import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

public final class BlockCoverCheck {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        BlockPos origin = new BlockPos(-16, -1, 15);
        int checked = 0;
        for (Direction side : Direction.values()) {
            BlockPos neighbor = origin.relative(side);
            for (Block material : new Block[]{Blocks.STONE, Blocks.DEEPSLATE, Blocks.AIR, Blocks.GLASS,
                    Blocks.TINTED_GLASS, Blocks.ICE, Blocks.WATER, Blocks.OAK_LEAVES, Blocks.STONE_SLAB,
                    Blocks.OAK_STAIRS, Blocks.BARRIER, Blocks.CHEST, Blocks.OAK_DOOR}) {
                var level = (BlockAndTintGetter) Proxy.newProxyInstance(BlockCoverCheck.class.getClassLoader(),
                    new Class<?>[]{BlockAndTintGetter.class}, (proxy, method, params) -> {
                        if (!method.getName().equals("getBlockState")) throw new AssertionError(method);
                        return (neighbor.equals(params[0]) ? material : Blocks.STONE).defaultBlockState();
                    });
                boolean expected = material == Blocks.STONE || material == Blocks.DEEPSLATE;
                if (CoveredBlockCheck.isFullyOccluded(level, origin) != expected) {
                    throw new AssertionError(material + " on " + side);
                }
                checked++;
            }
        }
        System.out.println("PASS: " + checked + " block coverage checks");
    }
}
