package com.susen36.babel.collectible;

import com.susen36.babel.entity.CannotEntity;
import com.susen36.babel.event.BabelEventFactory;
import com.susen36.babel.menu.CannotMenu;
import com.susen36.babel.menu.LostAndFoundMenu;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.RegistryObject;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public final class LostAndFound {
    private LostAndFound() {
    }

    /** 在物品的服务端使用回调中调用；调用方无需创建菜单，每次打开只授权一次选择。 */
    public static void open(ServerPlayer player) {
        if (player.isAlive() && !player.isSpectator()) {
            player.openMenu(new SimpleMenuProvider((id, inventory, owner) -> new LostAndFoundMenu(id),
                    Component.translatable("gui.babel.collectibles.title")));
        }
    }

    public static void handle(ServerPlayer player, int containerId, ResourceLocation collectible) {
        AbstractContainerMenu menu = player.containerMenu;
        if (menu.containerId == containerId && player.isAlive() && !player.isSpectator() && menu.stillValid(player)) {
            if (menu instanceof LostAndFoundMenu) {
                // 在事件回调前关闭，一次打开只允许一次选择，回调新开的菜单不受影响。
                player.closeContainer();
                exchange(player, null, collectible);
            } else if (menu instanceof CannotMenu cannotMenu) {
                CannotEntity trader = cannotMenu.getTraderEntity();
                if (trader != null && trader.hasLostAndFound()) {
                    player.resetLastActionTime();
                    boolean exchanged = exchange(player, trader, collectible);
                    if (exchanged && player.containerMenu == menu) {
                        menu.broadcastChanges();
                    }
                }
            }
        }
    }

    private static boolean exchange(ServerPlayer player, @Nullable CannotEntity trader, ResourceLocation collectible) {
        boolean exchanged = false;
        Collectibles data = Collectibles.getData(player);
        RegistryObject<Item> selected = Collectibles.getRegistry().get(collectible);
        if (data != null && selected != null && data.isUsed(selected.get())) {
            Item lost = selected.get();
            List<Item> pool = new ArrayList<>();
            for (RegistryObject<Item> entry : Collectibles.getRegistry().values()) {
                Item candidate = entry.get();
                if (!data.isUsed(candidate) && candidate instanceof CollectibleItem item && item.getTier() != CollectibleTiers.CURSED) {
                    pool.add(candidate);
                }
            }
            if (!pool.isEmpty()) {
                Item gained = BabelEventFactory.beforeLostAndFound(player, trader, lost, pool.get(player.getRandom().nextInt(pool.size())));
                // Pre 和移除通知都可能使原能力失效，不能用新挂载的状态完成旧交易。
                if (gained instanceof CollectibleItem && Collectibles.getData(player) == data && data.isUsed(lost)) {
                    boolean removed = Collectibles.removeAndSync(player, lost);
                    if (removed && Collectibles.getData(player) == data) {
                        exchanged = Collectibles.activateAndSync(player, gained);
                    }
                    if (exchanged) {
                        if (trader != null) {
                            trader.setHasLostAndFound(false);
                        }
                        BabelEventFactory.afterLostAndFound(player, trader, lost, gained);
                    }
                }
            }
        }
        return exchanged;
    }
}