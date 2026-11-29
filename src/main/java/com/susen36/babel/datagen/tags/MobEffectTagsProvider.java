package com.susen36.babel.datagen.tags;

import com.susen36.babel.BabelMod;
import com.susen36.babel.init.BabelMobEffectTags;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.PackOutput;
import net.minecraft.data.tags.TagsProvider;
import net.minecraft.world.effect.MobEffect;
import net.minecraftforge.common.data.ExistingFileHelper;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

public final class MobEffectTagsProvider extends TagsProvider<MobEffect> {
    public MobEffectTagsProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> lookupProvider,
                                 @Nullable ExistingFileHelper existingFileHelper) {
        super(output, Registries.MOB_EFFECT, lookupProvider, BabelMod.MODID, existingFileHelper);
    }

    @Override
    protected void addTags(HolderLookup.Provider provider) {
        tag(BabelMobEffectTags.STATUS_RESISTANCE);
        tag(BabelMobEffectTags.STATUS_IMMUNITY);
    }
}