package com.susen36.babel.client.collectible;

import com.susen36.babel.menu.LostAndFoundMenu;
import net.minecraft.client.gui.screens.inventory.MenuAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public final class LostAndFoundScreen extends CollectiblesScreen implements MenuAccess<LostAndFoundMenu> {
    private final LostAndFoundMenu menu;

    public LostAndFoundScreen(LostAndFoundMenu menu, Inventory inventory, Component title) {
        super(inventory.player, menu.containerId, title);
        this.menu = menu;
    }

    @Override
    public LostAndFoundMenu getMenu() {
        return this.menu;
    }
}