package com.eurolux.fabric.input;

import com.eurolux.core.protocol.CommandMessage;
import com.eurolux.core.protocol.action.Action;
import com.eurolux.core.protocol.action.AttackAction;
import com.eurolux.core.protocol.action.LookAction;
import com.eurolux.core.protocol.action.MoveAction;
import com.eurolux.core.protocol.action.StopAction;
import com.eurolux.core.protocol.action.UseAction;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.GameOptions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Applies semantic protocol actions to the local Minecraft client.
 *
 * <p>All methods must be called on the Minecraft client thread.
 */
public final class InputBridge {
	private static final Logger LOGGER = LoggerFactory.getLogger("EuRoLux");

	public void apply(CommandMessage command, MinecraftClient client) {
		if (command == null || client == null) {
			return;
		}
		for (Action action : command.actions()) {
			applyAction(action, client);
		}
	}

	public void releaseAll(MinecraftClient client) {
		if (client == null) {
			return;
		}
		GameOptions options = client.options;
		if (options == null) {
			return;
		}
		// Release continuous movement inputs. Attack/use are edge-triggered and not held here.
		options.forwardKey.setPressed(false);
		options.backKey.setPressed(false);
		options.leftKey.setPressed(false);
		options.rightKey.setPressed(false);
		options.jumpKey.setPressed(false);
		options.sneakKey.setPressed(false);
		options.sprintKey.setPressed(false);
	}

	private void applyAction(Action action, MinecraftClient client) {
		if (action == null) {
			return;
		}
		switch (action) {
			case MoveAction move -> applyMove(move, client);
			case LookAction look -> applyLook(look, client);
			case AttackAction attack -> applyAttack(attack, client);
			case UseAction use -> applyUse(use, client);
			case StopAction stop -> releaseAll(client);
		}
	}

	private void applyMove(MoveAction move, MinecraftClient client) {
		GameOptions options = client.options;
		if (options == null) {
			return;
		}
		// Protocol values are normalized [-1, 1]. Desktop is responsible for choosing values;
		// the mod maps them to the vanilla key-pressed state for safety/predictability.
		options.forwardKey.setPressed(move.forward() > 0.01);
		options.backKey.setPressed(move.forward() < -0.01);
		options.leftKey.setPressed(move.strafe() > 0.01);
		options.rightKey.setPressed(move.strafe() < -0.01);
		options.jumpKey.setPressed(move.jump());
		options.sneakKey.setPressed(move.sneak());
		options.sprintKey.setPressed(move.sprint());
	}

	private void applyLook(LookAction look, MinecraftClient client) {
		if (client.player == null) {
			return;
		}
		// Small deltas; applied on client thread. Clamping pitch avoids invalid camera state.
		float newYaw = client.player.getYaw() + (float) look.dyaw();
		float newPitch = clampPitch(client.player.getPitch() + (float) look.dpitch());
		client.player.setYaw(newYaw);
		client.player.setPitch(newPitch);
	}

	private void applyAttack(AttackAction attack, MinecraftClient client) {
		// Edge-triggered action: desktop/mod contract should execute one attack per command.
		// Stubbed for safety until the full click/interaction path is wired and tested.
		LOGGER.debug("[EuRoLux] ATTACK action received (stub, no-op): playerPresent={}", client.player != null);
	}

	private void applyUse(UseAction use, MinecraftClient client) {
		// Edge-triggered action: desktop/mod contract should execute one use per command.
		// Stubbed for safety until the full click/interaction path is wired and tested.
		LOGGER.debug("[EuRoLux] USE action received (stub, no-op): playerPresent={}", client.player != null);
	}

	private static float clampPitch(float pitch) {
		if (pitch > 90.0f) {
			return 90.0f;
		}
		if (pitch < -90.0f) {
			return -90.0f;
		}
		return pitch;
	}
}
