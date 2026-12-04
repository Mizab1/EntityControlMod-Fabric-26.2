package me.mizab.entitycontrol.voicechat;

import de.maxhenkel.voicechat.api.Player;
import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.ClientSoundEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import me.mizab.entitycontrol.EntityControl;

/**
 * Simple Voice Chat integration that mutes possessed victims on both client and server.
 */
public class EntityControlVoicechatPlugin implements VoicechatPlugin {
	@Override
	public String getPluginId() {
		return EntityControl.ID;
	}

	@Override
	public void initialize(VoicechatApi api) {
	}

	@Override
	public void registerEvents(EventRegistration registration) {
		registration.registerEvent(MicrophonePacketEvent.class, this::onMicrophonePacket);
		registration.registerEvent(ClientSoundEvent.class, this::onClientSound);
	}

	private void onMicrophonePacket(MicrophonePacketEvent event) {
		VoicechatConnection sender = event.getSenderConnection();
		if (sender == null) {
			return;
		}
		Player player = sender.getPlayer();
		if (player != null && EntityControl.isTarget(player.getUuid())) {
			event.cancel();
		}
	}

	private void onClientSound(ClientSoundEvent event) {
		if (EntityControl.clientPossessedCheck.getAsBoolean()) {
			event.cancel();
		}
	}
}
