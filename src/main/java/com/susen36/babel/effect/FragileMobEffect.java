package com.susen36.babel.effect;

import com.susen36.babel.init.BabelMobEffects;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;

public class FragileMobEffect extends MobEffect {
    private static final float DAMAGE_INCREASE_PER_LEVEL = 0.2F;

    public FragileMobEffect() {
        super(MobEffectCategory.HARMFUL, 0xFFFF3333);
    }

    public static float modifyIncomingDamage(LivingEntity target, DamageSource source, float damage) {
        if (damage > 0.0F && !source.is(DamageTypeTags.BYPASSES_EFFECTS) && !source.is(DamageTypeTags.BYPASSES_RESISTANCE)) {
            MobEffectInstance fragile = target.getEffect(BabelMobEffects.FRAGILE.get());
            if (fragile != null) {
                damage *= 1.0F + (fragile.getAmplifier() + 1.0F) * DAMAGE_INCREASE_PER_LEVEL;
            }
        }
        return damage;
    }
}