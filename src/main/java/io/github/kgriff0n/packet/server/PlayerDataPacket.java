package io.github.kgriff0n.packet.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.kgriff0n.ServersLink;
import io.github.kgriff0n.api.FakePlayerApi;
import io.github.kgriff0n.api.ServersLinkApi;
import io.github.kgriff0n.mixin.accessor.PlayerManagerAccessor;
import io.github.kgriff0n.packet.Packet;
import io.github.kgriff0n.server.Settings;
import io.github.kgriff0n.util.PlayerData;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;

import static io.github.kgriff0n.ServersLink.SERVER;

public class PlayerDataPacket implements Packet {

    private final UUID uuid;

    private final byte[] data;
    private final byte[] advancements;
    private final byte[] stats;

    private final UUID shutdownSyncId;
    private final String snapshotServer;

    public PlayerDataPacket(UUID uuid) throws IOException {
        this(uuid, null, null);
    }

    public PlayerDataPacket(
            UUID uuid,
            UUID shutdownSyncId,
            String snapshotServer
    ) throws IOException {
        this.uuid = uuid;
        this.shutdownSyncId = shutdownSyncId;
        this.snapshotServer = snapshotServer;

        this.data = readIfExists(PlayerData.getDataPath(uuid));
        this.advancements = readIfExists(
                PlayerData.getAdvancementsPath(uuid)
        );
        this.stats = readIfExists(
                PlayerData.getStatsPath(uuid)
        );

        if (data == null) {
            throw new IOException(
                    "Player data file is missing after saving player " + uuid
            );
        }
    }

    private byte[] readIfExists(Path path) throws IOException {
        if (!Files.exists(path)) {
            return null;
        }
        return Files.readAllBytes(path);
    }

