package com.susen36.babel.capability;

import com.susen36.babel.BabelMod;
import com.susen36.babel.capability.ep.EPCapability;
import com.susen36.babel.capability.health.HealthCapability;
import com.susen36.babel.collectible.CollectibleAttributes;
import com.susen36.babel.collectible.Collectibles;
import com.susen36.babel.entity.robbery.RobberyCapability;
import com.susen36.babel.init.BabelAttributes;
import com.susen36.babel.item.RoyalFateItem;
import com.susen36.babel.network.BabelNetwork;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

// 实体进入世界与玩家登录、重生、切换维度时向客户端推送 EP、目标生命与藏品数据，保证新加载内容显示一致。
@Mod.EventBusSubscriber(modid = BabelMod.MODID)
public class BabelCapabilityEvents {

    // Suppresses default constructor, ensuring non-instantiability.
    private BabelCapabilityEvents() {
    }

    @SubscribeEvent
    public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        Entity entity = event.getEntity();
        if (!entity.level().isClientSide && entity instanceof LivingEntity living) {
            EPCapability ep = BabelCapability.getEP(living);
            if (ep != null) {
                ep.sync();
            }
            HealthCapability health = BabelCapability.getHealth(living);
            if (health != null) {
                if (living instanceof Player player) {
                    //避免AttributesModifier夹取，导致数值丢失
                    CollectibleAttributes.reconcile(player);
                    //王命凡形modifier重載
                    RoyalFateItem.applyMaxLifePointFix(player);
                    health.setLives(health.getLives());
                }
                health.sync();
            }
            if (living instanceof Player player) {
                BabelNetwork.syncCollectibles(player);
            }
        }
    }

    /**
     * 死亡时丢弃皇家命运的累计兑换数据（上限惩罚）。
     * <p>LOWEST 优先级：此时复活类逻辑（护盾/目标生命）已经决定是否取消死亡，
     * 被复活取消的死亡不清理。
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDeath(LivingDeathEvent event) {
        if (!event.isCanceled() && !event.getEntity().level().isClientSide
                && event.getEntity() instanceof Player player) {
            RoyalFateItem.clearMaxLifePointFix(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        Player player = event.getEntity();
        if (!player.level().isClientSide) {
            EPCapability ep = BabelCapability.getEP(player);
            if (ep != null) {
                ep.sync();
            }
            HealthCapability health = BabelCapability.getHealth(player);
            if (health != null) {
                health.sync();
            }
            BabelNetwork.syncCollectibles(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawned(PlayerEvent.PlayerRespawnEvent event) {
        Player player = event.getEntity();
        if (!player.level().isClientSide) {
            EPCapability ep = BabelCapability.getEP(player);
            if (ep != null) {
                ep.sync();
            }
            HealthCapability health = BabelCapability.getHealth(player);
            if (health != null) {
                health.sync();
            }
            BabelNetwork.syncCollectibles(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        Player player = event.getEntity();
        if (!player.level().isClientSide) {
            EPCapability ep = BabelCapability.getEP(player);
            if (ep != null) {
                ep.sync();
            }
            HealthCapability health = BabelCapability.getHealth(player);
            if (health != null) {
                health.sync();
            }
            BabelNetwork.syncCollectibles(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerCloned(PlayerEvent.Clone event) {
        Player player = event.getEntity();
        Player oldPlayer = event.getOriginal();
        oldPlayer.reviveCaps();
        try {
            Collectibles oldData = Collectibles.getData(oldPlayer);
            Collectibles newData = Collectibles.getData(player);
            if (oldData != null && newData != null) {
                newData.deserializeNBT(oldData.serializeNBT());
            }
            RobberyCapability oldRobbery = RobberyCapability.of(oldPlayer);
            RobberyCapability robbery = RobberyCapability.of(player);
            robbery.deserializeNBT(oldRobbery.serializeNBT());
            EPCapability oldEP = BabelCapability.getEP(oldPlayer);
            EPCapability ep = BabelCapability.getEP(player);
            if (oldEP != null && ep != null) {
                ep.deserializeNBT(oldEP.serializeNBT());
            }
            HealthCapability oldHealth = BabelCapability.getHealth(oldPlayer);
            HealthCapability health = BabelCapability.getHealth(player);
            if (oldHealth != null && health != null) {
                AttributeInstance oldMax = oldPlayer.getAttribute(BabelAttributes.MAX_LIFE_POINT.get());
                if (oldMax != null) {
                    health.setMaxLives(oldMax.getBaseValue());
                }
                health.deserializeNBT(oldHealth.serializeNBT());
                health.sync();
            }
        } finally {
            oldPlayer.invalidateCaps();
        }
    }
}