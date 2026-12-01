package com.susen36.babel.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 暴露 {@link LivingEntity#lastHurt}，供闪避成功后手动补受击间隔使用。
 * <p>闪避在 {@code LivingAttackEvent} 阶段取消，{@code hurt} 不会执行到
 * {@code lastHurt = amount}，若不补齐，史莱姆下一 tick 的碰撞会立刻再次判定。
 */
@Mixin(LivingEntity.class)
public interface LivingEntityAccessor {
    @Accessor("lastHurt")
    void setLastHurt(float lastHurt);
}
