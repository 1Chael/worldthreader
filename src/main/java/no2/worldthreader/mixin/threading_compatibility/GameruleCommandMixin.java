package no2.worldthreader.mixin.threading_compatibility;

import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.commands.GameRuleCommand;
import net.minecraft.world.level.gamerules.GameRule;
import no2.worldthreader.WorldThreaderMod;
import no2.worldthreader.common.mixin_support.interfaces.MinecraftServerExtended;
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


    /**
     * `worldthreader:active` is start-time only. A runtime change does NOT switch
     * modes; it takes effect after restart. No manager create/terminate here.
     */
    @Inject(
            method = "setRule", at = @At("RETURN"), require = 1, expect = 1
    )
    private static <T> void worldthreader$onActiveGameruleChanged(CommandContext<CommandSourceStack> commandContext, GameRule<@NotNull T> gameRule, CallbackInfoReturnable<Integer> cir) {
        if (gameRule != ModGameRules.ACTIVE) {
            return;
        }
        CommandSourceStack source = commandContext.getSource();
        boolean nowValue = source.getLevel().getGameRules().get(ModGameRules.ACTIVE);
        boolean running = ((MinecraftServerExtended) source.getServer()).worldthreader$getThreadingManager() != null;
        String message = "worldthreader:active changed to " + nowValue
                + "; takes effect after restart; running as " + running;
        WorldThreaderMod.LOGGER.info(message);
        source.sendSuccess(() -> Component.literal(message), false);
    }
}
