package com.susen36.babel.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.susen36.babel.client.PlayerControlLock;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    // 仅跳过玩家转向，仍让 MouseHandler 消费本帧鼠标位移。
    @WrapWithCondition(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
    private boolean allowMouseTurn(LocalPlayer player, double yaw, double pitch) {
        return !PlayerControlLock.isLocked(player);
    }
}