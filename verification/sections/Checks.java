package verify;

import com.example.pingmod.client.CoveredBlockCheck;
import com.example.pingmod.client.LeafCulling;
import com.example.pingmod.client.PingOptions;
import com.example.pingmod.client.VisibilityConfig;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.SingleVariant;
import net.minecraft.client.renderer.block.dispatch.WeightedVariants;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;

import static verify.SectionChecks.*;

public final class Checks {
    public static void run() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var methods = java.util.Arrays.stream(net.minecraft.client.renderer.LevelRenderer.class.getDeclaredMethods())
            .map(java.lang.reflect.Method::getName).toList();
        for (String hook : List.of("pingmod$sections", "pingmod$indirectSections", "pingmod$group")) {
            check(methods.stream().anyMatch(name -> name.contains(hook)), "missing terrain hook " + hook);
        }
        System.out.println("PASS direct and indirect terrain list hooks");
        var toggle = PingOptions.SECTION;
        toggle.setter().accept(true);
        check(toggle.getter().get() && VisibilityConfig.areCompileOptimizationsEnabled(), "shared cache setting");
        toggle.setter().accept(false);
        check(!toggle.getter().get(), "disabled cache setting");
        Renderer.register(new TessellationProbe());
        SectionChecks.run(Integer.getInteger("pingmod.rounds", 4));
        CacheChecks.run();
        checkMasks();
        checkModels();
        checkSolidShortcut();
        GraphChecks.run(Integer.getInteger("pingmod.graphs", 512), Integer.getInteger("pingmod.batches", 0));
        BuildChecks.run(Integer.getInteger("pingmod.buildBatches", 0));
    }

    private static void checkMasks() {
        var region = new Region(new Snapshot());
        var pos = BASE.origin().offset(0, 15, 15);
        var leaf = Blocks.OAK_LEAVES.defaultBlockState();
        var birch = Blocks.BIRCH_LEAVES.defaultBlockState();
        var slab = Blocks.STONE_SLAB.defaultBlockState();
        var top = slab.setValue(SlabBlock.TYPE, SlabType.TOP);
        var water = Blocks.WATER.defaultBlockState();
        var states = List.of(AIR, STONE, GLASS, Blocks.TINTED_GLASS.defaultBlockState(), slab, top,
                water, leaf, Blocks.ICE.defaultBlockState(), Blocks.OAK_STAIRS.defaultBlockState());
        region.snapshot.fill(STONE, STONE);
        LeavesBlock.setCutoutLeaves(false);
        int tested = 0;
        for (var state : states) {
            if (state == AIR || state == leaf || state == water) continue;
            for (var side : states) for (int mask = 0; mask < 64; mask++) {
                boolean expected = true;
                for (var d : FACES) {
                    var adjacent = (mask & (1 << d.ordinal())) == 0 ? STONE : side;
                    region.snapshot.states[id(pos.relative(d))] = adjacent;
                    expected &= !Block.shouldRenderFace(state, adjacent, d);
                }
                boolean actual = CoveredBlockCheck.canSkipModel(region, pos, state, MODELS);
                if (expected != actual) throw new AssertionError(state + " / " + side + " / " + mask);
                tested++;
            }
        }
        System.out.println("PASS " + tested + " vanilla comparisons across six directions and 64 masks");
        for (int mask = 0; mask < 64; mask++) {
            for (var d : FACES) {
                region.snapshot.states[id(pos.relative(d))] = (mask & (1 << d.ordinal())) == 0 ? AIR : birch;
            }
            check(LeafCulling.isEnclosed(region, pos, leaf, MODELS) == (mask == 63), "leaf opening");
        }
        check(!CoveredBlockCheck.canSkipModel(region, pos, leaf, MODELS), "leaf toggle isolation");
        LeavesBlock.setCutoutLeaves(true);
        check(!LeafCulling.isEnclosed(region, pos, leaf, MODELS), "cutout leaves");
        LeavesBlock.setCutoutLeaves(false);
        System.out.println("PASS leaf masks, mixed species, cutout leaves and independent settings");
    }

    private static void checkModels() throws Exception {
        var region = new Region(new Snapshot());
        region.snapshot.fill(STONE, STONE);
        var pos = BASE.origin();
        var leaf = Blocks.OAK_LEAVES.defaultBlockState();
        var custom = new SingleVariant(new SimpleModelWrapper(QuadCollection.EMPTY, true, null)) {};
        var constructor = QuadCollection.class.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        var empty = List.of();
        // A nonempty unculled list must prevent rejection. No test geometry is sent to a GPU.
        var extra = (QuadCollection) constructor.newInstance(empty, Collections.singletonList(null),
                empty, empty, empty, empty, empty, empty);
        var withExtra = new SingleVariant(new SimpleModelWrapper(extra, true, null));
        var weighted = new WeightedVariants(WeightedList.<BlockStateModel>of(MODEL, MODEL));
        var mixed = new WeightedVariants(WeightedList.<BlockStateModel>of(MODEL, withExtra));
        for (BlockStateModel model : List.of(custom, withExtra, mixed, weighted)) {
            var models = new BlockStateModelSet(Map.of(), model);
            check(CoveredBlockCheck.canSkipModel(region, pos, STONE, models) == (model == weighted), "model safety");
            check(LeafCulling.isEnclosed(region, pos, leaf, models) == (model == weighted), "leaf model safety");
        }
        var calls = new AtomicInteger();
        var dynamic = new BlockStateModelSet(Map.of(), MODEL) {
            @Override public BlockStateModel get(BlockState state) {
                return calls.getAndIncrement() == 0 ? MODEL : withExtra;
            }
        };
        var replacement = new BlockStateModelSet(Map.of(), withExtra);
        CoveredBlockCheck.beginCompile(region, BASE, true, true);
        try {
            check(CoveredBlockCheck.canSkipModel(region, pos, STONE, MODELS), "simple enclosed model");
            check(!CoveredBlockCheck.canSkipModel(region, pos, STONE, replacement), "stale model set");
            check(CoveredBlockCheck.canSkipModel(region, pos, STONE, MODELS), "restored model set");
            check(!CoveredBlockCheck.canSkipModel(region, pos, STONE, dynamic), "dynamic block model provider");
            check(!LeafCulling.isEnclosed(region, pos, leaf, dynamic), "dynamic leaf model provider");
            var distant = leaf.setValue(LeavesBlock.DISTANCE, 1);
            var varied = new BlockStateModelSet(Map.of(distant, withExtra), MODEL);
            for (int i = 0; i < 3; i++) {
                check(LeafCulling.isEnclosed(region, pos, leaf, varied), "safe leaf variant");
                check(!LeafCulling.isEnclosed(region, pos, distant, varied), "unculled leaf variant");
            }
            check(!LeafCulling.isEnclosed(region, pos, leaf, replacement), "stale leaf model set");
            check(LeafCulling.isEnclosed(region, pos, leaf, varied), "restored leaf model set");
            check(calls.get() == 0, "culling consumed a dynamic model transition");
        } finally {
            CoveredBlockCheck.endCompile();
        }
        System.out.println("PASS model replacement and custom providers");
        System.out.println("PASS model subclasses, unculled quads and weighted variants");
    }

    private static void checkSolidShortcut() {
        int tested = 0;
        for (var block : BuiltInRegistries.BLOCK) for (var state : block.getStateDefinition().getPossibleStates()) {
            if (!state.isSolidRender()) continue;
            for (var d : FACES) {
                if (Block.shouldRenderFace(GLASS, state, d)) throw new AssertionError("unsafe shortcut " + state + " " + d);
                tested++;
            }
        }
        System.out.println("PASS " + tested + " solid face checks against vanilla");
    }
}
