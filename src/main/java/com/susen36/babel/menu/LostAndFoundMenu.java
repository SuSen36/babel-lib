package com.susen36.babel.menu;

import com.susen36.babel.init.BabelMenus;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

public final class LostAndFoundMenu extends AbstractContainerMenu {
    public LostAndFoundMenu(int containerId) {
        super(BabelMenus.LOST_AND_FOUND.get(), containerId);
    }

    @Override
    public boolean stillValid(Player player) {
        return player.isAlive() && !player.isSpectator();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }
}