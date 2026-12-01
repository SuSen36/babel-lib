package com.susen36.babel.event;

import com.susen36.babel.BabelMod;
import com.susen36.babel.collectible.CollectibleItem;
import com.susen36.babel.collectible.Collectibles;
import com.susen36.babel.init.*;
import com.susen36.babel.mixin.LivingEntityAccessor;
import com.susen36.babel.util.DataUtils;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = BabelMod.MODID)
public class InjuryCheckEvents {

    @SubscribeEvent
    public static void onDamage(LivingDamageEvent event) {
        defaultCheck(event);
    }

    /**
     * 默认检查顺序：
     * 次数盾，
     * 抗性，
     * 屏障
     * <p>闪避见 {@link #onLivingAttack(LivingAttackEvent)}
     */
    private static void defaultCheck(LivingDamageEvent event) {
        defaultShieldCheck(event);
        defaultResistanceCheck(event);
        defaultBarrierCheck(event);
    }

    //TODO 优先级关联
    private static void priorityCheck(LivingDamageEvent event) {
    }

    /**
     * 默认次数盾检查
     */
    private static void defaultShieldCheck(LivingDamageEvent event) {
        DamageSource source = event.getSource();
        LivingEntity entity = event.getEntity();
        boolean isShieldUsed = false;
        if (event.getAmount() > 0.0F && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && !source.is(DamageTypeTags.BYPASSES_EFFECTS)) {
            if (entity instanceof Player player) {
                Collectibles data = Collectibles.getData(player);
                if (data != null) {
                    for (Item item : data.getUsed()){
                        if (item instanceof CollectibleItem.CustomShieldCollectibleItem shieldItem){
                            if(shieldItem.use(player)){
                                isShieldUsed = true;
                                event.setAmount(0.0F);
                                break;
                            }
                        }
                    }
                }
            }else {
                AttributeInstance instance = entity.getAttribute(BabelAttributes.SHIELD.get());
                if(instance != null){
                    double layers = instance.getValue();
                    if (layers >= 1.0) {
                        instance.setBaseValue(layers - 1.0);
                        event.setAmount(0.0F);
                        isShieldUsed = true;
                    }
                }
            }
            if (isShieldUsed) {
                entity.level().playSound(null, entity.blockPosition(), BabelSounds.BARRIER.get(),
                        SoundSource.HOSTILE, 2.0F, (float) Mth.nextDouble(RandomSource.create(), 0.9, 1.1));
            }
        }
    }

    /**
     * 默认抗性检查
     */
    private static void defaultResistanceCheck(LivingDamageEvent event) {
        LivingEntity entity = event.getEntity();
        DamageSource source = event.getSource();
        if (DataUtils.isNotReal(source)) {
            float originalAmount = event.getAmount();
            float amount = originalAmount;
            if (DataUtils.isMagic(source)) {
                AttributeInstance magic = entity.getAttribute(BabelAttributes.MAGIC_RESISTANCE.get());
                if (magic != null) {
                    double v = magic.getValue();
                    v = BabelEventFactory.modifyEffectiveResistanceValue(entity, source, amount, v);
                    if (v > 0) {
                        amount *= (float) ((100.0 - Mth.clamp(v, 0.0, 100.0)) * 0.01);
                    }
                }
            } else if (DataUtils.isPhysical(source)) {
                AttributeInstance defense = entity.getAttribute(BabelAttributes.DEFENSE.get());
                if (defense != null) {
                    double v = defense.getValue();
                    v = BabelEventFactory.modifyEffectiveDefenseValue(entity, source, amount, v);
                    if (v > 0) {
                        amount -= (float) v;
                    }
                }
            }
            amount = Math.max(originalAmount * 0.05F, amount);
            if (amount < originalAmount) {
                event.setAmount(amount);
            }
        }
    }

    /**
     * 默认屏障检查
     */
    private static void defaultBarrierCheck(LivingDamageEvent event) {
        DamageSource source = event.getSource();
        LivingEntity entity = event.getEntity();
        boolean isBarrierUsed = false;
        if (!source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && !source.is(DamageTypeTags.BYPASSES_EFFECTS)) {
            if (entity instanceof Player player) {
                Collectibles data = Collectibles.getData(player);
                if (data != null) {
                    for (Item item :data.getUsed()){
                        if (item instanceof CollectibleItem.CustomBarrierCollectibleItem barrierItem){
                            float damageAmount = event.getAmount();
                            float remainedDamageAmount = barrierItem.use(player, damageAmount);
                            event.setAmount(remainedDamageAmount);
                            isBarrierUsed = true;
                            if (remainedDamageAmount == 0) {
                                break;
                            }
                        }
                    }
                }
            }else {
                AttributeInstance instance = entity.getAttribute(BabelAttributes.BARRIER.get());
                if(instance != null){
                    float barrier = (float) instance.getValue();
                    float damage = event.getAmount();
                    if (barrier > 0.0F) {
                        if (barrier <= damage) {
                            event.setAmount( damage - barrier);
                            instance.setBaseValue(0);
                        }else {
                            instance.setBaseValue( barrier - damage);
                            event.setAmount(0);
                        }
                        isBarrierUsed = true;
                    }
                }
            }
            if (isBarrierUsed) {
                entity.level().playSound(null, entity.blockPosition(), BabelSounds.BARRIER.get(),
                        SoundSource.HOSTILE, 2.0F, (float) Mth.nextDouble(RandomSource.create(), 0.9, 1.1));
            }
        }
    }

    /**
     * 闪避在 {@link LivingAttackEvent} 阶段判定。
     * <p>
     * 通过手动加入间隔避免史莱姆tick数的攻击
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingAttack(LivingAttackEvent event) {
        defaultDodgeCheck(event);
    }

    /**
     * 默认闪避检查
     */
    private static void defaultDodgeCheck(LivingAttackEvent event) {
        LivingEntity entity = event.getEntity();
        DamageSource source = event.getSource();
        if (entity.level().isClientSide || entity.invulnerableTime > 10) {
            // 只在服务端判定；受击间隔内交给原版逻辑，不重复掷骰
            return;
        }
        AttributeInstance dodgeRate = entity.getAttribute(DataUtils.isMagic(source) ? BabelAttributes.MAGIC_MISS_RATE.get() : BabelAttributes.PHYSICAL_MISS_RATE.get());
        if (!event.isCanceled() && dodgeRate != null && dodgeRate.getValue() > 0
                && !source.is(BabelDamageTags.BYPASS_MISS)
                && !entity.hasEffect(BabelMobEffects.SILENCED.get())
                && (source.is(BabelDamageTags.SKIP_SOURCE_CHECK) || source.getEntity() != null)
                && entity.getRandom().nextDouble() * 100 < dodgeRate.getValue()) {
            if (entity.level() instanceof ServerLevel level) {
                SimpleParticleType particle = DataUtils.isMagic(source) ? BabelParticles.MISS_MAGIC.get() : BabelParticles.MISS_PHYSICAL.get();
                level.sendParticles(particle, entity.getX(), entity.getY(), entity.getZ(), 6, 1, 1, 1, 0.1);
            }
            BabelEventFactory.postDodge(entity, source);
            event.setCanceled(true);
            entity.invulnerableTime = 20;
            ((LivingEntityAccessor) entity).setLastHurt(event.getAmount());
        }
    }
}
