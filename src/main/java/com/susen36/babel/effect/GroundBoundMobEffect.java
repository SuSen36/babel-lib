package com.susen36.babel.effect;

import com.susen36.babel.BabelMod;
import com.susen36.babel.init.BabelEntityTypeTags;
import com.susen36.babel.init.BabelMobEffects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.FlyingAnimal;

public final class GroundBoundMobEffect extends MobEffect {
    private static final String START_Y = BabelMod.MODID + ":ground_bound_start_y";
    private static final double PHASING_DROP = 5.0D;

    public GroundBoundMobEffect() {
        super(MobEffectCategory.HARMFUL, 0x836C63);
    }

    @Override
    public void addAttributeModifiers(LivingEntity entity, AttributeMap attributes, int amplifier) {
        super.addAttributeModifiers(entity, attributes, amplifier);
        if (entity instanceof ServerPlayer player && player.isFallFlying()) {
            player.stopFallFlying();
        }
        // 原版在刷新等级时也会调用此方法。只在首次施加时记录起点，并随实体存档。
        CompoundTag data = entity.getPersistentData();
        if (!data.contains(START_Y, Tag.TAG_DOUBLE)) {
            data.putDouble(START_Y, entity.getY());
            if (entity.noPhysics && !entity.level().isClientSide()) {
                entity.setDeltaMovement(0.0D, 0.0D, 0.0D);
                double dy = phasingDisplacement(entity);
                if (dy < 0.0D) {
                    double targetY = entity.getY() + dy;
                    if (entity instanceof ServerPlayer player) {
                        player.teleportTo(player.getX(), targetY, player.getZ());// 玩家还需要校正其客户端位置；普通实体走原版无碰撞移动的 setPos 路径。
                    } else {
                        entity.setPos(entity.getX(), targetY, entity.getZ());
                    }
                }
            }
        }
    }

    public void onRemoved(LivingEntity entity) {
        entity.getPersistentData().remove(START_Y);
    }

    public static double phasingDisplacement(LivingEntity entity) {
        CompoundTag data = entity.getPersistentData();
        if (!data.contains(START_Y, Tag.TAG_DOUBLE)) {
            data.putDouble(START_Y, entity.getY());
        }
        double targetY = Math.max(entity.level().getMinBuildHeight(), data.getDouble(START_Y) - PHASING_DROP);
        return Math.min(0.0D, targetY - entity.getY());
    }

    public static boolean isGroundBound(LivingEntity entity) {
        return entity.hasEffect(BabelMobEffects.GROUND_BOUND.get());
    }

    public static boolean isNaturalFlyer(LivingEntity entity) {
        return entity instanceof FlyingMob || entity instanceof FlyingAnimal
                || (entity instanceof Mob && entity.getAttributes().hasAttribute(Attributes.FLYING_SPEED))
                || entity.getType().is(BabelEntityTypeTags.AIRBORNE_UNITS);
    }

}