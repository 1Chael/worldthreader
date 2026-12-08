package no2.worldthreader.mixin.threading_compatibility;

import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.commands.GameRuleCommand;
import net.minecraft.world.level.gamerules.GameRule;
import no2.worldthreader.init.ModGameRules;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRuleCommand.class)
public class GameruleCommandMixin {

    @Inject(
            method = "setRule", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/gamerules/GameRules;set(Lnet/minecraft/world/level/gamerules/GameRule;Ljava/lang/Object;Lnet/minecraft/server/MinecraftServer;)V")
    )
    private static <T> void getExclusiveGameruleAccess(CommandContext<CommandSourceStack> commandContext, GameRule<@NotNull T> gameRule, CallbackInfoReturnable<Integer> cir) {
        commandContext.getSource().getServer().getAllLevels();
    }

    /** Deprecated migration-only rule; `/worldthreader active` writes persistent next-start config instead. */
    @Inject(method = "setRule", at = @At("HEAD"), require = 1, expect = 1, cancellable = true)
    private static <T> void rejectDeprecatedActive(CommandContext<CommandSourceStack> commandContext, GameRule<@NotNull T> gameRule, CallbackInfoReturnable<Integer> cir) {
        if (gameRule != ModGameRules.ACTIVE) return;
        CommandSourceStack source = commandContext.getSource();
        source.sendFailure(Component.literal("worldthreader:active removed; use /worldthreader active [true|false]"));
        cir.setReturnValue(0);
    }
}
