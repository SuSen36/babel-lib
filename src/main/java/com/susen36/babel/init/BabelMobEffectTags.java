package com.susen36.babel.init;

import com.susen36.babel.BabelMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffect;

public final class BabelMobEffectTags {
    public static final TagKey<MobEffect> STATUS_RESISTANCE = TagKey.create(Registries.MOB_EFFECT,
            new ResourceLocation(BabelMod.MODID, "status_resistance"));
    public static final TagKey<MobEffect> STATUS_IMMUNITY = TagKey.create(Registries.MOB_EFFECT,
            new ResourceLocation(BabelMod.MODID, "status_immunity"));

    private BabelMobEffectTags() {
    }
}