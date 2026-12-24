package com.example.pingmod.mixin;

import com.example.pingmod.client.VisibilityConfig;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.level.block.LeavesBlock;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Reuses vanilla leaf face culling without changing the global leaf graphics setting.
 */
@Mixin(LeavesBlock.class)
abstract class LeavesCullMixin {
    @ModifyExpressionValue(
            method = "skipRendering",
            at = @At(value = "FIELD",
                    target = "Lnet/minecraft/world/level/block/LeavesBlock;cutoutLeaves:Z",
                    opcode = Opcodes.GETSTATIC)
    )
    private boolean pingmod$modifyLeafCulling(boolean original) {
        return original && !VisibilityConfig.isLeafCullingEnabled();
    }
}
