package net.engineeringbridge.mixin;

import net.engineeringbridge.telemetry.BridgeRuntimeHooks;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Records actual render-loop frame durations into FrametimeRingBuffer with minimal overhead.
 */
@Mixin(MinecraftClient.class)
public class FrametimeRenderMixin {
    @Unique
    private long bridge$frameStartNs = 0L;

    @Inject(method = "render", at = @At("HEAD"))
    private void bridge$onRenderStart(boolean tick, CallbackInfo ci) {
        this.bridge$frameStartNs = System.nanoTime();
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void bridge$onRenderEnd(boolean tick, CallbackInfo ci) {
        long start = this.bridge$frameStartNs;
        if (start > 0L) {
            long delta = System.nanoTime() - start;
            if (delta > 0L) {
                BridgeRuntimeHooks.recordFrameNs(delta);
            }
            this.bridge$frameStartNs = 0L;
        }
    }
}
