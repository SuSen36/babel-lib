package com.susen36.babel.event;

import com.susen36.babel.BabelMod;
import com.susen36.babel.api.event.LivingAddEffectEvent;
import com.susen36.babel.effect.GroundBoundMobEffect;
import com.susen36.babel.init.BabelMobEffectTags;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = BabelMod.MODID)
public final class GroundBoundEvents {
    // 失重每级 -0.2 击退抗性；按同一尺度，重量 3 对应 0.6。
    private static final double WEIGHT_THREE_RESISTANCE = 0.6D;

    private GroundBoundEvents() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onApplicable(MobEffectEvent.Applicable event) {
        LivingEntity target = event.getEntity();
        MobEffect effect = event.getEffectInstance().getEffect();
        // 客户端强制应用服务端同步包时，浮空可能已经被服务端移除，不再重判资格。
        if (!target.level().isClientSide()) {
            if (effect instanceof GroundBoundMobEffect) {
                // 已中缚地的玩家已经退出滑翔，续时仍需通过同一资格检查。
                boolean glidingOrBoundPlayer = target instanceof Player player
                        && (player.isFallFlying() || GroundBoundMobEffect.isGroundBound(player));
                if ((!glidingOrBoundPlayer && !GroundBoundMobEffect.isNaturalFlyer(target) && !target.hasEffect(MobEffects.LEVITATION))
                        || hasTaggedEffect(target, BabelMobEffectTags.STATUS_IMMUNITY)) {
                    event.setResult(Event.Result.DENY);
                }
            } else if (effect == MobEffects.LEVITATION && GroundBoundMobEffect.isGroundBound(target)) {
                event.setResult(Event.Result.DENY);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDuration(LivingAddEffectEvent event) {
        MobEffectInstance instance = event.getEffect();
        LivingEntity target = event.getEntity();
        if (instance.getEffect() instanceof GroundBoundMobEffect && !target.level().isClientSide() && instance.getDuration() > 1) {
            int divisor = target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) > WEIGHT_THREE_RESISTANCE ? 2 : 1;
            if (hasTaggedEffect(target, BabelMobEffectTags.STATUS_RESISTANCE)) {
                divisor *= 2;
            }
            if (divisor > 1) {
                // 有限效果至少保留 1 tick；无限时长 -1 不进入此分支。
                int duration = Math.max(1, instance.getDuration() / divisor);
                event.setEffect(new MobEffectInstance(instance.getEffect(), duration, instance.getAmplifier(),
                        instance.isAmbient(), instance.isVisible(), instance.showIcon()));
            }
        }
    }

    private static boolean hasTaggedEffect(LivingEntity target, TagKey<MobEffect> tag) {
        return target.getActiveEffects().stream().anyMatch(instance -> BuiltInRegistries.MOB_EFFECT.wrapAsHolder(instance.getEffect()).is(tag));
    }
}