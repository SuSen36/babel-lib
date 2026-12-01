package com.susen36.babel.item;

import com.susen36.babel.BabelMod;
import com.susen36.babel.capability.BabelCapability;
import com.susen36.babel.capability.health.HealthCapability;
import com.susen36.babel.collectible.*;
import com.susen36.babel.init.BabelAttributes;
import com.susen36.babel.init.BabelBlocks;
import com.susen36.babel.util.BlockUtils;
import com.susen36.babel.util.LifePointUtils;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

//Visage of Crowned Fates
public class RoyalFateItem extends CollectibleItem.CustomCollectibleItem {

	public static final String MAX_LIFE_POINT_FIX = "max_life_point_fix";

	/**
	 * 独立的永久修饰符 UUID：不再依赖 CollectibleAttributes.reconcile 的
	 * “藏品处于 used 状态”判断，所以藏品过期/移除后上限惩罚依然存在。
	 */
	private static final UUID MAX_LIFE_POINT_FIX_UUID = UUID.nameUUIDFromBytes(
			(BabelMod.MODID + ":royal_fate_max_life_point_fix").getBytes(StandardCharsets.UTF_8));

	public RoyalFateItem() {
		super(new Item.Properties().stacksTo(1).fireResistant(), 25, false, CollectibleTiers.RARE, new CollectibleItem.Levels(0, 1, 0),
				CollectibleActivation.builder()
						.sound(SoundEvents.WARDEN_DEATH, 2F, 1F)
						.particle(ParticleTypes.END_ROD, 72)
						.showOverlay(true)
						.build());
	}

	@Override
	protected CollectibleEffect prepareActivation(Player player) {
		// 先把既有惩罚挂回去，保证读到的上限是“已折算”后的值；
		// 否则重登/重生后的首次激活会把基础上限再兑换一次。
		applyMaxLifePointFix(player);
		int converted = LifePointUtils.getMaxLifePoint(player) - 1;
		if (converted > 0) {
			setMaxLifePointFix(player, getMaxLifePointFix(player) + converted);
			// 先落永久修饰符，再执行效果；之后即使藏品消失也不会被回收
			applyMaxLifePointFix(player);
		}
		return (stack, level, owner) -> {
			LifePointUtils.addShieldPoint(owner, converted);
			onEffectStarted(stack, level, owner);
		};
	}

	@Override
	public void onEffectStarted(ItemStack stack, Level level, Player player) {
		LifePointUtils.addShieldPoint(player, 3);
		LifePointUtils.setLifePoint(player, 1);
	}

	@Override
	protected InteractionResultHolder<ItemStack> onSneakUse(Level level, Player player, InteractionHand hand) {
		return BlockUtils.setBlockByUse(level,player,hand,BabelBlocks.KING_PEDESTAL);
	}

	/**
	 * 确保 MAX_LIFE_POINT 上存在 -fix 的永久修饰符。
	 * <p>登录、重生、切换维度后调用一次即可；与藏品是否还在 used 列表无关。
	 */
	public static void applyMaxLifePointFix(Player player) {
		if (player.level().isClientSide) {
			return;
		}
		AttributeInstance instance = player.getAttribute(BabelAttributes.MAX_LIFE_POINT.get());
		if (instance == null) {
			return;
		}
		int fix = getMaxLifePointFix(player);
		AttributeModifier existing = instance.getModifier(MAX_LIFE_POINT_FIX_UUID);
		if (fix <= 0) {
			if (existing != null) {
				instance.removeModifier(MAX_LIFE_POINT_FIX_UUID);
			}
			return;
		}
		if (existing != null && Mth.equal(existing.getAmount(), -fix)) {
			return;
		}
		if (existing != null) {
			instance.removeModifier(MAX_LIFE_POINT_FIX_UUID);
		}
		instance.addPermanentModifier(new AttributeModifier(MAX_LIFE_POINT_FIX_UUID,
				"babel:royal_fate_max_life_point_fix", -fix, AttributeModifier.Operation.ADDITION));
		// 上限降低后夹取当前目标生命
		HealthCapability health = BabelCapability.getHealth(player);
		if (health != null) {
			health.setLives(health.getLives());
			health.sync();
		}
	}

	/**
	 * 死亡后清空累计兑换值并移除惩罚：皇家命运的代价不跨死亡保留。
	 * <p>由 {@code BabelCapabilityEvents} 在死亡（且未被复活取消）时调用。
	 */
	public static void clearMaxLifePointFix(Player player) {
		if (player.level().isClientSide) {
			return;
		}
		setMaxLifePointFix(player, 0);
		AttributeInstance instance = player.getAttribute(BabelAttributes.MAX_LIFE_POINT.get());
		if (instance != null) {
			instance.removeModifier(MAX_LIFE_POINT_FIX_UUID);
		}
		HealthCapability health = BabelCapability.getHealth(player);
		if (health != null) {
			health.setLives(health.getLives());
			health.sync();
		}
	}

	/**
	 * 读取累计兑换值。数据放在 PlayerPersisted 下（重登/切维度保留），
	 * 死亡时由 {@link #clearMaxLifePointFix(Player)} 主动清零。
	 */
	private static int getMaxLifePointFix(Player player) {
		CompoundTag root = player.getPersistentData();
		// 兼容旧存档：早期写在根标签
		if (root.contains(MAX_LIFE_POINT_FIX, Tag.TAG_INT)) {
			setMaxLifePointFix(player, root.getInt(MAX_LIFE_POINT_FIX));
			root.remove(MAX_LIFE_POINT_FIX);
		}
		return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
				.getCompound(BabelMod.MODID).getInt(MAX_LIFE_POINT_FIX);
	}

	private static void setMaxLifePointFix(Player player, int value) {
		CompoundTag root = player.getPersistentData();
		CompoundTag persisted = root.getCompound(Player.PERSISTED_NBT_TAG);
		CompoundTag mod = persisted.getCompound(BabelMod.MODID);
		mod.putInt(MAX_LIFE_POINT_FIX, value);
		persisted.put(BabelMod.MODID, mod);
		root.put(Player.PERSISTED_NBT_TAG, persisted);
	}
}
