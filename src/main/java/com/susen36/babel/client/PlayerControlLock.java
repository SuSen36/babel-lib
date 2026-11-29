package com.susen36.babel.client;

import com.susen36.babel.BabelMod;
import com.susen36.babel.init.BabelMobEffects;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;

@Mod.EventBusSubscriber(modid = BabelMod.MODID, value = Dist.CLIENT)
public final class PlayerControlLock {
    private PlayerControlLock() {
    }

    public static boolean isLocked(@Nullable Player player) {
        return player != null && (player.hasEffect(BabelMobEffects.STUN.get())
                || player.hasEffect(BabelMobEffects.SLEEP.get()) || player.hasEffect(BabelMobEffects.FROZEN.get()));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onMovement(MovementInputUpdateEvent event) {
        if (isLocked(event.getEntity())) {
            Input input = event.getInput();
            input.forwardImpulse = 0.0F;
            input.leftImpulse = 0.0F;
            input.up = false;
            input.down = false;
            input.left = false;
            input.right = false;
            input.jumping = false;
            input.shiftKeyDown = false;
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        if (isLocked(Minecraft.getInstance().player)) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onHotbarScroll(InputEvent.MouseScrollingEvent event) {
        if (isLocked(Minecraft.getInstance().player)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.screen == null && isLocked(mc.player)) {
                for (KeyMapping slot : mc.options.keyHotbarSlots) {
                    discardClicks(slot);
                }
                discardClicks(mc.options.keySwapOffhand);
                discardClicks(mc.options.keyDrop);
                if (mc.gameMode != null && mc.gameMode.isDestroying()) {
                    mc.gameMode.stopDestroyBlock();
                }
            }
        }
    }

    private static void discardClicks(KeyMapping key) {
        boolean consumed;
        do {
            consumed = key.consumeClick();
        } while (consumed);
    }
}