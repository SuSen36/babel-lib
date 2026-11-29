package com.susen36.babel.client.collectible;

import com.mojang.blaze3d.platform.InputConstants;
import com.susen36.babel.BabelMod;
import com.susen36.babel.client.gui.CannotScreen;
import com.susen36.babel.collectible.Collectibles;
import com.susen36.babel.menu.CannotMenu;
import com.susen36.babel.menu.LostAndFoundMenu;
import com.susen36.babel.network.BabelNetwork;
import com.susen36.babel.network.send.LostAndFoundTradeMessage;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlainTextButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class CollectiblesScreen extends Screen {
    private static final int PANEL_WIDTH = 312;
    private static final int PANEL_HEIGHT = 192;
    private static final int SLOT_ORIGIN_X = 4;
    private static final int SLOT_ORIGIN_Y = 4;
    private static final int SLOT_SIZE = 16;
    private static final int SLOT_STEP = 24;
    private static final int COLS_PER_PAGE = 13;
    private static final int ROWS_PER_PAGE = 8;
    private static final int PAGE_SIZE = COLS_PER_PAGE * ROWS_PER_PAGE;
    private static final int DRAG_THRESHOLD = 40;
    private static final ResourceLocation BACKGROUND = new ResourceLocation(BabelMod.MODID, "textures/gui/screen/relic_bg.png");
    private static final Component LOST_AND_FOUND_HINT = Component.translatable("gui.babel.collectibles.lost_and_found_hint");
    private static final Component USED_LABEL = Component.translatable("gui.babel.collectibles.used");

    private final List<ItemStack> entries = new ArrayList<>();
    private final int lostAndFoundContainerId;
    private boolean submitted;
    private int leftPos;
    private int topPos;
    private int currentPage;
    private int totalPages = 1;
    private @Nullable Button prevButton;
    private @Nullable Button nextButton;
    private int dragAccum;
    private int lastMouseX;

    public CollectiblesScreen(Player player) {
        this(player, -1);
    }

    public CollectiblesScreen(Player player, int lostAndFoundContainerId) {
        this(player, lostAndFoundContainerId, Component.translatable("gui.babel.collectibles.title"));
    }

    protected CollectiblesScreen(Player player, int lostAndFoundContainerId, Component title) {
        super(title);
        this.lostAndFoundContainerId = lostAndFoundContainerId;
        this.refreshEntries(player);
    }

    private boolean isLostAndFound() {
        return this.lostAndFoundContainerId >= 0;
    }

    @Override
    public boolean isPauseScreen() {
        return !this.isLostAndFound();
    }

    private void refreshEntries(Player player) {
        this.entries.clear();
        var used = Collectibles.getData(player);
        for (var entry : Collectibles.getRegistry().values()) {
            if (used != null && used.isUsed(entry.get())) {
                ItemStack stack = new ItemStack(entry.get());
                stack.setCount(Math.max(1, Collectibles.getLayerOrDefault(player, entry.get())));
                this.entries.add(stack);
            }
        }
        this.totalPages = Math.max(1, (this.entries.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        this.setPage(this.currentPage);
    }

    @Override
    public void tick() {
        if (this.isLostAndFound() && this.minecraft != null && this.minecraft.player != null) {
            this.refreshEntries(this.minecraft.player);
        }
    }

    @Override
    protected void init() {
        this.leftPos = (this.width - PANEL_WIDTH) / 2;
        this.topPos = (this.height - PANEL_HEIGHT) / 2 + 2;
        this.prevButton = new PlainTextButton(this.leftPos + 4, this.topPos + PANEL_HEIGHT + 6, 16, 16,
                Component.literal("◀"), e -> this.setPage(this.currentPage - 1), this.font);
        this.addRenderableWidget(this.prevButton);
        this.nextButton = new PlainTextButton(this.leftPos + 24, this.topPos + PANEL_HEIGHT + 6, 16, 16,
                Component.literal("▶"), e -> this.setPage(this.currentPage + 1), this.font);
        this.addRenderableWidget(this.nextButton);
        this.updatePageButtons();
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTicks) {
        super.render(guiGraphics, mouseX, mouseY, partialTicks);
        this.renderBackground(guiGraphics);
        guiGraphics.blit(BACKGROUND, this.leftPos, this.topPos, 0, 0, PANEL_WIDTH, PANEL_HEIGHT, PANEL_WIDTH, PANEL_HEIGHT);
        int pageStart = this.currentPage * PAGE_SIZE;
        int pageEnd = Math.min(this.entries.size(), pageStart + PAGE_SIZE);
        int hovered = -1;
        for (int i = pageStart; i < pageEnd; i++) {
            int within = i - pageStart;
            int bx = this.leftPos + SLOT_ORIGIN_X + within % COLS_PER_PAGE * SLOT_STEP;
            int by = this.topPos + SLOT_ORIGIN_Y + within / COLS_PER_PAGE * SLOT_STEP;
            ItemStack stack = this.entries.get(i);
            guiGraphics.renderItem(stack, bx, by);
            guiGraphics.renderItemDecorations(this.font, stack, bx, by);
            if (mouseX >= bx && mouseX < bx + SLOT_SIZE && mouseY >= by && mouseY < by + SLOT_SIZE) {
                hovered = i;
                guiGraphics.fill(bx, by, bx + SLOT_SIZE, by + SLOT_SIZE, 0x60FFFFFF);
            }
        }
        guiGraphics.drawString(this.font, this.title.copy().append(": ").append(String.valueOf(this.entries.size())), this.leftPos + 4, this.topPos - 12, -1, false);
        guiGraphics.drawString(this.font, (this.currentPage + 1) + "/" + this.totalPages, this.leftPos + PANEL_WIDTH - 30, this.topPos - 12, -1, false);
        if (this.isLostAndFound()) {
            guiGraphics.drawString(this.font, LOST_AND_FOUND_HINT, this.leftPos + 60, this.topPos - 12, -1, false);
        }
        if (hovered != -1) {
            ItemStack hoveredStack = this.entries.get(hovered);
            String descriptionId = hoveredStack.getItem().getDescriptionId();
            String name = Component.translatable(descriptionId).getString();
            Component desc = Component.translatable(descriptionId + ".description_0").withStyle(ChatFormatting.AQUA);
            List<Component> lines = new ArrayList<>();
            lines.add(Component.literal(name + ": ").append(desc));
            if (this.minecraft != null && this.minecraft.player != null
                    && Collectibles.isUsedUp(this.minecraft.player, hoveredStack.getItem())) {
                lines.add(USED_LABEL.copy().withStyle(ChatFormatting.RED));
            }
            guiGraphics.renderTooltip(this.font, lines, Optional.empty(), mouseX, mouseY);
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        boolean result;
        if (CollectibleKeyBindings.OPEN_COLLECTIBLES.isActiveAndMatches(InputConstants.getKey(keyCode, scanCode))) {
            this.onClose();
            result = true;
        } else if (keyCode == 263 && this.currentPage > 0) {
            this.setPage(this.currentPage - 1);
            result = true;
        } else if (keyCode == 262 && this.currentPage < this.totalPages - 1) {
            this.setPage(this.currentPage + 1);
            result = true;
        } else {
            result = super.keyPressed(keyCode, scanCode, modifiers);
        }
        return result;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (delta < 0 && this.currentPage < this.totalPages - 1) {
            this.setPage(this.currentPage + 1);
            return true;
        }
        if (delta > 0 && this.currentPage > 0) {
            this.setPage(this.currentPage - 1);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            this.dragAccum = 0;
            this.lastMouseX = (int) mouseX;
        }
        boolean result;
        if (!this.isLostAndFound() && CollectibleKeyBindings.OPEN_COLLECTIBLES.isActiveAndMatches(InputConstants.Type.MOUSE.getOrCreate(button))) {
            this.onClose();
            result = true;
        } else if (button == 0 && !this.submitted && this.isLostAndFound() && this.clickLostAndFoundSlot(mouseX, mouseY)) {
            result = true;
        } else {
            result = super.mouseClicked(mouseX, mouseY, button);
        }
        return result;
    }

    private boolean clickLostAndFoundSlot(double mouseX, double mouseY) {
        boolean clicked = false;
        int pageStart = this.currentPage * PAGE_SIZE;
        int pageEnd = Math.min(this.entries.size(), pageStart + PAGE_SIZE);
        for (int i = pageStart; i < pageEnd && !clicked; i++) {
            int within = i - pageStart;
            int bx = this.leftPos + SLOT_ORIGIN_X + within % COLS_PER_PAGE * SLOT_STEP;
            int by = this.topPos + SLOT_ORIGIN_Y + within / COLS_PER_PAGE * SLOT_STEP;
            if (mouseX >= bx && mouseX < bx + SLOT_SIZE && mouseY >= by && mouseY < by + SLOT_SIZE) {
                ResourceLocation collectible = BuiltInRegistries.ITEM.getKey(this.entries.get(i).getItem());
                BabelNetwork.CHANNEL.sendToServer(new LostAndFoundTradeMessage(this.lostAndFoundContainerId, collectible));
                this.submitted = true;
                this.onClose();
                clicked = true;
            }
        }
        return clicked;
    }

    @Override
    public void onClose() {
        if (this.lostAndFoundContainerId >= 0 && this.minecraft != null && this.minecraft.player != null
                && this.minecraft.player.containerMenu instanceof CannotMenu cannotMenu
                && cannotMenu.containerId == this.lostAndFoundContainerId) {
            if (cannotMenu.getTraderEntity() != null) {
                this.minecraft.setScreen(new CannotScreen(cannotMenu, this.minecraft.player.getInventory(), cannotMenu.getTraderEntity().getDisplayName()));
            } else {
                this.minecraft.player.closeContainer();
            }
        } else if (this.minecraft != null && this.minecraft.player != null && this.minecraft.player.containerMenu instanceof LostAndFoundMenu menu
                && menu.containerId == this.lostAndFoundContainerId) {
            // 提交后由服务端关闭；主动取消才发送原版关闭通知。
            if (!this.submitted) {
                this.minecraft.player.closeContainer();
            }
        } else {
            super.onClose();
        }
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button == 0) {
            this.dragAccum += (int) mouseX - this.lastMouseX;
            this.lastMouseX = (int) mouseX;
            if (this.dragAccum <= -DRAG_THRESHOLD && this.currentPage < this.totalPages - 1) {
                this.setPage(this.currentPage + 1);
                this.dragAccum = 0;
            } else if (this.dragAccum >= DRAG_THRESHOLD && this.currentPage > 0) {
                this.setPage(this.currentPage - 1);
                this.dragAccum = 0;
            }
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    private void setPage(int page) {
        this.currentPage = Mth.clamp(page, 0, this.totalPages - 1);
        this.updatePageButtons();
    }

    private void updatePageButtons() {
        if (this.prevButton != null) {
            this.prevButton.active = this.currentPage > 0;
        }
        if (this.nextButton != null) {
            this.nextButton.active = this.currentPage < this.totalPages - 1;
        }
    }
}