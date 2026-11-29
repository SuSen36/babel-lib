package com.susen36.babel.network.send;

import com.susen36.babel.collectible.LostAndFound;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

public record LostAndFoundTradeMessage(int containerId, ResourceLocation collectible) {
    public static final BiConsumer<LostAndFoundTradeMessage, FriendlyByteBuf> ENCODER =
            (message, buffer) -> {
                buffer.writeVarInt(message.containerId);
                buffer.writeResourceLocation(message.collectible);
            };

    public static final Function<FriendlyByteBuf, LostAndFoundTradeMessage> DECODER =
            buffer -> new LostAndFoundTradeMessage(buffer.readVarInt(), buffer.readResourceLocation());

    public static final BiConsumer<LostAndFoundTradeMessage, Supplier<NetworkEvent.Context>> HANDLER =
            (message, supplier) -> {
                NetworkEvent.Context context = supplier.get();
                ServerPlayer player = context.getSender();
                if (player != null) {
                    context.enqueueWork(() -> LostAndFound.handle(player, message.containerId, message.collectible));
                }
                context.setPacketHandled(true);
            };
}