    private boolean writeIfPresent(
            Path path,
            byte[] bytes,
            String label
    ) {
        if (bytes == null) {
            return true;
        }

        Path temp = null;

        try {
            Files.createDirectories(path.getParent());

            temp = Files.createTempFile(
                    path.getParent(),
                    path.getFileName().toString(),
                    ".servers-link.tmp"
            );

            Files.write(temp, bytes);

            try {
                Files.move(
                        temp,
                        path,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING
                );
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(
                        temp,
                        path,
                        StandardCopyOption.REPLACE_EXISTING
                );
            }

            return true;

        } catch (IOException e) {
            ServersLink.LOGGER.error(
                    "[PlayerDataSync] Failed to write {} file "
                            + "for player {} at {}",
                    label,
                    uuid,
                    path,
                    e
            );
            return false;

        } finally {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException e) {
                    ServersLink.LOGGER.warn(
                            "[PlayerDataSync] Could not remove temporary file {} "
                                    + "for player {}",
                            temp,
                            uuid,
                            e
                    );
                }
            }
        }
    }

    private boolean mergeProgressFile(
            Path path,
            byte[] incomingBytes,
            String label,
            boolean maximizeNumbers
    ) {
        if (incomingBytes == null) {
            return true;
        }

        try {
            JsonElement incoming = JsonParser.parseString(
                    new String(incomingBytes, StandardCharsets.UTF_8)
            );
            if (!incoming.isJsonObject()) {
                throw new IOException(label + " snapshot is not a JSON object");
            }

            JsonObject current = new JsonObject();
            if (Files.exists(path)) {
                JsonElement existing = JsonParser.parseString(
                        Files.readString(path, StandardCharsets.UTF_8)
                );
                if (!existing.isJsonObject()) {
                    throw new IOException(label + " file on disk is not a JSON object");
                }
                current = existing.getAsJsonObject();
            }

            JsonElement merged = mergeJson(
                    current,
                    incoming,
                    maximizeNumbers,
                    false,
                    false
            );
            return writeIfPresent(
                    path,
                    merged.toString().getBytes(StandardCharsets.UTF_8),
                    label
            );
        } catch (IOException | RuntimeException e) {
            ServersLink.LOGGER.error(
                    "[PlayerDataSync] Refusing invalid {} snapshot for player {}",
                    label,
                    uuid,
                    e
            );
            return false;
        }
    }

    private static JsonElement mergeJson(
            JsonElement current,
            JsonElement incoming,
            boolean maximizeNumbers,
            boolean dataVersion,
            boolean resettableStat
    ) {
        if (current.isJsonObject() && incoming.isJsonObject()) {
            JsonObject merged = current.getAsJsonObject().deepCopy();
            for (var entry : incoming.getAsJsonObject().entrySet()) {
                String key = entry.getKey();
                JsonElement value = entry.getValue();
                if (!merged.has(key) || merged.get(key).isJsonNull()) {
                    merged.add(key, value.deepCopy());
                } else {
                    merged.add(
                            key,
                            mergeJson(
                                    merged.get(key),
                                    value,
                                    maximizeNumbers,
                                    dataVersion || key.equals("DataVersion"),
                                    resettableStat
                                            || key.equals("minecraft:time_since_death")
                                            || key.equals("minecraft:time_since_rest")
                                            || key.equals("minecraft:time_since_slept")
                            )
                    );
                }
            }
            return merged;
        }

        if (current.isJsonArray() && incoming.isJsonArray()) {
            JsonArray merged = current.getAsJsonArray().deepCopy();
            for (JsonElement value : incoming.getAsJsonArray()) {
                if (!merged.contains(value)) {
                    merged.add(value.deepCopy());
                }
            }
            return merged;
        }

        if (current.isJsonPrimitive() && incoming.isJsonPrimitive()) {
            if (resettableStat
                    && current.getAsJsonPrimitive().isNumber()
                    && incoming.getAsJsonPrimitive().isNumber()) {
                return incoming.deepCopy();
            }

            if (current.getAsJsonPrimitive().isNumber()
                    && incoming.getAsJsonPrimitive().isNumber()
                    && (maximizeNumbers || dataVersion)
                    && !resettableStat) {
                BigDecimal oldValue = current.getAsBigDecimal();
                BigDecimal newValue = incoming.getAsBigDecimal();
                return (newValue.compareTo(oldValue) > 0 ? incoming : current).deepCopy();
            }

            if (current.getAsJsonPrimitive().isBoolean()
                    && incoming.getAsJsonPrimitive().isBoolean()) {
                return new com.google.gson.JsonPrimitive(
                        current.getAsBoolean() || incoming.getAsBoolean()
                );
            }

            if (current.getAsJsonPrimitive().isString()
                    && current.getAsString().isEmpty()) {
                return incoming.deepCopy();
            }
        }

        return current.deepCopy();
    }

    private boolean writeData() {
        boolean success = true;

        success &= writeIfPresent(
                PlayerData.getDataPath(uuid),
                data,
                "data"
        );

        success &= mergeProgressFile(
                PlayerData.getAdvancementsPath(uuid),
                advancements,
                "advancements",
                false
        );

        success &= mergeProgressFile(
                PlayerData.getStatsPath(uuid),
                stats,
                "stats",
                true
        );

        return success;
    }

    @Override
    public boolean shouldReceive(Settings settings) {
        return settings.isPlayerDataSynced();
    }

    @Override
    public void onReceive() {
        if (!SERVER.isSameThread()) {
            SERVER.execute(this::onReceive);
            return;
        }

        ServerPlayer currentPlayer = SERVER.getPlayerList().getPlayer(uuid);
        boolean success;

        if (currentPlayer != null && !FakePlayerApi.isFake(SERVER, currentPlayer)) {
            ServersLink.LOGGER.warn(
                    "[PlayerDataSync] Refusing disk snapshot for active real player {} "
                            + "on server {}",
                    uuid,
                    ServersLinkApi.getServerName()
            );
            success = false;
        } else {
            success = writeData();
        }

        if (success) {
            PlayerList playerManager = SERVER.getPlayerList();

            ((PlayerManagerAccessor) playerManager)
                    .getAdvancements()
                    .remove(this.uuid);

            ((PlayerManagerAccessor) playerManager)
                    .getStats()
                    .remove(this.uuid);

        } else {
            ServersLink.LOGGER.error(
                    "[PlayerDataSync] Incomplete/failed data write "
                            + "for player {}{}",
                    uuid,
                    shutdownSyncId != null
                            ? " during shutdown sync " + shutdownSyncId
                            : ""
            );
        }

        if (shutdownSyncId != null && ServersLink.isGateway) {
            ShutdownPlayerDataSync.recordSnapshotWrite(
                    shutdownSyncId,
                    snapshotServer,
                    uuid,
                    success
            );
        }
    }
}
