package com.susen36.babel.capability.ep;

import com.mojang.datafixers.util.Pair;
import com.susen36.babel.BabelMod;
import com.susen36.babel.api.elemental.ElementType;
import com.susen36.babel.api.elemental.HurtResult;
import com.susen36.babel.api.event.ElementEvent;
import com.susen36.babel.elemental.*;
import com.susen36.babel.elemental.base.AbstractEPCapability;
import com.susen36.babel.elemental.base.ElementalInjurySource;
import com.susen36.babel.event.BabelEventFactory;
import com.susen36.babel.network.BabelNetwork;
import com.susen36.babel.network.receive.EPSyncMessage;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.util.INBTSerializable;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.OptionalInt;
import java.util.function.Consumer;

// 单实体的元素损伤容器：按类型持有五份损伤状态，负责自然回复、破条计时与客户端同步。
public class EPCapability implements INBTSerializable<CompoundTag> {
    private final LivingEntity entity;
    private final Map<AbstractEPCapability.EPType, AbstractEPCapability> EP_TYPES = new HashMap<>();
     private static final int REGEN_DELAY_TICKS = 200;
    private static final int REGEN_INTERVAL_TICKS = 60;
    private static final int REGEN_AMOUNT = 3;

    private int underBreakTick;
    private boolean underBreakDirty;
    private int regenDelayTick;
    private int regenIntervalTick;

    public static final ResourceLocation ID = new ResourceLocation(BabelMod.MODID, "ep_cap");

    public EPCapability(LivingEntity living) {
        this.entity = living;
        this.EP_TYPES.put(AbstractEPCapability.EPType.NERVOUS, new NervousInjury(living));
        this.EP_TYPES.put(AbstractEPCapability.EPType.CORROSION, new CorrosionInjury(living));
        this.EP_TYPES.put(AbstractEPCapability.EPType.BURN, new BurnInjury(living));
        this.EP_TYPES.put(AbstractEPCapability.EPType.NECROSIS, new NecrosisInjury(living));
        this.EP_TYPES.put(AbstractEPCapability.EPType.FRENZY, new FrenzyInjury(living));
    }

    private boolean isEntityProtected() {
        if (entity instanceof Player player) {
            if (player.isCreative() || player.isSpectator()) {
                return true;
            }
        }
        return entity != null && entity.isInvulnerable();
    }

    public void setUnderBreak(int ticks) {
        if (isEntityProtected()) return;
        if (ticks < 0) ticks = 0;
        if (this.underBreakTick != ticks) {
            this.underBreakTick = ticks;
            this.underBreakDirty = true;
            if (entity != null && !entity.level().isClientSide) {
                this.syncDirty();
            }
        }
    }

    public boolean isUnderBreak() {
        return underBreakTick > 0;
    }

    /** EMPTY 或未附有该类型的状态时无值；0 是有效剩余值。 */
    public OptionalInt getValue(ElementType type) {
        AbstractEPCapability state = type == ElementType.EMPTY ? null : getEP(AbstractEPCapability.EPType.fromApi(type));
        return state == null ? OptionalInt.empty() : OptionalInt.of(state.getValue());
    }

    /** 兼容旧调用：缺失时返回 -1。 */
    public int getValue(AbstractEPCapability.EPType pType) {
        return getValue(pType.apiType()).orElse(-1);
    }

    public boolean hurt(AbstractEPCapability.EPType pType, ElementalInjurySource<?> pSource, int pAmount) {
        return hurt(pType, pSource, pAmount, ElementEvent.HurtType.DEFAULT, null);
    }

    public boolean hurt(AbstractEPCapability.EPType pType, ElementalInjurySource<?> pSource, int pAmount, ElementEvent.HurtType hurtType, @Nullable LivingEntity attacker) {
        if (pType.isEmpty()) return false;
        if (isEntityProtected()) return false;
        AbstractEPCapability ep = EP_TYPES.get(pType);
        if (ep != null) {
            ElementEvent.Hurt event = BabelEventFactory.onElementalHurt(entity, pType.apiType(), pSource, pAmount, hurtType, attacker);
            if (event.isCanceled()) return false;
            HurtResult result = event.getAmount() == 0
                    ? new HurtResult(true, false, HurtResult.Reason.ZERO_AMOUNT, 0, 0, pSource)
                    : ep.hurtAndBurst(pSource, event.getAmount());
            BabelEventFactory.afterElementalHurt(entity, pType.apiType(), pSource, result);
            if (!result.failed()) {
                if (result.damage() > 0) {
                    this.resetRegenDelay();
                }
                if (result.shouldBurst()) {
                    int baseDamage = result.burstDamage();
                    float damageMultiplier = BabelEventFactory.onElementalBurst(entity, pType.apiType(), pSource, baseDamage);
                    doOnBurst();
                    ep.doBurst(baseDamage, damageMultiplier);
                }
                if (entity != null && !entity.level().isClientSide) {
                    this.syncDirty();
                }
                return true;
            }
        }
        return false;
    }

    public boolean hurt(AbstractEPCapability.EPType pType, int pAmount) {
        return hurt(pType, ElementalInjurySource.fromNothing(), pAmount);
    }

