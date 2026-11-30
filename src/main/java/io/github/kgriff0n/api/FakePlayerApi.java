package io.github.kgriff0n.api;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import java.lang.reflect.Method;
import java.util.UUID;

public class FakePlayerApi {

    // Checks once if the mod is present on the server
    private static final boolean IS_LOADED = FabricLoader.getInstance().isModLoaded("fakeplayerapi");

    public static boolean spawnFake(MinecraftServer server, String username) {
        if (!IS_LOADED) return false;
        try {
            Class<?> apiClass = Class.forName("de.gamesluk.fakeplayerapi.api.FakePlayerAPI");
            Method method = apiClass.getMethod("spawnFakePlayer", MinecraftServer.class, String.class);
            return (boolean) method.invoke(null, server, username);
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    public static boolean deleteFake(MinecraftServer server, String username) {
        if (!IS_LOADED) return false;
        try {
            Class<?> apiClass = Class.forName("de.gamesluk.fakeplayerapi.api.FakePlayerAPI");
            Method method = apiClass.getMethod("deleteFakePlayer", MinecraftServer.class, String.class);
            return (boolean) method.invoke(null, server, username);
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    public static boolean isFake(MinecraftServer server, String username) {
        if (!IS_LOADED) return false;
        try {
            Class<?> apiClass = Class.forName("de.gamesluk.fakeplayerapi.api.FakePlayerAPI");
            Method method = apiClass.getMethod("isFake", MinecraftServer.class, String.class);
            return (boolean) method.invoke(null, server, username);
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    public static boolean isFake(MinecraftServer server, UUID uuid) {
        if (uuid == null) return false;
        ServerPlayer player = server == null ? null : server.getPlayerList().getPlayer(uuid);
        return isFake(server, player);
    }

    public static boolean isFake(MinecraftServer server, ServerPlayer player) {
        if (player == null) return false;
        if (isFakeImplementation(player)) {
            return true;
        }
        if (!IS_LOADED) return false;
        try {
            Class<?> apiClass = Class.forName("de.gamesluk.fakeplayerapi.api.FakePlayerAPI");
            Method method = apiClass.getMethod("isFake", ServerPlayer.class);
            return (boolean) method.invoke(null, player);
        } catch (Exception e) {
            try {
                Class<?> apiClass = Class.forName("de.gamesluk.fakeplayerapi.api.FakePlayerAPI");
                Method method = apiClass.getMethod("isFake", MinecraftServer.class, String.class);
                return (boolean) method.invoke(null, server, player.getName().getString());
            } catch (Exception ignored) {
                return false;
            }
        }
    }

    private static boolean isFakeImplementation(ServerPlayer player) {
        for (Class<?> type = player.getClass(); type != null; type = type.getSuperclass()) {
            if (type.getName().endsWith(".EntityPlayerMPFake")) return true;
        }
        return false;
    }

    public static boolean isAvailable() {
        return IS_LOADED;
    }
}