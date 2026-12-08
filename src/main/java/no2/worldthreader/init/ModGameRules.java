package no2.worldthreader.init;

import net.fabricmc.fabric.api.gamerule.v1.GameRuleBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRuleCategory;
import no2.worldthreader.WorldThreaderMod;
import org.jetbrains.annotations.NotNull;

public class ModGameRules {

    /**
     * Deprecated migration-only registration. Kept so existing worlds can load; never read except
     * when `config/worldthreader.json` is absent. Setting it has no effect; use `/worldthreader active`.
     */
    @Deprecated
    public static GameRule<@NotNull Boolean> ACTIVE;

    public static final boolean INITIAL_TRUE = true;
    public static final boolean INITIAL_FALSE = false;
    public static GameRule<@NotNull Boolean> TELEPORTED_ENTITY_ADDITIONAL_TICK;

    public static void registerGameRules() {
        ACTIVE = GameRuleBuilder.forBoolean(INITIAL_TRUE).category(GameRuleCategory.MISC)
                .buildAndRegister(Identifier.fromNamespaceAndPath(WorldThreaderMod.MOD_ID, "active"));
        TELEPORTED_ENTITY_ADDITIONAL_TICK = GameRuleBuilder.forBoolean(INITIAL_FALSE).category(GameRuleCategory.MISC)
                .buildAndRegister(Identifier.fromNamespaceAndPath(WorldThreaderMod.MOD_ID, "additional_entity_tick_after_teleport"));
    }
}