    public boolean hurt(AbstractEPCapability.EPType pType, int pAmount, ElementEvent.HurtType hurtType, @Nullable LivingEntity attacker) {
        return hurt(pType, ElementalInjurySource.fromNothing(), pAmount, hurtType, attacker);
    }

    public void heal(AbstractEPCapability.EPType pType, int pAmount) {
        if (pType.isEmpty()) return;
        AbstractEPCapability ep = EP_TYPES.get(pType);
        if (ep != null) {
            ElementEvent.Heal event = BabelEventFactory.onElementalHeal(entity, pType.apiType(), ElementalInjurySource.fromNothing(), pAmount);
            if (!event.isCanceled() && event.getAmount() > 0) {
                ep.heal(event.getAmount());
                if (entity != null && !entity.level().isClientSide) {
                    this.syncDirty();
                }
            }
        }
    }

    public void resetRegenDelay() {
        this.regenDelayTick = REGEN_DELAY_TICKS;
        this.regenIntervalTick = 0;
    }

    public boolean tick() {
        boolean burstJustEnded = false;
        for (AbstractEPCapability ep : EP_TYPES.values()) {
            boolean wasUnderBurst = ep.underBurst();
            ep.tick();
            if (wasUnderBurst && !ep.underBurst()) {
                burstJustEnded = true;
            }
        }
        if (burstJustEnded) {
            forEachEPType(AbstractEPCapability::restoreValue);
        }
        if (regenDelayTick > 0) {
            regenDelayTick--;
        } else {
            regenIntervalTick++;
            if (regenIntervalTick >= REGEN_INTERVAL_TICKS) {
                regenIntervalTick = 0;
                forEachEPType(ep -> ep.heal(REGEN_AMOUNT));
            }
        }
        if (underBreakTick > 0) {
            underBreakTick--;
            underBreakDirty = true;
        }
        return burstJustEnded;
    }

    @Nullable
    public AbstractEPCapability getCurrentElement() {
        int leastValue = Integer.MAX_VALUE;
        AbstractEPCapability currentElement = null;
        for (AbstractEPCapability.EPType type : AbstractEPCapability.EPType.values()) {
            if (type.isEmpty()) continue;
            AbstractEPCapability ep = EP_TYPES.get(type);
            if (ep == null || ep.getValue() >= leastValue) continue;
            leastValue = ep.getValue();
            currentElement = ep;
        }
        return currentElement;
    }

    public Pair<Float, AbstractEPCapability.EPType> getDisplayingProgress() {
        AbstractEPCapability currentElement = getCurrentElement();
        return currentElement == null
                ? Pair.of(1.0F, AbstractEPCapability.EPType.NERVOUS)
                : Pair.of(currentElement.getInjuryProgress(), currentElement.getType());
    }

    private void doOnBurst() {
        forEachEPType(ep -> ep.doBesideBurst(ep.lockTick()));
    }

    public void forEachEPType(Consumer<AbstractEPCapability> operation) {
        for (AbstractEPCapability ep : EP_TYPES.values()) {
            operation.accept(ep);
        }
    }

    @Nullable
    public LivingEntity getEntity() {
        return entity;
    }

    @Nullable
    public AbstractEPCapability getEP(AbstractEPCapability.EPType type) {
        return EP_TYPES.get(type);
    }

    @Override
    public CompoundTag serializeNBT() {
        CompoundTag tag = new CompoundTag();
        forEachEPType(ep -> tag.put("ep." + ep.getType().getNickName(), ep.serializeNBT()));
        tag.putInt("underBreakTick", underBreakTick);
        return tag;
    }

    public CompoundTag serializeSyncNBT() {
        CompoundTag tag = new CompoundTag();
        forEachEPType(ep -> {
            if (ep.consumeDirty()) {
                tag.put("ep." + ep.getType().getNickName(), ep.serializeNBT());
            }
        });
        if (underBreakDirty) {
            underBreakDirty = false;
            tag.putInt("underBreakTick", underBreakTick);
        }
        return tag;
    }

    public void sync() {
        if (entity == null) return;
        BabelNetwork.sendToTrackingAndSelf(entity, new EPSyncMessage(entity.getId(), serializeNBT()));
    }

    public void syncDirty() {
        if (entity != null && isDirty()) {
            CompoundTag nbt = serializeSyncNBT();
            if (!nbt.isEmpty()) {
                BabelNetwork.sendToTrackingAndSelf(entity, new EPSyncMessage(entity.getId(), nbt));
            }
        }
    }

    public boolean isDirty() {
        if (underBreakDirty) {
            return true;
        }
        for (AbstractEPCapability ep : EP_TYPES.values()) {
            if (ep.isDirty()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void deserializeNBT(CompoundTag tag) {
        forEachEPType(ep -> {
            String key = "ep." + ep.getType().getNickName();
            if (tag.contains(key)) {
                ep.deserializeNBT(tag.getCompound(key));
            }
        });
        if (tag.contains("underBreakTick")) {
            underBreakTick = tag.getInt("underBreakTick");
        }
    }
}