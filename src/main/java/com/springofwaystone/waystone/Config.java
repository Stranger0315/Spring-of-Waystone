package com.springofwaystone.waystone;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;

@EventBusSubscriber(modid = WaystoneMod.MODID)
public class Config {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.IntValue BASE_MONSTER_RADIUS = BUILDER
            .comment("Base monster protection radius (R). Effective radius = enclosing circle radius + this value.")
            .defineInRange("baseMonsterRadius", 11, 1, 64);

    public static final ModConfigSpec.IntValue BASE_HEAL_RADIUS = BUILDER
            .comment("Base heal radius (H). Effective heal radius = this value + direct relay count.")
            .defineInRange("baseHealRadius", 3, 1, 32);

    static final ModConfigSpec SPEC = BUILDER.build();

    public static int baseMonsterRadius = 11;
    public static int baseHealRadius = 3;

    @SubscribeEvent
    static void onLoad(final ModConfigEvent event) {
        if (event.getConfig().getSpec() == SPEC) {
            baseMonsterRadius = BASE_MONSTER_RADIUS.get();
            baseHealRadius = BASE_HEAL_RADIUS.get();
        }
    }
}
