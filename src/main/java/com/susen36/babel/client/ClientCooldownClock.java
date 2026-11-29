package com.susen36.babel.client;

import com.susen36.babel.BabelMod;
import com.susen36.babel.util.RobberyClientUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = BabelMod.MODID, value = Dist.CLIENT)
public final class ClientCooldownClock {
    private ClientCooldownClock() {
    }

    public static long currentTick() {
        ClientLevel level = Minecraft.getInstance().level;
        return level == null ? 0L : level.getGameTime();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) {
            RobberyClientUtils.setRestrictedUntilTick(0L);
        }
    }
}