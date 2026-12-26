package com.bareminimumstudios.guardian.mixin;

import com.bareminimumstudios.guardian.domain.PlayerActivityKind;
import com.bareminimumstudios.guardian.platform.minecraft.PlayerActivityCapture;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.commands.ParseBox;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.brigadier.context.ContextChain;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Records admission after parsing, not execution success. Earlier cancellation never reaches this hook. */
@Mixin(Commands.class)
public abstract class PlayerCommandAuditMixin {
    @WrapOperation(method = "performCommand",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/commands/Commands;finishParsing(Lnet/minecraft/commands/ParseBox$Result;Lnet/minecraft/commands/CommandSourceStack;)Lcom/mojang/brigadier/context/ContextChain;"), require = 1)
    private static ContextChain<CommandSourceStack> guardian$acceptedCommand(ParseBox.Result parsed, CommandSourceStack source, Operation<ContextChain<CommandSourceStack>> original, @Local(argsOnly = true) String command) {
        ContextChain<CommandSourceStack> chain = original.call(parsed, source);
        if (chain != null && source.getPlayer() != null) {
            PlayerActivityCapture.capture(source.getPlayer(), PlayerActivityKind.COMMAND, command);
        }
        return chain;
    }
}
