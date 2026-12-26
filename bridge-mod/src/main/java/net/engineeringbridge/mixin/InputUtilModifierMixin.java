package net.engineeringbridge.mixin;

import net.engineeringbridge.gameplay.BridgeGuiModifierState;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Injects synthetic Shift/Ctrl modifier overrides during programmatic gui/mouse calls.
 */
@Mixin(InputUtil.class)
public class InputUtilModifierMixin {
    @Inject(method = "isKeyPressed", at = @At("HEAD"), cancellable = true)
    private static void bridge$overrideModifierKeys(long handle, int code, CallbackInfoReturnable<Boolean> cir) {
        if (BridgeGuiModifierState.isShiftOverride()
                && (code == GLFW.GLFW_KEY_LEFT_SHIFT || code == GLFW.GLFW_KEY_RIGHT_SHIFT)) {
            cir.setReturnValue(true);
            return;
        }
        if (BridgeGuiModifierState.isControlOverride()
                && (code == GLFW.GLFW_KEY_LEFT_CONTROL
                    || code == GLFW.GLFW_KEY_RIGHT_CONTROL
                    || code == GLFW.GLFW_KEY_LEFT_SUPER
                    || code == GLFW.GLFW_KEY_RIGHT_SUPER)) {
            cir.setReturnValue(true);
        }
    }
}
