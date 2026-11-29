package com.susen36.babel.event;

import com.susen36.babel.BabelMod;
import com.susen36.babel.api.event.*;
import com.susen36.babel.collectible.CollectibleItem;
import com.susen36.babel.collectible.Collectibles;
import com.susen36.babel.init.BabelCollectible;
import com.susen36.babel.init.BabelMobEffects;
import com.susen36.babel.item.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.entity.EntityStruckByLightningEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegistryObject;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

// 具体收藏品的功能实现事件
@Mod.EventBusSubscriber(modid = BabelMod.MODID)
public class CollectiblesEvents {

    @SubscribeEvent
    public static void onOriginiumIngotDrop(@NotNull OriginiumIngotDropEvent event) {
        if (event.getKiller() instanceof Player player && Collectibles.isUsed(player, BabelCollectible.SUPREME_RING)) {
            event.setMultiplier(event.getMultiplier() * 1.5F);
        }
    }

    @SubscribeEvent
    public static void onCollectibleDrop(@NotNull CollectibleDropEvent event) {
        if (event.getKiller() instanceof Player player && Collectibles.isUsed(player, BabelCollectible.FOUR_LEAF_CLOVER_FOSSIL)) {
            event.setChance(event.getChance() * 2.0F);
        }
    }

    @SubscribeEvent
    public static void onLostAndFound(LostAndFoundEvent.Post event) {
        Player player = event.getEntity();
        if (!player.level().isClientSide() && Collectibles.isUsed(player, BabelCollectible.CANNOT_MARK)) {
            player.giveExperienceLevels(1);
        }
    }

    @SubscribeEvent
    public static void onDodge(@NotNull DodgeEvent event) {
        if (event.getEntity() instanceof Player player && !player.level().isClientSide()) {
            if (Collectibles.isUsed(player, BabelCollectible.GLORIOUS_KAZIMIERZ)) {
                GloriousKazimierzItem.startBuff(player);
            }
            if (Collectibles.isUsed(player, BabelCollectible.THE_RETURN)) {
                TheReturnItem.startBuff(player);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLifePointConsume(@NotNull LifePointConsumeEvent.Pre event) {
        if (event.getEntity() instanceof Player player && !player.level().isClientSide()
                && Collectibles.isUsed(player, BabelCollectible.END_OF_TIMES)
                && !Collectibles.isUsedUp(player, BabelCollectible.END_OF_TIMES)) {
            event.requestRevival(player.getMaxHealth(), () -> EndOfTimesItem.onRevived(player));
        }
    }

    @SubscribeEvent
    public static void onLivingAddEffectEvent(@NotNull LivingAddEffectEvent event) {
        if (event.getEntity() instanceof Player player
                && event.getEffect().getEffect().getCategory() == MobEffectCategory.BENEFICIAL
                && event.getEffect().getDuration() > 1) {
            // 多收藏品来源按乘法叠加
            float multiplier = 1.0F;
            if (Collectibles.isUsed(player, BabelCollectible.DREAMING_ESSENCE)) {
                multiplier *= 1.5F;
            }
            if (Collectibles.isUsed(player, BabelCollectible.VANILLA_SODA)) {
                multiplier *= 1.2F;
            }
            event.scaleDuration(multiplier);
        }
    }

    @SubscribeEvent
    public static void onEnemyAddEffect(@NotNull LivingAddEffectEvent event) {
        MobEffectInstance effect = event.getEffect();
        if (!(event.getEntity() instanceof Player) && effect.getDuration() > 1
                && effect.getEffect().getCategory() != MobEffectCategory.BENEFICIAL
                && TherapyTapeItem.isInRange(event.getEntity())) {
            event.scaleDuration(2.5F);
        }
    }

    @SubscribeEvent
    public static void onFloatStateAdded(MobEffectEvent.Added event) {
        if (event.getOldEffectInstance() == null) {
            dispatchFloatStateChange(event);
        }
    }

    @SubscribeEvent
    public static void onFloatStateExpired(MobEffectEvent.Expired event) {
        dispatchFloatStateChange(event);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onFloatStateRemoved(MobEffectEvent.Remove event) {
        dispatchFloatStateChange(event);
    }

    private static void dispatchFloatStateChange(MobEffectEvent event) {
        MobEffectInstance instance = event.getEffectInstance();
        if (instance != null && (instance.getEffect() == MobEffects.LEVITATION || instance.getEffect() == BabelMobEffects.MASS_LOSS.get())
                && event.getEntity() instanceof Mob target && target.level() instanceof ServerLevel level && target.isAlive()) {
            Player frescoOwner = findFloatEffectOwner(level, target, BabelCollectible.ANCIENT_FRESCO);
            Player splendorOwner = findFloatEffectOwner(level, target, BabelCollectible.GALLERIA_STELLARIAS_SPLENDOR);
            if (frescoOwner != null || splendorOwner != null) {
                // Forge 在效果表变更前发事件；等遍历结束再造成伤害、施加沉默，并尊重移除事件的最终取消状态。
                MinecraftServer server = level.getServer();
                server.tell(new TickTask(server.getTickCount(), () -> {
                    if (!event.isCanceled() && target.isAlive() && target.level() == level) {
                        if (frescoOwner != null) {
                            AncientFrescoItem.onFloatStateChanged(target, frescoOwner);
                        }
                        if (splendorOwner != null && target.isAlive()) {
                            GalleriaStellariasSplendorItem.onFloatStateChanged(target, splendorOwner);
                        }
                    }
                }));
            }
        }
    }

    private static @Nullable Player findFloatEffectOwner(ServerLevel level, Mob target, RegistryObject<Item> item) {
        Player owner = null;
        for (Player player : level.players()) {
            if (player.isAlive() && !Collectibles.isEffectSuppressed(player) && Collectibles.isUsed(player, item)
                    && CollectibleItem.CustomCollectibleItem.ENEMY_OF_PLAYER.test(target, player)
                    && new AABB(player.position(), player.position())
                            .inflate(CollectibleItem.CustomCollectibleItem.MONSTER_RANGE).intersects(target.getBoundingBox())) {
                owner = player;
                break;
            }
        }
        return owner;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onStellariaVulnerableDamage(@NotNull LivingDamageEvent event) {
        LivingEntity target = event.getEntity();
        if (!target.level().isClientSide() && !(target instanceof Player) && GalleriaStellariasSplendorItem.isVulnerable(target)) {
            event.setAmount(event.getAmount() * 1.3F);
        }
    }

    @SubscribeEvent
    public static void onNorthwindMobAttack(@NotNull LivingHurtEvent event) {
        if (event.getSource().getEntity() instanceof LivingEntity attacker && !(attacker instanceof Player)
                && NorthwindConstructItem.isInRange(attacker)) {
            NorthwindConstructItem.onMobAttack(attacker);
        }
    }

    @SubscribeEvent
    public static void onStruckByLightning(@NotNull EntityStruckByLightningEvent event) {
        HandOfDiffusionItem.onStruckByLightning(event.getLightning(), event.getEntity());
    }
}