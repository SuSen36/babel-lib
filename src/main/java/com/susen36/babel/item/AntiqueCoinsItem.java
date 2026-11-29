package com.susen36.babel.item;

import com.susen36.babel.collectible.CollectibleActivation;
import com.susen36.babel.collectible.CollectibleItem;
import com.susen36.babel.collectible.CollectibleTiers;
import com.susen36.babel.difficulty.NDifficulty;
import com.susen36.babel.difficulty.NDifficultyTier;
import com.susen36.babel.init.BabelItems;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.items.ItemHandlerHelper;

public class AntiqueCoinsItem extends CollectibleItem.CustomCollectibleItem {
    public AntiqueCoinsItem() {
        super(new Item.Properties().stacksTo(1), 25, false, CollectibleTiers.NORMAL,
                new CollectibleItem.Levels(0, 1, 0), CollectibleActivation.builder()
                        .sound(SoundEvents.PLAYER_LEVELUP, 2F, 1F)
                        .particle(ParticleTypes.WAX_OFF, 72).showOverlay(true).build());
    }

    @Override
    public void onEffectStarted(ItemStack stack, Level level, Player player) {
        if (!level.isClientSide()) {
            NDifficultyTier tier = NDifficulty.difficultyLevel(level).tier();
            int ingots = switch (tier) {
                case EASY, NORMAL -> 10;
                case HARD -> 11;
                case EXPERT, PERILOUS -> 12;
            };
            ItemHandlerHelper.giveItemToPlayer(player, new ItemStack(BabelItems.ORIGINIUM_INGOT.get(), ingots));
            if (tier != NDifficultyTier.EASY) {
                player.giveExperienceLevels(1);
            }
        }
    }
}