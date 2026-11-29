package com.susen36.babel.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.susen36.babel.effect.FragileMobEffect;
import com.susen36.babel.effect.GroundBoundMobEffect;
import com.susen36.babel.effect.InvisibleMobEffect;
import com.susen36.babel.event.BabelEventFactory;
import com.susen36.babel.init.BabelMobEffects;
import com.susen36.babel.item.HandOfFlowingWaterItem;
import com.susen36.babel.item.HandOfSwordItem;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @Unique
    private double feeblenessUseTickRemainder;

    @Shadow
    public int useItemRemaining;

    @Shadow
    protected abstract void completeUsingItem();

    @Shadow
    public abstract int getUseItemRemainingTicks();

    @Shadow
    protected abstract boolean shouldTriggerItemUseEffects();

    @Shadow
    protected abstract void triggerItemUseEffects(ItemStack stack, int count);

    @ModifyReturnValue(method = "getDamageAfterMagicAbsorb", at = @At("RETURN"))
    private float applyFragile(float damage, DamageSource source, float incomingDamage) {
        return FragileMobEffect.modifyIncomingDamage((LivingEntity) (Object) this, source, damage);
    }

    @ModifyExpressionValue(method = "aiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;isImmobile()Z"))
    private boolean isImmobileWhileSleepingOrStunned(boolean original) {
        LivingEntity self = (LivingEntity) (Object) this;
        return original || self.hasEffect(BabelMobEffects.SLEEP.get()) || self.hasEffect(BabelMobEffects.STUN.get());
    }

    @Inject(method = "startUsingItem", at = @At(value = "FIELD",
            target = "Lnet/minecraft/world/entity/LivingEntity;useItemRemaining:I", opcode = Opcodes.PUTFIELD,
            shift = At.Shift.AFTER))
    private void resetUseTickRemainderOnStart(InteractionHand hand, CallbackInfo ci) {
        feeblenessUseTickRemainder = 0.0D;
    }

    @Inject(method = "updateUsingItem", at = @At("HEAD"), cancellable = true)
    private void updateUsingItemWithFeebleness(ItemStack itemStack, CallbackInfo ci) {
        LivingEntity entity = (LivingEntity) (Object) this;
        if (entity instanceof Player player && (player.hasEffect(BabelMobEffects.FEEBLENESS.get())
                || (HandOfFlowingWaterItem.isFlowing(player) && HandOfFlowingWaterItem.isBowOrCrossbow(itemStack)))) {
            itemStack.onUseTick(player.level(), player, this.getUseItemRemainingTicks());
            if (this.shouldTriggerItemUseEffects()) {
                this.triggerItemUseEffects(itemStack, 5);
            }
            // 满蓄力后冻结倒计时：渲染器拉弓插值假设每 tick 恰好 -1，变速递减会把满蓄力正弦颤动放大成抖动
            int fullChargeTicks = itemStack.getItem() instanceof CrossbowItem ? CrossbowItem.getChargeDuration(itemStack) : BowItem.MAX_DRAW_DURATION;
            if (this.useItemRemaining <= 0) {
                // stopUsingItem 会把 useItemRemaining 置 0，此时使用已被中断，不能按剩余量跨零判定完成
                feeblenessUseTickRemainder = 0.0D;
            } else if (!itemStack.useOnRelease() || this.useItemRemaining > itemStack.getUseDuration() - fullChargeTicks) {
                double useRate = Mth.clamp(player.getAttributeValue(Attributes.ATTACK_SPEED) / 4.0D, 0.1D, 8.0D);
                if (HandOfFlowingWaterItem.isFlowing(player)) {
                    useRate *= 1.0D + 0.25D * HandOfFlowingWaterItem.activeStacks(player);
                }
                feeblenessUseTickRemainder += useRate;
                int ticksToRemove = Mth.floor(feeblenessUseTickRemainder);
                feeblenessUseTickRemainder -= ticksToRemove;
                this.useItemRemaining -= ticksToRemove;
                if (this.useItemRemaining <= 0) {
                    this.useItemRemaining = 0;
                    feeblenessUseTickRemainder = 0.0D;
                    if (!player.level().isClientSide() && !itemStack.useOnRelease()) {
                        this.completeUsingItem();
                    }
                }
            }
            ci.cancel();
        } else {
            feeblenessUseTickRemainder = 0.0D;
        }
    }

    @ModifyExpressionValue(method = {"travel", "getFluidFallingAdjustedMovement"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;isNoGravity()Z"))
    private boolean babel$useGravityWhileGroundBound(boolean noGravity) {
        LivingEntity self = (LivingEntity) (Object) this;
        return noGravity && (self.noPhysics || !GroundBoundMobEffect.isGroundBound(self));
    }

    @Inject(method = "onEffectRemoved", at = @At("TAIL"))
    private void babel$endGroundBound(MobEffectInstance instance, CallbackInfo ci) {
        if (instance.getEffect() instanceof GroundBoundMobEffect effect) {
            effect.onRemoved((LivingEntity) (Object) this);
        }
    }

    // 只在原版和 Forge 接受本次施加后替换浮空；若清除浮空被否决，也不写入缚地。
    @ModifyExpressionValue(method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;canBeAffected(Lnet/minecraft/world/effect/MobEffectInstance;)Z"))
    private boolean babel$replaceLevitation(boolean accepted, MobEffectInstance incoming) {
        LivingEntity target = (LivingEntity) (Object) this;
        if (accepted && incoming.getEffect() instanceof GroundBoundMobEffect && !target.level().isClientSide()
                && target.hasEffect(MobEffects.LEVITATION)) {
            accepted = target.removeEffect(MobEffects.LEVITATION);
        }
        return accepted;
    }

    @ModifyVariable(method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z", at = @At("HEAD"), argsOnly = true)
    private MobEffectInstance onAddEffect(MobEffectInstance effect) {
        return BabelEventFactory.onAddEffect((LivingEntity) (Object) this, effect);
    }

    @Inject(method = "getVisibilityPercent", at = @At("RETURN"), cancellable = true)
    private void reduceVisibilityWhenInvisible(Entity looker, CallbackInfoReturnable<Double> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        MobEffectInstance invisible = self.getEffect(BabelMobEffects.INVISIBLE.get());
        if (invisible != null) {
            float factor = (float) (InvisibleMobEffect.VISIBILITY_FACTOR / (1 << invisible.getAmplifier()));
            cir.setReturnValue(cir.getReturnValueD() * factor);
        }
    }

    @ModifyExpressionValue(
            method = "getDamageAfterArmorAbsorb",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/damagesource/CombatRules;getDamageAfterAbsorb(FFF)F"
            )
    )
    private float babel$handOfSwordArmorPenetration(float originalDamage, DamageSource source, float amount) {
        if (HandOfSwordItem.isArmorPenetrating(source)) {
            return amount - (amount - originalDamage) * 0.3F;
        }
        return originalDamage;
    }
}