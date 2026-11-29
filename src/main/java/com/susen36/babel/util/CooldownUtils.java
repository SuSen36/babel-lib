package com.susen36.babel.util;

import com.susen36.babel.client.ClientCooldownClock;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;

public class CooldownUtils {
    private CooldownUtils() {
    }

    public static long getServerCurrentTick() {
        return FMLEnvironment.dist == Dist.CLIENT ? ClientCooldownClock.currentTick() : 0L;
    }
}