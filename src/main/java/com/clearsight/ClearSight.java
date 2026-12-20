package com.clearsight;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;

@Mod(ClearSight.MOD_ID)
public final class ClearSight {
    public static final String MOD_ID = "clear_sight";
    public ClearSight() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, ClearSightConfig.SPEC);
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> ClientSetup::register);
    }
}
