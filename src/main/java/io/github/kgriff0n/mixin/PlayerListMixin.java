package io.github.kgriff0n.mixin;

import com.mojang.serialization.JsonOps;
import io.github.kgriff0n.ServersLink;
import io.github.kgriff0n.api.FakePlayerApi;
import io.github.kgriff0n.api.ServersLinkApi;
import io.github.kgriff0n.packet.play.SystemChatPacket;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.PlayerList;
import net.minecraft.stats.ServerStatsCounter;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.LevelResource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.function.Function;

@Mixin(PlayerList.class)
public abstract class PlayerListMixin {

    @Shadow
    @Final
    private MinecraftServer server;

    @Unique
    private static final Map<ServerPlayer, ServerStatsCounter> serversLink$fakeStats =
            Collections.synchronizedMap(new IdentityHashMap<>());

    @Unique
    private static final Map<ServerPlayer, PlayerAdvancements> serversLink$fakeAdvancements =
            Collections.synchronizedMap(new IdentityHashMap<>());

    @Redirect(
            method = "placeNewPlayer",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"
            ),
            require = 1
    )
    private void serversLink$filterJoinBroadcast(
            PlayerList playerList,
            Component message,
            boolean overlay,
            Connection connection,
            ServerPlayer joiningPlayer,
            CommonListenerCookie cookie
    ) {
        UUID uuid = joiningPlayer.getUUID();

        boolean pending =
                ServersLinkApi.getPreventConnect().contains(uuid);

        boolean suppress =
                ServersLinkApi.getPreventConnect().remove(uuid);

        ServersLink.LOGGER.info(
                "[JoinLeaveDebug][{}] JOIN callsite player={} uuid={} "
                        + "pendingBefore={} result={}",
                ServersLinkApi.getServerName(),
                joiningPlayer.getName().getString(),
                uuid,
                pending,
                suppress ? "SUPPRESS" : "ALLOW"
        );

        if (!suppress) {
            playerList.broadcastSystemMessage(message, overlay);
        }
    }

    // Cancel saving if player is fake
    @Inject(
            method = "save",
            at = @At(
                    value = "HEAD"
            ),
            cancellable = true
    )
    private void conditionalSave(ServerPlayer player, CallbackInfo ci) {
        if (FakePlayerApi.isFake(server, player)) {
            ci.cancel();
        }
    }

    @Inject(method = "getPlayerStats", at = @At("HEAD"), cancellable = true)
    private void serversLink$getIsolatedFakeStats(
            Player player,
            CallbackInfoReturnable<ServerStatsCounter> cir
    ) {
        if (!(player instanceof ServerPlayer serverPlayer)
                || !FakePlayerApi.isFake(server, serverPlayer)) {
            return;
        }

        Path statsPath = server.getWorldPath(LevelResource.PLAYER_STATS_DIR)
                .resolve(serverPlayer.getUUID() + ".json");
        cir.setReturnValue(serversLink$fakeStats.computeIfAbsent(
                serverPlayer,
                ignored -> new ServerStatsCounter(server, statsPath) {
                    @Override
                    public void save() {}
                }
        ));
    }

    @Inject(method = "getPlayerAdvancements", at = @At("HEAD"), cancellable = true)
    private void serversLink$getIsolatedFakeAdvancements(
            ServerPlayer player,
            CallbackInfoReturnable<PlayerAdvancements> cir
    ) {
        if (!FakePlayerApi.isFake(server, player)) {
            return;
        }

        Path advancementsPath = server.getWorldPath(LevelResource.PLAYER_ADVANCEMENTS_DIR)
                .resolve(player.getUUID() + ".json");
        cir.setReturnValue(serversLink$fakeAdvancements.computeIfAbsent(
                player,
                ignored -> new PlayerAdvancements(
                        server.getFixerUpper(),
                        (PlayerList) (Object) this,
                        server.getAdvancements(),
                        advancementsPath,
                        player
                ) {
                    @Override
                    public void save() {}
                }
        ));
    }

    @Inject(method = "remove", at = @At("TAIL"))
    private void serversLink$discardFakePlayerCaches(
            ServerPlayer player,
            CallbackInfo ci
    ) {
        if (FakePlayerApi.isFake(server, player)) {
            serversLink$fakeStats.remove(player);
            serversLink$fakeAdvancements.remove(player);
        }
    }

    // Send system messages to other servers
    @Inject(
            method = "broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Ljava/util/function/Function;Z)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void broadcastSystemMessage(
            Component message,
            Function<ServerPlayer, Component> playerMessages,
            boolean overlay,
            CallbackInfo ci
    ) {
        String serialized = ComponentSerialization.CODEC
                .encodeStart(
                        RegistryOps.create(
                                JsonOps.INSTANCE,
                                ServersLink.SERVER.registryAccess()
                        ),
                        message
                )
                .getOrThrow()
                .toString();

        ServersLinkApi.send(new SystemChatPacket(serialized));
    }
}
