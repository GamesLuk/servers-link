package io.github.kgriff0n.mixin.accessor;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.Map;
import java.util.UUID;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.stats.ServerStatsCounter;

@Mixin(PlayerList.class)
public interface PlayerManagerAccessor {
    @Accessor
    Map<UUID, ServerStatsCounter> getStats();
    @Accessor
    Map<UUID, PlayerAdvancements> getAdvancements();

    @Invoker("save")
    void serversLink$savePlayer(ServerPlayer player);
}
