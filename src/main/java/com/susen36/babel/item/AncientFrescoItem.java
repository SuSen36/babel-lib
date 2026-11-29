package com.susen36.babel.item;

import com.susen36.babel.collectible.CollectibleActivation;
import com.susen36.babel.collectible.CollectibleItem;
import com.susen36.babel.collectible.CollectibleTiers;
import com.susen36.babel.init.BabelMobEffects;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;

public class AncientFrescoItem extends CollectibleItem.CustomCollectibleItem {

    public AncientFrescoItem() {
        super(new Item.Properties().stacksTo(1), 25, false, CollectibleTiers.RARE,
                new CollectibleItem.Levels(0, 1, 0),
                CollectibleActivation.builder()
                        .sound(SoundEvents.PLAYER_LEVELUP, 2F, 1F)
                        .particle(ParticleTypes.TOTEM_OF_UNDYING, 72)
                        .showOverlay(true)
                        .build());
    }

    public static void onFloatStateChanged(LivingEntity target, Player owner) {
        target.hurt(target.damageSources().indirectMagic(owner, owner), 10.0F);
        if (target.isAlive()) {
            target.addEffect(new MobEffectInstance(BabelMobEffects.SILENCED.get(), 200, 0));
        }
    }
}