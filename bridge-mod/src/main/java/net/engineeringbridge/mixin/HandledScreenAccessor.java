package net.engineeringbridge.mixin;

import net.minecraft.client.gui.screen.ingame.HandledScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes protected layout coordinates of HandledScreen for generic mod GUI inspection.
 */
@Mixin(HandledScreen.class)
public interface HandledScreenAccessor {
    @Accessor("x")
    int bridge$getGuiLeft();

    @Accessor("y")
    int bridge$getGuiTop();

    @Accessor("backgroundWidth")
    int bridge$getBackgroundWidth();

    @Accessor("backgroundHeight")
    int bridge$getBackgroundHeight();
}
