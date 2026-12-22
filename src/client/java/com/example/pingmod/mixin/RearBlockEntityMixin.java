package com.example.pingmod.mixin;

import com.example.pingmod.client.RearCone;
import com.example.pingmod.client.VisibilityConfig;
import net.minecraft.client.Camera;
import net.minecraft.core.BlockPos;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LevelExtractor.class)
abstract class RearBlockEntityMixin {
    // Only the local pass. Global renderers (e.g. beacon beams) may extend far
    // beyond their origin, as can unknown/modded block entity renderers.
    @Redirect(method = "extractVisibleBlockEntities", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/renderer/blockentity/BlockEntityRenderDispatcher;tryExtractRenderState(Lnet/minecraft/world/level/block/entity/BlockEntity;FLnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;Z)Lnet/minecraft/client/renderer/blockentity/state/BlockEntityRenderState;"))
    private BlockEntityRenderState pingmod$localBlock(BlockEntityRenderDispatcher dispatcher,
            BlockEntity block, float tick, ModelFeatureRenderer.CrumblingOverlay overlay, boolean global,
            Camera camera, float partialTick, LevelRenderState state) {
        if (!global && VisibilityConfig.isRearCullingEnabled() && pingmod$bounded(block)
                && pingmod$behind(camera, block.getBlockPos())) return null;
        return dispatcher.tryExtractRenderState(block, tick, overlay, global);
    }

    // Use the original range gate to avoid looking up block state or allocating
    // a crack overlay for breaking blocks behind the camera.
    @Redirect(method = "extractBlockDestroyAnimation", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/BlockPos;distToCenterSqr(DDD)D"))
    private double pingmod$crackDistance(BlockPos pos, double x, double y, double z,
            Camera camera, LevelRenderState state) {
        if (VisibilityConfig.isRearCullingEnabled() && pingmod$behind(camera, pos)) {
            return Double.POSITIVE_INFINITY;
        }
        return pos.distToCenterSqr(x, y, z);
    }

    @Unique
    private static boolean pingmod$behind(Camera camera, BlockPos p) {
        if (camera.isPanoramicMode() || camera.getCapturedFrustum() != null) return false;
        var eye = camera.position();
        var f = camera.forwardVector();
        double x = p.getX() + 0.5 - eye.x;
        double y = p.getY() + 0.5 - eye.y;
        double z = p.getZ() + 0.5 - eye.z;
        // Include double chests, swinging signs and animated lids.
        return RearCone.contains(f.x(), f.y(), f.z(), x - 2, y - 2, z - 2, x + 2, y + 2, z + 2);
    }

    @Unique
    private static boolean pingmod$bounded(BlockEntity block) {
        var t = block.getType();
        return t == BlockEntityTypes.CHEST || t == BlockEntityTypes.TRAPPED_CHEST
                || t == BlockEntityTypes.ENDER_CHEST || t == BlockEntityTypes.SHULKER_BOX
                || t == BlockEntityTypes.SIGN || t == BlockEntityTypes.HANGING_SIGN
                || t == BlockEntityTypes.BANNER || t == BlockEntityTypes.DECORATED_POT
                || t == BlockEntityTypes.SKULL || t == BlockEntityTypes.BELL;
    }
}
