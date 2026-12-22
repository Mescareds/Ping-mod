package com.example.pingmod.mixin;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.backend.common.BaseGpuBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Reuse the immutable full-range descriptor. Buffer contents are never cached. */
@Mixin(value = BaseGpuBuffer.class, remap = false)
abstract class FullBufferSliceMixin implements GpuBuffer {
    @Unique private GpuBufferSlice pingmod$fullSlice;

    // BaseGpuBuffer has a fixed size. Keep this on the owner so disposal needs no
    // global cleanup. Subclasses with their own slice() (transient buffers) still
    // dispatch to their overrides, and slice(offset, length) stays untouched.
    @Override
    public GpuBufferSlice slice() {
        GpuBufferSlice slice = pingmod$fullSlice;
        long length = size();
        if (slice == null || slice.length() != length) {
            slice = new GpuBufferSlice(this, 0L, length);
            pingmod$fullSlice = slice;
        }
        return slice;
    }
}
