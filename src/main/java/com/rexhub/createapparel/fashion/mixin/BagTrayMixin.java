package com.rexhub.createapparel.fashion.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.rexhub.createapparel.commerce.ShoppingBags;
import com.simibubi.create.AllPartialModels;
import com.simibubi.create.content.logistics.packager.PackagerRenderer;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = PackagerRenderer.class, remap = false)
abstract class BagTrayMixin {
    @Inject(method = "getTrayModel", at = @At("HEAD"), cancellable = true)
    private static void createapparel$tray(BlockState state, CallbackInfoReturnable<PartialModel> cir) {
        if (state.is(ShoppingBags.BAGGER.get())) cir.setReturnValue(AllPartialModels.PACKAGER_TRAY_REGULAR);
    }
}
