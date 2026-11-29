package com.susen36.babel.mixin;

import com.susen36.babel.effect.GroundBoundMobEffect;
import com.susen36.babel.init.BabelDamageTypes;
import com.susen36.babel.init.BabelMobEffects;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeMod;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityMixin {

    @Unique
    private int babel$lastGroundBoundMove = Integer.MIN_VALUE;
    @Unique
    private double babel$fallVelocity;

    @ModifyVariable(method = "move", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private Vec3 babel$groundBoundMovement(Vec3 movement, MoverType type) {
        if ((type == MoverType.SELF || type == MoverType.PLAYER) && (Object) this instanceof LivingEntity living
                && GroundBoundMobEffect.isGroundBound(living)) {
            double dy = Math.min(0.0D, movement.y);
            if (living.noPhysics) {
                // 保持穿透。只由服务端按施加位置下移，客户端不从同步后的位置再扣五格。
                dy = living.level().isClientSide() ? 0.0D : GroundBoundMobEffect.phasingDisplacement(living);
                living.setDeltaMovement(Vec3.ZERO);
            } else if (GroundBoundMobEffect.isNaturalFlyer(living)) {
                // FlyingMob 等的 travel 不积分重力；用实体的 Forge 重力值替代飞行 AI 的升力，不再叠加原速度。
                if (babel$lastGroundBoundMove != living.tickCount) {
                    if (living.onGround() || babel$lastGroundBoundMove != living.tickCount - 1) {
                        babel$fallVelocity = Math.min(0.0D, movement.y);
                    }
                    double gravity = living.getAttributeValue(ForgeMod.ENTITY_GRAVITY.get());
                    if (gravity <= 0.0D) {
                        gravity = ForgeMod.ENTITY_GRAVITY.get().getDefaultValue();
                    }
                    babel$fallVelocity = (babel$fallVelocity - gravity) * 0.98D;
                    dy = babel$fallVelocity;
                    babel$lastGroundBoundMove = living.tickCount;
                } else {
                    dy = 0.0D;
                }
                if (living instanceof Bat bat && bat.isResting() && !living.level().isClientSide()) {
                    bat.setResting(false);
                }
                living.setDeltaMovement(0.0D, dy, 0.0D);
            } else {
                living.setDeltaMovement(0.0D, dy, 0.0D);
            }
            movement = new Vec3(0.0D, dy, 0.0D);
        }
        return movement;
    }

    @Inject(method = "isInvulnerableTo", at = @At("HEAD"), cancellable = true)
    private void sleepingIsInvulnerableTo(DamageSource source, CallbackInfoReturnable<Boolean> cir) {
        Entity self = (Entity) (Object) this;
        if (self instanceof LivingEntity living
                && living.hasEffect(BabelMobEffects.SLEEP.get())
                && !source.is(BabelDamageTypes.HURTS_SLEEPING)
                && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && !source.isCreativePlayer()) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "isInvulnerable", at = @At("HEAD"), cancellable = true)
    private void sleepingIsInvulnerable(CallbackInfoReturnable<Boolean> cir) {
        Entity self = (Entity) (Object) this;
        if (self instanceof LivingEntity living && living.hasEffect(BabelMobEffects.SLEEP.get())) {
            cir.setReturnValue(true);
        }
    }
}