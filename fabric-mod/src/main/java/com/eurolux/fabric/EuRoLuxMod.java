package com.eurolux.fabric;

import com.eurolux.fabric.input.InputBridge;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class EuRoLuxMod implements ClientModInitializer {
	public static final String MOD_ID = "eurolux";
	public static final Logger LOGGER = LoggerFactory.getLogger("EuRoLux");

	private static final InputBridge INPUT_BRIDGE = new InputBridge();

	private static volatile EuRoLuxClient bridgeClient;
	private static volatile boolean bridgeEnabled = true;

	private static KeyBinding statusKey;

	@Override
	public void onInitializeClient() {
		String version = FabricLoader.getInstance()
				.getModContainer(MOD_ID)
				.map(container -> container.getMetadata().getVersion().getFriendlyString())
				.orElse("dev");

		statusKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
				"key.eurolux.status",
				InputUtil.Type.KEYSYM,
				GLFW.GLFW_KEY_F6,
				KeyBinding.Category.MISC
		));

		EuRoLuxClient client = new EuRoLuxClient(version);
		bridgeClient = client;

		ClientTickEvents.END_CLIENT_TICK.register(EuRoLuxMod::onClientTick);

		try {
			client.start();
			LOGGER.info("[EuRoLux] Fabric mod initialized (version={}). Bridge client started.", version);
		} catch (Throwable t) {
			// Never crash the game if the bridge cannot start (missing desktop app/session is normal).
			LOGGER.error("[EuRoLux] Failed to start bridge client; mod will stay idle", t);
		}
	}

	private static void onClientTick(MinecraftClient client) {
		if (client == null) {
			return;
		}

		try {
			handleStatusKey(client);
		} catch (Throwable t) {
			// A keybinding/chat failure must never break the tick loop.
			LOGGER.error("[EuRoLux] Error while handling status key", t);
		}

		EuRoLuxClient active = bridgeClient;
		if (active == null) {
			return;
		}
		try {
			// Release one-tick click pulses, apply queued commands, then publish state.
			// When the bridge is toggled off applyCommand() discards commands, so stale
			// actions cannot fire when it is enabled again.
			INPUT_BRIDGE.tick(client);
			active.pollActions(client);
			active.publishState(client);
		} catch (Throwable t) {
			// A bad command must not crash the client tick loop.
			LOGGER.error("[EuRoLux] Error while applying bridge actions", t);
			INPUT_BRIDGE.releaseAll(client);
		}
	}

	private static void handleStatusKey(MinecraftClient client) {
		while (statusKey != null && statusKey.wasPressed()) {
			bridgeEnabled = !bridgeEnabled;
			EuRoLuxClient active = bridgeClient;
			String status = active == null ? "not started" : active.status();
			if (!bridgeEnabled) {
				INPUT_BRIDGE.releaseAll(client);
			}
			if (client.player != null) {
				client.player.sendMessage(
						Text.translatable("text.eurolux.bridge_status", bridgeEnabled ? "ON" : "OFF", status),
						true
				);
			}
			LOGGER.info("[EuRoLux] Bridge {} (status={})", bridgeEnabled ? "enabled" : "disabled", status);
		}
	}

	static boolean applyCommand(MinecraftClient client, com.eurolux.core.protocol.CommandMessage command) {
		if (!bridgeEnabled || command == null || client == null || client.player == null) {
			return false;
		}
		INPUT_BRIDGE.apply(command, client);
		return true;
	}

	static void applyStop(MinecraftClient client, String reason, boolean emergency) {
		LOGGER.info("[EuRoLux] Applying stop (emergency={}, reason={})", emergency, reason);
		INPUT_BRIDGE.releaseAll(client);
	}
}
