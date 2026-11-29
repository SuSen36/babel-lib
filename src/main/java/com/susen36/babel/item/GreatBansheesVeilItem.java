package com.susen36.babel.item;

import com.susen36.babel.BabelMod;
import com.susen36.babel.api.event.ElementEvent;
import com.susen36.babel.collectible.CollectibleActivation;
import com.susen36.babel.collectible.CollectibleItem;
import com.susen36.babel.collectible.CollectibleTiers;
import com.susen36.babel.collectible.Collectibles;
import com.susen36.babel.init.BabelCollectible;
import com.susen36.babel.util.DataUtils;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = BabelMod.MODID)
public class GreatBansheesVeilItem extends CollectibleItem.CustomCollectibleItem {
    public GreatBansheesVeilItem() {
        super(new Item.Properties().stacksTo(1), 25, false, CollectibleTiers.NORMAL,
                new CollectibleItem.Levels(0, 1, 0), CollectibleActivation.builder()
                        .sound(SoundEvents.PLAYER_LEVELUP, 2F, 1F)
                        .particle(ParticleTypes.WAX_OFF, 72).showOverlay(true).build());
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onMagicDamage(LivingDamageEvent event) {
        LivingEntity target = event.getEntity();
        if (!target.level().isClientSide() && event.getAmount() > 0.0F && DataUtils.isMagic(event.getSource())) {
            for (Player owner : target.level().players()) {
                if (!Collectibles.isEffectSuppressed(owner) && Collectibles.isUsed(owner, BabelCollectible.GREAT_BANSHEES_VEIL)
                        && ENEMY_OF_PLAYER.test(target, owner)) {
                    event.setAmount(event.getAmount() * 1.1F);
                }
            }
        }
    }

    @Override
    public void onElementalDamage(ElementEvent.Hurt event, Player owner, LivingEntity target, int layer) {
        if (ENEMY_OF_PLAYER.test(target, owner)) {
            event.setAmount((int) Math.min(Integer.MAX_VALUE, (3L * event.getAmount() + 1L) / 2L));
        }
    }
}