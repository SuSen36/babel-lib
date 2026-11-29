package com.susen36.babel.item;

import com.susen36.babel.BabelMod;
import com.susen36.babel.collectible.CollectibleActivation;
import com.susen36.babel.collectible.CollectibleItem;
import com.susen36.babel.collectible.CollectibleTiers;
import com.susen36.babel.util.DamageUtils;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;

public class GalleriaStellariasSplendorItem extends CollectibleItem.CustomCollectibleItem {
    private static final String VULNERABLE_UNTIL = BabelMod.MODID + ":stellaria_vulnerable_until";
    private static final int VULNERABILITY_TICKS = 200;

    public GalleriaStellariasSplendorItem() {
        super(new Item.Properties().stacksTo(1), 25, false, CollectibleTiers.ADVANCED,
                new CollectibleItem.Levels(0, 1, 0), CollectibleActivation.builder()
                        .sound(SoundEvents.PLAYER_LEVELUP, 2F, 1F)
                        .particle(ParticleTypes.ENCHANT, 72).showOverlay(true).build());
    }

    public static void onFloatStateChanged(LivingEntity target, Player owner) {
        DamageUtils.hurtIndependently(target, target.damageSources().indirectMagic(owner, owner), 18.0F);
        if (target.isAlive()) {
            target.getPersistentData().putLong(VULNERABLE_UNTIL, target.level().getGameTime() + VULNERABILITY_TICKS);
        }
    }

    public static boolean isVulnerable(LivingEntity target) {
        CompoundTag data = target.getPersistentData();
        boolean vulnerable = false;
        if (data.contains(VULNERABLE_UNTIL, Tag.TAG_LONG)) {
            vulnerable = target.level().getGameTime() < data.getLong(VULNERABLE_UNTIL);
            if (!vulnerable) {
                data.remove(VULNERABLE_UNTIL);
            }
        }
        return vulnerable;
    }
}