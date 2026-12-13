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

/**
 * Applies semantic protocol actions to the local Minecraft client.
 *
 * <p>All methods must be called on the Minecraft client thread.
 */
public final class InputBridge {
	/**
	 * Number of client ticks a simulated mouse button stays pressed. One tick is
	 * enough for vanilla input handling to register exactly one click.
	 */
	private static final int PULSE_TICKS = 1;

	private int attackPulseTicks;
	private int usePulseTicks;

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

	/**
	 * Releases one-tick attack/use pulses. Must be called on the client thread once
	 * per tick, after commands have been applied.
	 */
	public void tick(MinecraftClient client) {
		if (attackPulseTicks > 0) {
			attackPulseTicks--;
			if (attackPulseTicks == 0 && client != null && client.options != null) {
				setPressed(client.options.attackKey, false);
			}
		}
		if (usePulseTicks > 0) {
			usePulseTicks--;
			if (usePulseTicks == 0 && client != null && client.options != null) {
				setPressed(client.options.useKey, false);
			}
		}
	}

	public void releaseAll(MinecraftClient client) {
		attackPulseTicks = 0;
		usePulseTicks = 0;
		if (client == null) {
			return;
		}
		GameOptions options = client.options;
		if (options == null) {
			return;
		}
		// Release continuous movement inputs and any pending click pulse.
		setPressed(options.forwardKey, false);
		setPressed(options.backKey, false);
		setPressed(options.leftKey, false);
		setPressed(options.rightKey, false);
		setPressed(options.jumpKey, false);
		setPressed(options.sneakKey, false);
		setPressed(options.sprintKey, false);
		setPressed(options.attackKey, false);
		setPressed(options.useKey, false);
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
		GameOptions options = client.options;
		if (options == null || client.player == null || client.currentScreen != null) {
			return;
		}
		// Edge-trigger: a second ATTACK before the pulse is consumed is ignored.
		if (attackPulseTicks > 0) {
			return;
		}
		setPressed(options.attackKey, true);
		attackPulseTicks = PULSE_TICKS;
	}

	private void applyUse(UseAction use, MinecraftClient client) {
		GameOptions options = client.options;
		if (options == null || client.player == null || client.currentScreen != null) {
			return;
		}
		if (usePulseTicks > 0) {
			return;
		}
		setPressed(options.useKey, true);
		usePulseTicks = PULSE_TICKS;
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
