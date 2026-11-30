package com.susen36.babel.collectible;

import com.susen36.babel.BabelConfig;
import com.susen36.babel.api.event.ElementEvent;
import com.susen36.babel.api.event.LifePointConsumeEvent;
import com.susen36.babel.difficulty.NDifficulty;
import com.susen36.babel.event.BabelEventFactory;
import com.susen36.babel.network.BabelNetwork;
import jdk.jfr.Unsigned;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.entity.living.*;
import net.minecraftforge.event.entity.player.CriticalHitEvent;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;

/**
 * 收藏品物品基类：实现 {@link CollectibleLike}，携带使用耗时、可重复使用标记、稀有度、层数与激活动画。
 * <p>
 * 具体效果由激活回调提供；需要属性加成或事件钩子时改用内嵌的 {@code CustomCollectibleItem}。
 */
public class CollectibleItem extends Item implements CollectibleLike {
    private final int useTicks;
    private final boolean canAlwaysUse;
    private final CollectibleTiers tier;
    private final Levels levels;
    private final CollectibleActivation activation;
    private static final double REPEAT_USE_DURATION_MULTIPLIER = 1.75D;

    public CollectibleItem(Properties properties, int useTicks, boolean canAlwaysUse, CollectibleTiers tier, Levels levels, CollectibleActivation activation) {
        super(properties.rarity(rarityForTier(tier)));// 稀有度统一由等级映射，覆盖调用方在 Properties 中手动设置的原版稀有度
        this.useTicks = useTicks;
        this.canAlwaysUse = canAlwaysUse;
        this.tier = tier;
        this.levels = levels;
        this.activation = activation;
    }

    /**
     * 等级 → 原版稀有度：高稀有度（ADVANCED）为 EPIC，稀有为 RARE，诅咒对齐原版诅咒附魔书为 UNCOMMON（诅咒另染红），低稀有度为 COMMON。
     */
    private static Rarity rarityForTier(CollectibleTiers tier) {
        Rarity rarity;
        if (tier == CollectibleTiers.CURSED) {
            rarity = Rarity.UNCOMMON;
        } else if (tier == CollectibleTiers.RARE) {
            rarity = Rarity.RARE;
        } else if (tier == CollectibleTiers.ADVANCED) {
            rarity = Rarity.EPIC;
        } else {
            rarity = Rarity.COMMON;
        }
        return rarity;
    }

    @Override
    public final CollectibleTiers getTier() {
        return tier;
    }

    // 稀有度仅由档位决定
    @Override
    public final Rarity getRarity(ItemStack stack) {
        return rarityForTier(tier);
    }

    /**
     * 诅咒级收藏品物品名染红（同原版负面附魔），其余沿用等级稀有度颜色。
     */
    @Override
    public final @NotNull Component getName(@NotNull ItemStack stack) {
        Component name;
        if (tier == CollectibleTiers.CURSED) {
            name = Component.translatable(this.getDescriptionId(stack)).withStyle(ChatFormatting.RED);
        } else {
            name = super.getName(stack);
        }
        return name;
    }

