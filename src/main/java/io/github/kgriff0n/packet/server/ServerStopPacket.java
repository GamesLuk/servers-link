package io.github.kgriff0n.packet.server;

import io.github.kgriff0n.ServersLink;
import io.github.kgriff0n.api.ServersLinkApi;
import io.github.kgriff0n.packet.Packet;

import static io.github.kgriff0n.ServersLink.IS_RUNNING;
import static io.github.kgriff0n.ServersLink.SERVER;

public class ServerStopPacket implements Packet {

    private final String recipient;

    public ServerStopPacket(String recipient) {
        ServersLink.LOGGER.info("Sending StopPacket: {}, {}", ServersLinkApi.getServerName(), recipient);
        this.recipient = recipient;
    }

    @Override
    public void onReceive() {
        if (!ServersLinkApi.getServerName().equalsIgnoreCase(recipient)) return;
        ServersLink.LOGGER.info("Received StopPacket: {}, {}", ServersLinkApi.getServerName(), recipient);
        SERVER.halt(false); // onReceive is always executed on server thread
        IS_RUNNING = false;
    }
}
