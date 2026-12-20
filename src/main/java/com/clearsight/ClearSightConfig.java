package com.clearsight;

import net.minecraftforge.common.ForgeConfigSpec;

public final class ClearSightConfig {
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue SHOW_HOSTILE_MOBS;
    public static final ForgeConfigSpec.BooleanValue SHOW_ENEMY_PLAYERS;
    public static final ForgeConfigSpec.IntValue RED;
    public static final ForgeConfigSpec.IntValue GREEN;
    public static final ForgeConfigSpec.IntValue BLUE;
    public static final ForgeConfigSpec.IntValue ALPHA;
    public static final ForgeConfigSpec.DoubleValue MAX_DISTANCE;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.push("outline");
        SHOW_HOSTILE_MOBS = builder.comment("Outline hostile mobs that are in direct line of sight.")
                .define("showHostileMobs", true);
        SHOW_ENEMY_PLAYERS = builder.comment("Outline players that are not on your scoreboard team.")
                .define("showEnemyPlayers", true);
        RED = builder.comment("Outline red component, from 0 to 255.")
                .defineInRange("red", 255, 0, 255);
        GREEN = builder.comment("Outline green component, from 0 to 255.")
                .defineInRange("green", 194, 0, 255);
        BLUE = builder.comment("Outline blue component, from 0 to 255.")
                .defineInRange("blue", 52, 0, 255);
        ALPHA = builder.comment("Outline opacity, from 0 to 255.")
                .defineInRange("alpha", 255, 0, 255);
        MAX_DISTANCE = builder.comment("Maximum outline distance in blocks. Set to 0 to disable the limit.")
                .defineInRange("maxDistance", 48.0D, 0.0D, 256.0D);
        builder.pop();
        SPEC = builder.build();
    }

    private ClearSightConfig() {
    }
}
