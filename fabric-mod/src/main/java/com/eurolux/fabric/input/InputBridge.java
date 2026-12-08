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
import net.minecraft.client.option.KeyBinding;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Applies semantic protocol actions to the local Minecraft client.
 *
 * <p>All methods must be called on the Minecraft client thread.
 */
public final class InputBridge {
	private static final Logger LOGGER = LoggerFactory.getLogger("EuRoLux");
	private static final long STUB_LOG_INTERVAL_MS = 5_000L;

	private long lastAttackLogAt;
	private long lastUseLogAt;

	public void apply(CommandMessage command, MinecraftClient client) {
		if (command == null || client == null) {
			return;
		}
		// Never hold keys when there is no player; otherwise a command that arrives
		// during a screen/world transition could leave movement pressed afterwards.
		if (client.player == null) {
			releaseAll(client);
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
		setPressed(options.forwardKey, false);
		setPressed(options.backKey, false);
		setPressed(options.leftKey, false);
		setPressed(options.rightKey, false);
		setPressed(options.jumpKey, false);
		setPressed(options.sneakKey, false);
		setPressed(options.sprintKey, false);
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
		setPressed(options.forwardKey, move.forward() > 0.01);
		setPressed(options.backKey, move.forward() < -0.01);
		setPressed(options.leftKey, move.strafe() > 0.01);
		setPressed(options.rightKey, move.strafe() < -0.01);
		setPressed(options.jumpKey, move.jump());
		setPressed(options.sneakKey, move.sneak());
		setPressed(options.sprintKey, move.sprint());
	}

	private void applyLook(LookAction look, MinecraftClient client) {
		var player = client.player;
		if (player == null) {
			return;
		}
		// Small deltas; applied on client thread. Clamping pitch avoids invalid camera state.
		float newYaw = player.getYaw() + (float) look.dyaw();
		float newPitch = clampPitch(player.getPitch() + (float) look.dpitch());
		player.setYaw(newYaw);
		player.setPitch(newPitch);
	}

	private void applyAttack(AttackAction attack, MinecraftClient client) {
		// TODO: Wire one edge-triggered attack to the interaction manager once the
		// attack/cooldown path has been implemented and tested. Intentionally a no-op
		// so a protocol command can never cause an unintended hit.
		long now = System.currentTimeMillis();
		if (now - lastAttackLogAt >= STUB_LOG_INTERVAL_MS) {
			lastAttackLogAt = now;
			LOGGER.debug("[EuRoLux] ATTACK action received (stub, no-op): playerPresent={}", client.player != null);
		}
	}

	private void applyUse(UseAction use, MinecraftClient client) {
		// TODO: Wire one edge-triggered use to the interaction manager once the
		// item-use path has been implemented and tested. Intentionally a no-op so a
		// protocol command can never cause an unintended interaction.
		long now = System.currentTimeMillis();
		if (now - lastUseLogAt >= STUB_LOG_INTERVAL_MS) {
			lastUseLogAt = now;
			LOGGER.debug("[EuRoLux] USE action received (stub, no-op): playerPresent={}", client.player != null);
		}
	}

	private static void setPressed(KeyBinding key, boolean pressed) {
		if (key != null) {
			key.setPressed(pressed);
		}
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