    /**
     * 所有收藏品通用逐行描述：键名按注册名生成，直到 lang 中不存在下一个 description_N 为止。
     * 每行优先读取 description_N.<难度小写>，缺失时回退 description_N（EASY 默认文案）。
     */
    @Override
    public void appendHoverText(@NotNull ItemStack stack, @Nullable Level level, @NotNull List<Component> tooltip, @NotNull TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        String descKey = this.getDescriptionId() + ".description";
        // 描述难度变体键：expert 为顶格挡位，险境及以上并入 expert
        String tierSuffix = "." + switch (NDifficulty.difficultyLevel(level).tier()) {
            case EASY -> "easy";
            case NORMAL -> "normal";
            case HARD -> "hard";
            case EXPERT, PERILOUS -> "expert";
        };
        Language language = Language.getInstance();
        for (int i = 0; ; i++) {
            String key = descKey + "_" + i;
            String tieredKey = key + tierSuffix;
            if (language.has(tieredKey)) {
                key = tieredKey;
            } else if (!language.has(key)) {
                break;
            }
            MutableComponent line = Component.translatable(key);
            if (i == 0) {
                tooltip.add(line.withStyle(ChatFormatting.AQUA));
            } else {
                tooltip.add(line.withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            }
        }
        // 红字只对应 usedUp（本次效果已兑现），与藏品是否生效无关
        if (level != null && level.isClientSide) {
            Player player = Minecraft.getInstance().player;
            if (player != null && Collectibles.isUsedUp(player, this)) {
                tooltip.add(Component.translatable("gui.babel.collectibles.used").withStyle(ChatFormatting.RED));
            }
        }
    }

    @Override
    public final int minLevel() {
        return levels.minLevel();
    }

    @Override
    public final int maxLevel() {
        return levels.maxLevel();
    }

    @Override
    public final int defaultLevel() {
        return levels.defaultLevel();
    }

    /**
     * 高稀有度收藏品被配置 ban_advanced_collectibles 禁用时，视为不可使用。
     */
    @SuppressWarnings("BooleanMethodIsAlwaysInverted")
    private boolean isBanned() {
        return tier == CollectibleTiers.ADVANCED && BabelConfig.BAN_ADVANCED_COLLECTIBLES.get();
    }

    @Override
    public final @NotNull InteractionResultHolder<ItemStack> use(
            @NotNull Level level,
            @NotNull Player player,
            @NotNull InteractionHand usedHand
    ) {
        InteractionResultHolder<ItemStack> result;
        if (!player.isShiftKeyDown()) {
            player.startUsingItem(usedHand);
            Collectibles usedData = Collectibles.getData(player);
            if (usedData != null && usedData.isUsed(this)) {
                player.useItemRemaining = Mth.ceil(this.useTicks * REPEAT_USE_DURATION_MULTIPLIER);
            }
            result = InteractionResultHolder.consume(player.getItemInHand(usedHand));
        } else {
            result = onSneakUse(level, player, usedHand);
        }
        return result;
    }

    /**
     * 蹲下使用时的特殊 hook，默认不执行任何收藏品流程。
     */
    @NotNull
    protected InteractionResultHolder<ItemStack> onSneakUse(
            @NotNull Level level,
            @NotNull Player player,
            @NotNull InteractionHand hand
    ) {
        return InteractionResultHolder.pass(player.getItemInHand(hand));
    }

    @Override
    public final @NotNull ItemStack finishUsingItem(
            @NotNull ItemStack stack,
            @NotNull Level level,
            @NotNull LivingEntity livingEntity
    ) {
        ItemStack result = stack;
        if (livingEntity instanceof Player player && level instanceof ServerLevel serverLevel) {
            if (canAlwaysUse || !isBanned()) {
                activate(serverLevel, player, stack, this);
                if (consumeOnActivation()) {
                    result = consumeSelf(stack, player);
                }
            } else {
                playFailure(level, player, stack);
            }
        }
        return result;
    }

    @Override
    public final int getUseDuration(@NotNull ItemStack stack) {
        return this.useTicks;
    }

    private void playSuccess(@NotNull Level level, @NotNull Player player, @NotNull ItemStack stack) {
        double x = player.getX();
        double y = player.getY();
        double z = player.getZ();
        if (level instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(
                    activation.particle(),
                    x, y + activation.particleYOffset(), z,
                    activation.paticleCount(),
                    1, 1, 1,
                    activation.particleSpeed()
            );
        }
        level.playSound(null, BlockPos.containing(x, y, z), activation.soundEvent(), SoundSource.NEUTRAL,
                activation.volume(), activation.pitch());
        if (player instanceof ServerPlayer serverPlayer) BabelNetwork.syncCollectibleUse(serverPlayer, stack);
    }

    private void playFailure(@NotNull Level level, @NotNull Player player, @NotNull ItemStack stack) {
        double x = player.getX();
        double y = player.getY();
        double z = player.getZ();
        SoundEvent sound = ForgeRegistries.SOUND_EVENTS.getValue(SoundEvents.CHEST_LOCKED.getLocation());
        if (sound != null) {
            level.playSound(
                    null,
                    BlockPos.containing(x, y, z),
                    sound,
                    SoundSource.NEUTRAL,
                    activation.volume(),
                    activation.pitch()
            );
        }
    }

    /** 有藏品数据时先更新并同步冷却；缺少数据只跳过状态写入，不跳过 Used 通知和激活效果。 */
    void activate(@NotNull ServerLevel level, @NotNull Player player, @NotNull ItemStack stack, @NotNull Item item) {
        CollectibleEffect effect = prepareActivation(player);
        Collectibles data = Collectibles.getData(player);
        if (data != null) {
            data.unmarkUsedUp(item);
            data.markUsed(item);
            data.cooldown.setCooldownEndTick(item, level.getServer(), BabelConfig.COLLECTIBLE_DURATION_TICKS.get());
        }
        BabelEventFactory.onUsed(player, item);
        playSuccess(level, player, stack);
        effect.onEffectStarted(stack, level, player);
        BabelNetwork.syncCollectibles(player);
    }

    /** 在标记激活和发布 Used 事件前捕获本次使用所需的状态；效果仍在原回调位置结算。 */
    protected CollectibleEffect prepareActivation(Player player) {
        return this::onEffectStarted;
    }

    /** 激活后是否立即消耗物品；触发型藏品可延后到效果结算时消耗。 */
    protected boolean consumeOnActivation() {
        return true;
    }

    private ItemStack consumeSelf(@NotNull ItemStack stack, @NotNull Player player) {
        ItemStack stackCopy = stack.copy();
        if (!player.getAbilities().instabuild) {
            stackCopy.shrink(1);
        }
        return stackCopy;
    }

    /**
     * 开启 autoUseOnGain 的收藏品（诅咒级默认开启）：进入背包且尚未激活时自动激活一次并消耗物品（创造模式不消耗）。
     */
    @Override
    public final void inventoryTick(@NotNull ItemStack stack, @NotNull Level level, @NotNull Entity entity, int slot, boolean selected) {
        super.inventoryTick(stack, level, entity, slot, selected);
        if (level instanceof ServerLevel serverLevel && activation.autoUseOnGain() && entity instanceof Player player && entity.tickCount % 10 == 0) {
            Collectibles data = Collectibles.getData(player);
            Item item = stack.getItem();
            if (data != null && !data.isUsed(item) && !isBanned()) {
                activate(serverLevel, player, stack, item);
                if (!player.getAbilities().instabuild) {
                    stack.shrink(1);
                }
            }
        }
    }

    /**
     * 收藏品激活时的效果，供子类重写，默认无效果。
     */
    public void onEffectStarted(
            @NotNull ItemStack stack,
            @NotNull Level level,
            @NotNull Player player
    ) {
    }

    @FunctionalInterface
    public interface CollectibleEffect {
        void onEffectStarted(
                @NotNull ItemStack stack,
                @NotNull Level level,
                @NotNull Player player
        );
    }

    public abstract static class CustomCollectibleItem extends CollectibleItem {
        private final List<AttributeBonus> attributeBonuses = new ArrayList<>();

        public CustomCollectibleItem(Properties properties, int useTicks, boolean canAlwaysUse, CollectibleTiers tier, Levels levels, CollectibleActivation activation) {
            super(properties, useTicks, canAlwaysUse, tier, levels, activation);
        }

        /**
         * 属性倍率来源：每 10 tick 对账时以返回值为层数，加成量 = perStack × 层数；未激活的收藏品统一按 0 处理，此回调不会被调用。
         */
        @FunctionalInterface
        public interface AttributeStacks {
            int getStacks(Player player, Item self);
        }

        public record AttributeBonus(Attribute attribute,
                                     double perStack,
                                     AttributeModifier.Operation operation,
                                     AttributeStacks stacks) {
        }

        public static final AttributeStacks ONE_STACK = (player, self) -> 1;

        public static final AttributeStacks LAYER_STACKS = (player, self) ->
                Collectibles.getLayerOrDefault(player, self);

        /** 固定值通道：收藏品激活期间恒定 perStack 加成；注册期即确定数值，不经过运行时上下文，无法读取玩家或世界状态。 */
        protected final CustomCollectibleItem addAttributeModifier(Attribute attribute, double perStack, AttributeModifier.Operation operation) {
            this.attributeBonuses.add(new AttributeBonus(attribute, perStack, operation, ONE_STACK));
            return this;
        }

        /** 叠层通道：层数取收藏品当前叠层数据（如石祭坛的击杀叠层），期望值 = perStack × 叠层数。 */
        protected final CustomCollectibleItem addLayerAttributeModifier(Attribute attribute, double perStack, AttributeModifier.Operation operation) {
            this.attributeBonuses.add(new AttributeBonus(attribute, perStack, operation, LAYER_STACKS));
            return this;
        }

        /**
         * 条件通道：每 10 tick 对账时以回调重新计算倍率，可读取玩家与世界状态（难度、时间、背包、周围实体等）；
         * 返回 0 移除修饰符，条件变化自动增删。需要运行时上下文的加成只能走此通道。
         */
        protected final CustomCollectibleItem addConditionalAttributeModifier(Attribute attribute, double perStack, AttributeModifier.Operation operation, AttributeStacks stacks) {
            this.attributeBonuses.add(new AttributeBonus(attribute, perStack, operation, stacks));
            return this;
        }

        public final List<AttributeBonus> getAttributeBonuses() {
            return List.copyOf(this.attributeBonuses);
        }

        protected static boolean matchesConfigured(Iterable<? extends String> rules, String name) {
            boolean matched = false;
            for (Object entry : rules) {
                if (name != null && entry instanceof String rule && BabelConfig.isValidRegistryRule(rule)) {
                    matched = rule.endsWith("*") ? name.regionMatches(0, rule, 0, rule.length() - 1) : name.equals(rule);
                    if (matched) {
                        break;
                    }
                }
            }
            return matched;
        }

        protected static int countUsedRelics(Player player, TagKey<Item> tag) {
            int count = 0;
            Collectibles data = Collectibles.getData(player);
            if (data != null) {
                for (Item relic : data.getUsed()) {
                    if (relic.builtInRegistryHolder().is(tag)) {
                        count++;
                    }
                }
            }
            return count;
        }

        /**
         * 分发器每 tick 对所有已激活收藏品调用一次；返回 true 的 tick 才继续执行 applyEffectTick，间隔节流在此方法内判定。
         */
        public boolean shouldApplyEffectTickThisTick(int tickCount, int layer) {
            return false;
        }

        public void applyEffectTick(Player player, int layer) {
        }

        /** 以玩家为中心的立方体半边长，32×32×32 即 16.0。 */
        public static final double MONSTER_RANGE = 16.0D;

        @FunctionalInterface
        public interface RangeEffect<T extends LivingEntity> {
            void apply(T entity, Player player, int layer);
        }

        /** 只描述目标范围和归属，不保存持有者或扫描结果。 */
        public record RangeTargetSelector<T extends LivingEntity>(Class<T> entityType, double range, @Nullable BiPredicate<LivingEntity, Player> ownerFilter) {
            List<T> scanCandidates(Player player) {
                return player.level().getEntitiesOfClass(entityType, new AABB(player.position(), player.position()).inflate(range));
            }

            boolean matches(T candidate, Player player) {
                return candidate != player && (ownerFilter == null || ownerFilter.test(candidate, player));
            }

            /** 即时查询；不读取或修改周期效果的候选缓存。 */
            public List<T> findTargets(Player player) {
                List<T> targets = scanCandidates(player);
                targets.removeIf(candidate -> !matches(candidate, player));
                return targets;
            }
        }

        public record RangeBinding<T extends LivingEntity>(RangeTargetSelector<T> selector, RangeEffect<T> effect) {
            public RangeBinding(Class<T> entityType, double range, RangeEffect<T> effect, @Nullable BiPredicate<LivingEntity, Player> ownerFilter) {
                this(new RangeTargetSelector<>(entityType, range, ownerFilter), effect);
            }

            public Class<T> entityType() {
                return selector.entityType();
            }

            public double range() {
                return selector.range();
            }

            @Nullable
            public BiPredicate<LivingEntity, Player> ownerFilter() {
                return selector.ownerFilter();
            }
        }

        private final List<RangeBinding<?>> rangeEffects = new ArrayList<>();

        /** 只声明范围；调用 findTargets(player) 时才扫描，不注册周期回调。 */
        protected final <T extends LivingEntity> RangeTargetSelector<T> addRangeEffect(Class<T> entityType, double range, @Nullable BiPredicate<LivingEntity, Player> ownerFilter) {
            return new RangeTargetSelector<>(entityType, range, ownerFilter);
        }

        /** 注册范围效果：每 20 tick 对玩家周围 range×2 立方体内的每只指定类型实体回调一次。 */
        protected final <T extends LivingEntity> void addRangeEffect(Class<T> entityType, double range, RangeEffect<T> effect, @Nullable BiPredicate<LivingEntity, Player> ownerFilter) {
            this.rangeEffects.add(new RangeBinding<>(this.addRangeEffect(entityType, range, ownerFilter), effect));
        }

        protected final <T extends LivingEntity> void addRangeEffect(Class<T> entityType, double range, RangeEffect<T> effect) {
            this.addRangeEffect(entityType, range, effect, null);
        }

        protected final <T extends LivingEntity> void addRangeEffect(Class<T> entityType, RangeEffect<T> effect, BiPredicate<LivingEntity, Player> ownerFilter) {
            this.addRangeEffect(entityType, MONSTER_RANGE, effect, ownerFilter);
        }

        protected final <T extends LivingEntity> void addRangeEffect(Class<T> entityType, RangeEffect<T> effect) {
            this.addRangeEffect(entityType, MONSTER_RANGE, effect);
        }

        public final List<RangeBinding<?>> getRangeEffects() {
            return List.copyOf(this.rangeEffects);
        }

        @FunctionalInterface
        public interface DamageEffect<T extends LivingEntity> {
            void apply(LivingDamageEvent event, Player player, T target, int layer);
        }

        public record DamageBinding<T extends LivingEntity>(Class<T> entityType, double range, DamageEffect<T> effect, @Nullable BiPredicate<LivingEntity, Player> ownerFilter) {
            public void apply(LivingDamageEvent event, Player player, LivingEntity target, int layer) {
                if (this.entityType.isInstance(target)) {
                    boolean inRange = this.range == Double.POSITIVE_INFINITY;
                    if (!inRange) {
                        double dx = target.getX() - player.getX();
                        double dy = target.getY() - player.getY();
                        double dz = target.getZ() - player.getZ();
                        inRange = dx >= -this.range && dx <= this.range
                                && dy >= -this.range && dy <= this.range
                                && dz >= -this.range && dz <= this.range;
                    }
                    if (inRange && (this.ownerFilter == null || this.ownerFilter.test(target, player))) {
                        this.effect.apply(event, player, this.entityType.cast(target), layer);
                    }
                }
            }
        }

        private final List<DamageBinding<?>> damageEffects = new ArrayList<>();

        /** 伤害效果仅筛选本次事件目标；显式范围按三轴坐标差含边界比较，省略范围时不限制距离。 */
        protected final <T extends LivingEntity> void addDamageEffect(Class<T> entityType, double range, DamageEffect<T> effect, @Nullable BiPredicate<LivingEntity, Player> ownerFilter) {
            this.damageEffects.add(new DamageBinding<>(entityType, range, effect, ownerFilter));
        }

        protected final <T extends LivingEntity> void addDamageEffect(Class<T> entityType, double range, DamageEffect<T> effect) {
            this.addDamageEffect(entityType, range, effect, null);
        }

        protected final <T extends LivingEntity> void addDamageEffect(Class<T> entityType, DamageEffect<T> effect, BiPredicate<LivingEntity, Player> ownerFilter) {
            this.addDamageEffect(entityType, Double.POSITIVE_INFINITY, effect, ownerFilter);
        }

        protected final <T extends LivingEntity> void addDamageEffect(Class<T> entityType, DamageEffect<T> effect) {
            this.addDamageEffect(entityType, Double.POSITIVE_INFINITY, effect);
        }

        /** 范围属性修饰符绑定：修饰符 ID 按收藏品 + 属性 + 后缀派生，金额不随层数变化；ownerFilter 非空时仅对判定通过的实体生效。 */
        public record RangeAttributeBonus(Class<? extends LivingEntity> entityType, double range, Attribute attribute, double amount, AttributeModifier.Operation operation, @Nullable BiPredicate<LivingEntity, Player> ownerFilter, String idSuffix) {
            public RangeAttributeBonus(Class<? extends LivingEntity> entityType, double range, Attribute attribute, double amount, AttributeModifier.Operation operation, @Nullable BiPredicate<LivingEntity, Player> ownerFilter) {
                this(entityType, range, attribute, amount, operation, ownerFilter, "");
            }

            public RangeAttributeBonus(Class<? extends LivingEntity> entityType, double range, Attribute attribute, double amount, AttributeModifier.Operation operation) {
                this(entityType, range, attribute, amount, operation, null, "");
            }
        }

        /** 归属过滤：仅命中 OwnableEntity 且主人为持有者本人的实体；原版 getOwner 只解析玩家 UUID，驯服者若非玩家会返回 null。 */
        public static final BiPredicate<LivingEntity, Player> OWNED_BY_PLAYER = (entity, player) -> entity instanceof OwnableEntity ownable && ownable.getOwner() == player;

        /** 归属过滤：玩家创建的铁傀儡；原版傀儡不实现 OwnableEntity 且无主人概念，需与随从判定分开单列。 */
        public static final BiPredicate<LivingEntity, Player> PLAYER_CREATED = (entity, player) -> entity instanceof IronGolem golem && golem.isPlayerCreated();

        /** 归属过滤：召唤物 = 玩家的宠物（含傀儡类 OwnableEntity）与玩家创建的铁傀儡。 */
        public static final BiPredicate<LivingEntity, Player> SUMMON_OF_PLAYER = (entity, player) ->
                OWNED_BY_PLAYER.test(entity, player) || PLAYER_CREATED.test(entity, player);

        /** 归属过滤：友方单位 = 干员（玩家）、召唤物，或记分板队伍 isAlliedTo 命中的同阵营实体。 */
        public static final BiPredicate<LivingEntity, Player> ALLIED_WITH_PLAYER = (entity, player) ->
                entity instanceof Player || entity.isAlliedTo(player) || SUMMON_OF_PLAYER.test(entity, player);

        /** 归属过滤：敌方实体 = 原版 Enemy 敌对类型或正在锁定玩家，且非友方单位。 */
        public static final BiPredicate<LivingEntity, Player> ENEMY_OF_PLAYER = (entity, player) ->
                (entity instanceof Enemy || (entity instanceof Mob mob && mob.getTarget() == player))
                        && !ALLIED_WITH_PLAYER.test(entity, player);

        private final List<RangeAttributeBonus> rangeAttributeBonuses = new ArrayList<>();

        /** 注册范围属性修饰符：由 CollectibleAttributes 每 20 tick 对账增删，实体离开范围、收藏品失效或玩家登出后自动移除。 */
        protected final <T extends LivingEntity> void addRangeAttributeModifier(Class<T> entityType, double range, Attribute attribute, double amount, AttributeModifier.Operation operation) {
            this.rangeAttributeBonuses.add(new RangeAttributeBonus(entityType, range, attribute, amount, operation));
        }

        /** 注册范围属性修饰符（显式范围 + 归属过滤）：范围偏离 MONSTER_RANGE 默认值时使用。 */
        protected final <T extends LivingEntity> void addRangeAttributeModifier(Class<T> entityType, double range, Attribute attribute, double amount, AttributeModifier.Operation operation, @Nullable BiPredicate<LivingEntity, Player> ownerFilter) {
            this.rangeAttributeBonuses.add(new RangeAttributeBonus(entityType, range, attribute, amount, operation, ownerFilter));
        }

        /** 注册范围属性修饰符（带归属过滤，默认 MONSTER_RANGE）：仅对 ownerFilter 判定通过的实体生效。 */
        protected final <T extends LivingEntity> void addRangeAttributeModifier(Class<T> entityType, Attribute attribute, double amount, AttributeModifier.Operation operation, BiPredicate<LivingEntity, Player> ownerFilter) {
            this.rangeAttributeBonuses.add(new RangeAttributeBonus(entityType, MONSTER_RANGE, attribute, amount, operation, ownerFilter));
        }

        /** 注册范围属性修饰符（带归属过滤与 ID 后缀）：同一收藏品对同一属性声明多条 bonus 时用后缀区分修饰符，避免互相覆盖。 */
        protected final <T extends LivingEntity> void addRangeAttributeModifier(Class<T> entityType, Attribute attribute, double amount, AttributeModifier.Operation operation, BiPredicate<LivingEntity, Player> ownerFilter, String idSuffix) {
            this.rangeAttributeBonuses.add(new RangeAttributeBonus(entityType, MONSTER_RANGE, attribute, amount, operation, ownerFilter, idSuffix));
        }

        protected final <T extends LivingEntity> void addRangeAttributeModifier(Class<T> entityType, Attribute attribute, double amount, AttributeModifier.Operation operation) {
            this.addRangeAttributeModifier(entityType, MONSTER_RANGE, attribute, amount, operation);
        }

        public final List<RangeAttributeBonus> getRangeAttributeBonuses() {
            return List.copyOf(this.rangeAttributeBonuses);
        }

        /** LivingHurtEvent 阶段回调（LOWEST 优先级）；伤害量可能已被其他处理器调整，被取消的事件不会分发到此，需要时由实现自行判定。 */
        public void onAttackHit(LivingHurtEvent event, Player player, LivingEntity target, int layer) {
        }

        /** 持有者近战造成伤害（LivingDamageEvent 阶段）。 */
        public void onDealMeleeDamage(LivingDamageEvent event, Player player, LivingEntity target, int layer) {
        }

        /**
         * 持有者作为伤害来源对生物造成伤害（LivingDamageEvent 阶段），近战、投射物与法术来源都会触发。
         * 按注册顺序筛选目标类型、范围与归属，伤害类型由回调判定；此时护甲与魔抗结算已结束，setAmount 改的是最终伤害。
         */
        public final void onDealDamage(LivingDamageEvent event, Player player, LivingEntity target, int layer) {
            for (DamageBinding<?> binding : this.damageEffects) {
                binding.apply(event, player, target, layer);
            }
        }

        /** 持有者承受伤害（LivingDamageEvent 阶段），可通过 event 调整最终伤害。 */
        public void onMobHurt(LivingDamageEvent event, Player player, int layer) {
        }

        /** 持有者受到元素损伤（ElementEvent.PostHurt 阶段）；仅损伤结算成功时分发，爆发伤害走 onMobHurt。 */
        public void onElementalHurt(ElementEvent.PostHurt event, Player player, int layer) {
        }

        /** 目标受到元素损伤（ElementEvent.Hurt 阶段）；损伤来源不一定是持有者，目标是否为敌方由实现判定。 */
        public void onElementalDamage(ElementEvent.Hurt event, Player player, LivingEntity target, int layer) {
        }

        /** 持有者失去目标生命或护盾（LifePointConsumeEvent.Post 阶段）；type 为扣除的资源类型，amount 为扣除量，事件只读。 */
        public void onLifePointLoss(LifePointConsumeEvent event, Player player, int layer) {
        }

        /** 持有者接受治疗或生命回复（LivingHealEvent 阶段）；药水治疗与饱食自然回复都走 LivingEntity.heal，setAmount 可调整治疗量。 */
        public void onOwnerHeal(LivingHealEvent event, Player player, int layer) {
        }

        /** 持有者即将被应用药水效果（MobEffectEvent.Applicable 阶段）；result 置为 DENY 即在入口拒绝效果，效果不进入 activeEffects，与凋灵骷髅免疫凋零同语义。 */
        public void onOwnerEffectApplicable(MobEffectEvent.Applicable event, Player player, int layer) {
        }

        public void onPlayerKill(LivingDeathEvent event, Player player, Entity victim, int layer) {
        }

        public void onCriticalHit(CriticalHitEvent event, Player player, int layer) {
        }

        public void onUseItemEnd(LivingEntityUseItemEvent event, Player player, int layer) {
        }

        public void onExperienceDrop(LivingExperienceDropEvent event, Player player, int layer) {
        }

    }

    /**
     * 次数盾接口
     */
    private interface Shield {
        int getRemainingLayers(Player player);
        boolean use(Player player);
        boolean refreshLayers(Player player);
    }

    /**
     * 护盾收藏品：实现 {@link Shield}，用以管理来自该收藏品的护盾。
     * <p>
     * 其他效果直接继承{@code CustomCollectibleItem}。
     */
    public abstract static class CustomShieldCollectibleItem extends CustomCollectibleItem implements Shield {

        public CustomShieldCollectibleItem(Properties properties, int useTicks, boolean canAlwaysUse, CollectibleTiers tier, Levels levels, CollectibleActivation activation, int initialShieldLayers) {
            super(properties, useTicks, canAlwaysUse, tier, levels, activation);
            INITIAL_SHIELD_LAYERS = initialShieldLayers;
        }

        /** 通用附属数据键 */
        public static final String SHIELD_LAYERS = "shield_layers";

        /** 初始护盾层数 */
        @Unsigned
        protected final int INITIAL_SHIELD_LAYERS;

        /** 获取{@code Collectibles}中的护盾层数 */
        @Override
        public int getRemainingLayers(Player player) {
            return Collectibles.getIntOrDefault(player, this, SHIELD_LAYERS, 0);
        }

        /** 消耗护盾层数，并同步 */
        @Override
        public boolean use(Player player) {
            Collectibles data = Collectibles.getData(player);
            if (!player.level().isClientSide && data != null) {
                int layers = data.getInt(this, SHIELD_LAYERS, 0);
                if (layers <= 0) {
                    return false;
                }
                data.putInt(this, SHIELD_LAYERS, layers - 1);
                BabelNetwork.syncCollectibles(player);
                return true;
            }
            return false;
        }

        //TODO 关联使用阻止
        /** 重置护盾层数，并同步 */
        @Override
        public boolean refreshLayers(Player player) {
            Collectibles data = Collectibles.getData(player);
            if (!player.level().isClientSide && data != null) {
                if (data.getInt(this, SHIELD_LAYERS, 0) == INITIAL_SHIELD_LAYERS) {
                    return false;
                }
                data.putInt(this,SHIELD_LAYERS, INITIAL_SHIELD_LAYERS);
                BabelNetwork.syncCollectibles(player);
                return true;
            }
            return false;
        }

    }

    /**
     * 屏障接口
     */
    private interface Barrier {
        double getConsumedBarrier(Player player);
        double getRemainingBarrier(Player player);
        double updateRemainingBarrier(Player player, double barrierNow);
        float use(Player player, float damage);
        boolean refreshBarrier(Player player);
    }

    /**
     * 屏障收藏品：实现 {@link Barrier}，用以管理来自该收藏品的屏障。
     * <p>
     * 其他效果直接继承{@code CustomCollectibleItem}。
     */
    public abstract static class CustomBarrierCollectibleItem extends CustomCollectibleItem implements Barrier {

        public CustomBarrierCollectibleItem(Properties properties, int useTicks, boolean canAlwaysUse, CollectibleTiers tier, Levels levels, CollectibleActivation activation) {
            super(properties, useTicks, canAlwaysUse, tier, levels, activation);
        }

        /** 通用附属数据键 */
        public static final String REMAINING_BARRIER = "barrier_remaining";
        public static final String CONSUMED_BARRIER = "consumed_barrier";

        /** 获取已消耗屏障量 */
        @Override
        public double getConsumedBarrier(Player player){
            return Collectibles.getDoubleOrDefault(player, this, CONSUMED_BARRIER, 0);
        }

        /** 获取剩余屏障量 */
        @Override
        public double getRemainingBarrier(Player player) {
            return Collectibles.getDoubleOrDefault(player, this, REMAINING_BARRIER, 0);
        }

        /** 更新剩余屏障量 */
        @Override
        public double updateRemainingBarrier(Player player, double RemainingBarrier) {
            Collectibles data = Collectibles.getData(player);
            if (!player.level().isClientSide && data != null){
                data.putDouble(this, REMAINING_BARRIER, RemainingBarrier);
                BabelNetwork.syncCollectibles(player);
            }
            return RemainingBarrier;
        }

        /** 消耗屏障量，并同步 */
        @Override
        public float use(Player player, float damage) {
            Collectibles data = Collectibles.getData(player);
            if (!player.level().isClientSide && data != null) {
                double remainingBarrier = data.getDouble(this, REMAINING_BARRIER, 0);
                double consumedBarrier = data.getDouble(this, CONSUMED_BARRIER, 0);
                if (remainingBarrier > 0 && remainingBarrier >= damage){
                    data.putDouble(this, REMAINING_BARRIER, remainingBarrier - damage);
                    data.putDouble(this, CONSUMED_BARRIER, consumedBarrier + damage);
                    BabelNetwork.syncCollectibles(player);
                    return 0;
                }else {
                    damage = (float) (damage - remainingBarrier);
                    data.putDouble(this, CONSUMED_BARRIER, consumedBarrier + remainingBarrier);
                    BabelNetwork.syncCollectibles(player);
                }
            }
            return damage;
        }

        //TODO 关联使用阻止
        /** 重置已消耗屏障量 */
        @Override
        public boolean refreshBarrier(Player player) {
            Collectibles data = Collectibles.getData(player);
            if (!player.level().isClientSide && data != null){
                double consumedBarrier = data.getDouble(this, CONSUMED_BARRIER, 0);
                if(consumedBarrier > 0){
                    data.putDouble(this, CONSUMED_BARRIER, 0);
                    BabelNetwork.syncCollectibles(player);
                    return true;
                }
            }
            return false;
        }
    }


    public record Levels(int minLevel, int maxLevel, int defaultLevel) {
    }
}