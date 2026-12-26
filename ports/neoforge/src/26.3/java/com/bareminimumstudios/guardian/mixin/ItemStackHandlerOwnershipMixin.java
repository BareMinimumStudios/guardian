package com.bareminimumstudios.guardian.mixin;

import com.bareminimumstudios.guardian.platform.minecraft.MinecraftOwnedItemStorage;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.StacksResourceHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Native handler operations cannot bypass a protected list by returning or merging copies. */
@SuppressWarnings("removal")
@Mixin(value = StacksResourceHandler.class, remap = false)
public abstract class ItemStackHandlerOwnershipMixin {
    @Shadow protected NonNullList<ItemStack> stacks;

    @Unique private boolean guardian$owned() {
        return stacks != null && MinecraftOwnedItemStorage.ownsView(stacks);
    }

    @Inject(method = "set", at = @At("HEAD"), cancellable = true)
    private void guardian$beforeSetter(CallbackInfo callback) {
        if (stacks != null && !MinecraftOwnedItemStorage.allowsNativeSetter(stacks)) callback.cancel();
    }

    @Inject(method = "setStacks", at = @At("HEAD"), cancellable = true)
    private void guardian$beforeResize(CallbackInfo callback) {
        if (guardian$owned()) callback.cancel();
    }

    @Inject(method = "deserialize", at = @At("HEAD"), cancellable = true)
    private void guardian$beforeLoad(CallbackInfo callback) {
        if (guardian$owned()) callback.cancel();
    }

    @Inject(method = {"insert", "extract"}, at = @At("HEAD"), cancellable = true)
    private void guardian$beforeTransfer(CallbackInfoReturnable<Integer> callback) {
        if (guardian$owned()) callback.setReturnValue(0);
    }
}
