package com.susen36.babel.collectible;

import com.susen36.babel.BabelMod;
import com.susen36.babel.network.BabelNetwork;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.NotNull;

/**
 * 收藏品登录同步监听：玩家登录、重生或切换维度后同步其藏品数据和劫掠限制。
 */
@Mod.EventBusSubscriber(modid = BabelMod.MODID)
public class CollectiblesEventListener {

    @SubscribeEvent
    public static void onPlayerLoggedInEvent(@NotNull PlayerEvent.PlayerLoggedInEvent event) {
        Collectibles.expireUsedCollectibles(event.getEntity());
        BabelNetwork.syncCollectibles(event.getEntity());
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            BabelNetwork.syncRobberyRestriction(serverPlayer);
        }
    }

    @SubscribeEvent
    public static void onLivingDeathEvent(@NotNull PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            BabelNetwork.syncCollectibles(player);
            BabelNetwork.syncRobberyRestriction(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimensionEvent(@NotNull PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            BabelNetwork.syncCollectibles(player);
            BabelNetwork.syncRobberyRestriction(player);
        }
    }
}