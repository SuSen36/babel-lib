# Babel 开发者指南

本文面向需要依赖 Babel 的模组作者，说明对外稳定接口、事件时机与扩展流程。示例基于 Forge 1.20.1 与 Java 17。

当前开发版本为 `1.2.89`。重构将分阶段推进到 `1.3.0`；[重构迁移指南](api-migration-1.3.0.md) 记录已落地的变化。从 `1.2.6` 升级时，使用旧签名的模组需重新编译。

## 目录

- [依赖引入](#依赖引入)
- [稳定性约定](#稳定性约定)
- [事件一览](#事件一览)
- [打开收藏品](#打开收藏品)
- [运行时读写收藏品](#运行时读写收藏品)
- [元素损伤](#元素损伤)
- [目标生命与护盾](#目标生命与护盾)
- [难度](#难度)
- [掉落接入](#掉落接入)
- [端侧与线程](#端侧与线程)
- [常见扩展场景](#常见扩展场景)
- [调试](#调试)
- [版本与兼容策略](#版本与兼容策略)
- [开发者 FAQ](#开发者-faq)
- [兼容说明](#兼容说明)

## 依赖引入

在包含此修复的 Babel 检出目录中先运行 `./gradlew runData`，再运行 `./gradlew publishToMavenLocal`（Windows 使用 `gradlew.bat`）。下游 Forge 模组保留自己的 `minecraft` 依赖，并添加：

```groovy
repositories { mavenLocal() }

dependencies {
    implementation fg.deobf("com.susen36.babel:babel-lib:1.2.89")
}
```

版本号应与所发布检出的 `gradle.properties` 中 `mod_version` 一致；旧提交生成的 POM 不会自动修复。不需要设置 `transitive = false`。

JitPack 使用单项目坐标。待包含此修复的提交在 JitPack 构建成功后，将下例中的 `<commit>` 替换为该提交的哈希（不是 Maven 本地版本号，不使用 `forge` 子模块）：

```groovy
repositories { maven { url = 'https://jitpack.io' } }

dependencies {
    implementation fg.deobf('com.github.SuSen36:babel-lib:<commit>')
}
```

## 稳定性约定

| 包 | 定位 | 升级兼容性 |
|---|---|---|
| `com.susen36.babel.api` | 对外事件、元素类型、结算结果、注册接口与实体扩展接口 | 稳定，可放心依赖 |
| `collectible` | 主动创建注册表、自定义物品及运行时操作 | 框架层，不属于事件 API |
| `elemental` | 元素损伤实现与 `EPManager` | 框架层，不属于事件 API |
| `capability` | EP / Health 两类 Capability | 稳定 |
| `difficulty` | 难度等级与倍率工具 | 稳定 |
| `client`、`mixin`、`datagen`、`init`、`network`、`event` | 内部实现 | 可能随版本变动 |

属性全部注册在 `babel` 命名空间下，通过 Forge 标准 `Attribute` 查询即可，无需直接访问内部类。

## 事件一览

| 事件 | 触发时机 | 可否取消 / 修改 |
|---|---|---|
| `ElementEvent.Hurt` | 元素损伤结算前 | 可取消；可改 `amount` |
| `ElementEvent.PostHurt` | 元素损伤结算后 | 只读 |
| `ElementEvent.Heal` | 元素损伤恢复前 | 可取消；可改 `amount` |
| `ElementEvent.Burst` | 损伤攒满爆条时 | 可改伤害倍率，不可取消 |
| `ResistDamageEvent.Defense` | 物理防御参与减伤 | 可改生效属性值 |
| `ResistDamageEvent.MagicResistance` | 法术抗性参与减伤 | 可改生效属性值 |
| `DodgeEvent` | 物理或法术闪避触发 | 只读 |
| `LifePointConsumeEvent.Pre` | 致命伤结算前 | 可取消以跳过保护、修改扣除方案、登记备用复活 |
| `LifePointConsumeEvent.Post` | Babel 完成本次死亡保护判定后 | 只读；报告实际扣除量或复活 / 未阻止结果 |
| `LivingAddEffectEvent` | 实体获得药水效果 | 可整体替换效果实例 |
| `CollectibleEvent.Used` / `.Removed` / `.LayerChanged` | 服务端激活 / 整条状态移除（含过期）/ 实际层数变化；读档与客户端同步不重放 | 只读 |
| `CollectibleDropEvent` | 实体死亡结算收藏品掉落 | 可改概率，设 0 阻止 |
| `OriginiumIngotDropEvent` | 结算源石锭掉落 | 可改倍率，设 0 阻止 |
| `LostAndFoundEvent.Pre` / `.Post` | 失与得兑换前 / 后（物品入口的 `getTrader()` 为 `null`） | `Pre` 可取消、可替换获得藏品 |

以上玩法事件均发布在 `MinecraftForge.EVENT_BUS`。收藏品声明是加载回调，不是玩法事件。

## 从物品打开失与得

物品在服务端确认允许兑换后，调用 `com.susen36.babel.collectible.LostAndFound.open(serverPlayer)`。由 Babel 通过原版开菜单流程建立独立兑换菜单；主项目无需创建菜单、传 `containerId` 或注册网络包。每次打开只授权该玩家选择一次；取消、重新打开或提交都会使旧资格失效。物品是否消耗、何时消耗由调用方决定。

`new CollectiblesScreen(player)` 仍是客户端只读图鉴。坎诺特宝石仍使用带 `containerId` 的重载，兑换成功后消耗商人本次的失与得机会。两种入口都按藏品注册名兑换，不受列表序号或原版按钮字节宽度限制。网络协议已更新，服务端和客户端须同时升级。

## 注册收藏品

在模组构造函数中调用一次 `CollectibleRegistration.register(MOD_ID, modBus, MyCollectibles::declare)`，传入**自己的 mod 总线**。在 `declare(CollectibleRegistrar registrar)` 中声明本模组的全部藏品；相同路径可以出现在不同命名空间，同一命名空间不要重复安装。

构造阶段只安装监听器。所有模组构造完成后，Forge 在 `NewRegistryEvent` 阶段执行回调；这时可以保存 `RegistryObject<Item>`，不能取物品实例。在后续物品 `RegisterEvent` 中 Forge 才运行工厂。请在物品注册完成后读取句柄和运行时目录；若尚无声明或已声明的物品还未就绪，目录查询会报错，可以在注册完成后重试。

[完整示例及旧签名迁移](api-migration-1.3.0.md#示例二只用-api-注册自己命名空间的收藏品)。

## 运行时读写收藏品

`Collectibles` 是玩家级 Capability，服务端权威：写入必须走 `Collectibles` 的静态方法，内部会同步客户端。

```java
Item relic = MyCollectibles.SAMPLE_RELIC.get();

boolean used = Collectibles.isUsed(player, relic);
int layer = Collectibles.getLayerData(player).getLayer(relic);

Collectibles.addLayerAndSync(player, relic, 1);   // 改层数并同步
Collectibles.activateAndSync(player, relic);     // 直接激活（指令等场景）
Collectibles.removeAndSync(player, relic);       // 移除并同步

long endTick = Collectibles.getCooldownData(player).getCooldownEndTick(relic);
```

注意：

- 以上方法只能由服务端调用，客户端直接修改不会生效。
- 玩家处于旁观者模式时 `Collectibles.isEffectSuppressed` 返回 true，藏品效果全部停效。
- 服务端配置 `ban_advanced_collectibles` 为 true 时，`ADVANCED` 级藏品无法激活。

## 元素损伤

`EPManager` 是对外唯一入口，内部已处理空实体与 `empty` 类型短路。

| 方法 | 说明 |
|---|---|
| `hurtElemental(target, type, amount)` | 施加损伤 |
| `hurtElemental(target, type, attacker, amount)` | 带攻击者，触发带来源的结算与事件 |
| `healElemental(target, type, amount)` | 恢复损伤 |
| `healToFull(target, type)` | 恢复至上限 |
| `getValue` / `getMaxValue` | 当前值与上限 |
| `getRemainProgress` | 距离爆条的剩余进度（0–1） |
| `underBurst` / `isUnderBreak` | 是否处于爆条 / 破条状态 |
| `isImmune` / `setImmune` / `setAllImmune` / `setPermanentImmunity` | 免疫控制 |

事件、实体扩展和 `EPManager` 的按类型操作都可直接使用 `api.elemental.ElementType`，包括 `event.getType()`。`EPManager.getValue(entity, type)` 和 `EPCapability.getValue(type)` 对此类型均返回 `OptionalInt`：`EMPTY`、未挂载能力或找不到对应状态时无值；已挂载状态的剩余值为 0 时返回 `OptionalInt.of(0)`。旧 `EPType` 重载保留，旧查询仍分别回退到 `0` 和 `-1`。

### 自定义攻击与防御

- 实现 `ElementalAttacker`（攻击实体或其任意装备栏物品）：提供损伤类型、累积速率与单次损伤值，多来源会累加。`getElementalInjuryDamage(Entity directEntity)` 在箭击时收到箭矢，近战时收到攻击者；无参实现仍由默认方法调用。装备和效果仍从攻击者读取。
- 实现 `ElementalDefender`（受击实体）：提供受击时的损伤类型与基础 / 总倍率，未实现时按神经损伤与 1.0 倍率处理。
- 实现 `ElementalAttackModifier` / `ElementalDefenseModifier`（通常由 `MobEffect` 实现）：在结算时修改倍率，防御侧仅在效果类型与受击方损伤类型一致时生效。

### 典型用法

```java
EPManager.hurtElemental(target, ElementType.BURN, attacker, 10);
OptionalInt remaining = EPManager.getValue(target, ElementType.NERVOUS); // 有值且为 0 ≠ 无状态
```

## 目标生命与护盾

```java
HealthCapability health = BabelCapability.getHealth(entity);   // 可能为 null
if (health != null) {
    double lives = health.getLives();
    double maxLives = health.getMaxLives();
    double shield = health.getShield();

    health.setShield(shield + 50);
    health.setLives(lives - 1);
    health.sync();   // 修改后同步客户端
}
```

`BabelCapability.getEP(living)` 返回 `EPCapability`，同样可能为 null。两者都由 Capability 系统自动挂到 `LivingEntity` 上并持久化，无需自行注册。

默认先扣护盾，再扣目标生命（保留最后 1 点）；无法扣除时，执行已登记的备用复活，否则让死亡继续。`Post` 的结果依次可能是 `SHIELD`、`LIVES`、`REVIVED` 或 `FAIL`；不要取消 `Post`。参见[致命伤事件迁移示例](api-migration-1.3.0.md#致命伤保护与复活)。

## 难度

```java
NDifficultyLevel level = NDifficulty.difficultyLevel(world);   // 0 表示未启用
int scaled = NDifficulty.multiplier(world, 10, new float[]{1.0F, 1.2F, 1.5F, 2.0F});
```

- 数据源为游戏规则 `difficultyLevel`，取值 `0` 关闭、`1–18` 生效。
- 档位枚举 `NDifficultyTier` 划分：`EASY` 0–2、`NORMAL` 3–5、`HARD` 6–8、`EXPERT` 9–11、`PERILOUS` 12–18。
- `NDifficulty.acceptSynced` / `clearSynced` 由网络层使用，第三方无需调用。

## 掉落接入

从 1.2.16 起，Babel 通过 Forge 全局战利品修改器加载掉落。高优先级数据包可覆盖 `data/babel/loot_modifiers/collectibles_in_chests.json` 或 `originium_ingot_from_entities.json`，保留原 `type` 并设置 `conditions`。这两个历史 ID 分别代表收藏品和源石锭，**两者都处理箱子和实体表**。仅限制 Babel 的一个修改器时请覆盖对应 JSON，不要用 `replace: true` 替换 Forge 全局清单，以免移除其他模组的条目。

- 收藏品掉落：监听 `CollectibleDropEvent`，`isGuaranteed()` 为 true 表示 boss 必掉且固定取高级藏品；`setChance(0)` 阻止掉落。
- 源石锭掉落：监听 `OriginiumIngotDropEvent`，倍率作用于基础数量 1，小数部分按概率进位（1.5 表示必掉 1 个且有 50% 再掉 1 个）。

## 端侧与线程

- 所有状态修改都在服务端完成，客户端只读取 Capability 用于渲染；不要在客户端调用 `*AndSync` 或写入 NBT。
- `BabelCapability.getEP` / `getHealth`、`Collectibles.getData` 都可能返回 null，访问前必须判空。
- Forge 事件默认在两侧都会触发，需要区分时检查 `event.getEntity().level().isClientSide`。
- 异步线程回调中操作实体必须切回服务端主线程（`server.execute(...)`），不要直接调用 `hurtElemental` 等方法。

## 常见扩展场景

| 场景 | 推荐做法 |
|---|---|
| 给实体加防御 / 法抗 | 通过 `AttributeModifier` 挂到 `babel:defense`、`babel:magic_resistance`，不要直接 `setBaseValue` 覆盖其他模组 |
| 自定义减伤或闪避 | 监听 `ResistDamageEvent`、`DodgeEvent`，在事件内修改生效值或处理闪避表现 |
| 自定义元素损伤来源 | 让物品或实体实现 `ElementalAttacker`，或调用 `hurtElemental` 时显式传入 `HurtType` |
| 药水增强 / 削弱损伤 | 让 `MobEffect` 实现 `ElementalAttackModifier` 或 `ElementalDefenseModifier`，效果类型需与损伤类型一致 |
| 发放收藏品 | 服务端调用 `Collectibles.activateAndSync` 或 `addLayerAndSync`，避免自行构造同步包 |
| 新增藏品获取途径 | 监听 `CollectibleDropEvent` 调整概率，或在自己的战利品表中直接写入藏品物品 |

## 调试

- 使用自带指令验证数值：`/ep`、`/lifepoint`、`/collectible`，可排除 HUD 与效果之间的干扰。
- 收藏品无效果时依次检查：玩家是否为旁观者、`ban_advanced_collectibles` 是否开启、藏品层数是否为 0、逻辑是否只在服务端执行。
- 服务端正常但客户端不显示时，先确认客户端已安装本模组，再检查是否遗漏 `sync()` 调用。
- 开发环境建议开启 debug 日志并订阅相关事件打印来源，正式发布前移除。

## 版本与兼容策略

- 重构期间请用 `fg.deobf` 固定依赖到已验证的构建。例如，针对 `1.2.81` 验证后，下游可在 `mods.toml` 中用 `[1.2.81]` 精确匹配。
- `1.3.0` 是重构目标，不是当前版本。后续升级逐版核对迁移指南，不预先声明兼容尚未验证的版本。
- MixinExtras 由 jarJar 内嵌提供，依赖方不要重复打包，否则会出现重复类。
- 升级前先对照本指南的事件表检查是否有新增的取消语义或参数变化。

## 开发者 FAQ

**`getHealth` / `getEP` 返回 null？**

Capability 由实体加入世界时附加，刚创建尚未入世界、或实体已移除时可能为空，先判空再使用。

**收藏品效果只在单人正常，服务器失效？**

检查逻辑是否在客户端执行。服务端没装本模组时，`Collectibles` 数据根本不存在。

**数值改了但客户端显示没变？**

`HealthCapability`、`EPCapability` 的修改需要调用 `sync()`，收藏品需要走 `*AndSync` 静态方法。

**能不能直接改 `EPCapability` 内部状态？**

不推荐。绕过 `EPManager` 会跳过事件、倍率与同步逻辑，行为与原版不一致。

## 缚地与空地选敌

缚地只有一个效果 ID：`babel:ground_bound`。英文 `Grounded` 为模组暂译。天生飞行自动识别 `FlyingMob`、`FlyingAnimal` 和注册了 `FLYING_SPEED` 属性的 `Mob`。实体类型标签 `#babel:airborne_units` 可补充其他飞行单位，默认包含蝙蝠、烈焰人、恼鬼和末影龙；无需地面标签。玩家正在用鞘翅滑翔时也可被缚地：施加成功即停止滑翔，效果期间不能重新展开鞘翅。仅穿戴鞘翅、跳跃或普通坠落不算滑翔；普通地面单位仍可在原版浮空时被缚地。

有碰撞的飞行单位依靠重力下落，保留方块碰撞；无碰撞单位保留穿透，降到首次施加位置下方 5 格处（不低于世界最低建造高度）。刷新时长或等级不会重置起点。缚地不改写原版 `NoGravity`，也不封锁攻击。

本模组按每级重量对应 0.2 有效击退抗性换算。施加时抗性 **> 0.6**，有限时长减半。缚地检查目标已有的药水效果：目标持有 `#babel:status_resistance` 中的效果，时长再减半；持有 `#babel:status_immunity` 中的效果则拒绝施加。两个药水效果标签由数据生成器生成，默认留空，供整合包追加；不把原版抗性提升或 Babel 元素抵抗当作状态抵抗。有限时长至少保留 1 tick，无限时长不参与折算。

## 兼容说明

- 元素损伤、目标生命、护盾均为服务端结算，客户端只负责渲染，多人服务器下需客户端与服务端同时安装本模组。
- 本模组通过 jarJar 内嵌 MixinExtras，作为依赖引入时不会把你的 MixinExtras 打包进本体。
配置扩展请区分本机 HUD 的 CLIENT 与游戏数值的 COMMON；不要缓存从 `BabelConfig` 读到的值。配置迁移与 Mixin 降级范围见[迁移指南](api-migration-1.3.0.md)。