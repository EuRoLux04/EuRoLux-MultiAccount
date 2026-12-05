package com.eurolux.core.protocol;

import com.eurolux.core.protocol.action.Action;
import com.eurolux.core.protocol.action.ActionType;
import com.eurolux.core.protocol.action.AttackAction;
import com.eurolux.core.protocol.action.LookAction;
import com.eurolux.core.protocol.action.MoveAction;
import com.eurolux.core.protocol.action.StopAction;
import com.eurolux.core.protocol.action.UseAction;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.TypeAdapter;
import com.google.gson.TypeAdapterFactory;
import com.google.gson.reflect.TypeToken;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Encodes protocol messages as UTF-8 JSON.
 *
 * <p>The codec is stateless apart from its {@link Gson} instance and is safe to
 * share between threads. It does not add framing; see
 * {@link com.eurolux.core.pipe.FrameCodec} for the length-prefixed transport.
 */
public final class MessageCodec {
	public static final int MAX_MESSAGE_BYTES = 1024 * 1024;

	private final Gson gson;

	public MessageCodec() {
		TypeAdapterFactory factory = new TypeAdapterFactory() {
			@Override
			public <T> TypeAdapter<T> create(Gson gson, TypeToken<T> type) {
				if (type.getRawType() == Message.class) {
					return cast(new MessageAdapter(gson));
				}
				if (type.getRawType() == Action.class) {
					return cast(new ActionAdapter());
				}
				return null;
			}

			@SuppressWarnings("unchecked")
			private <T> TypeAdapter<T> cast(TypeAdapter<?> adapter) {
				return (TypeAdapter<T>) adapter;
			}
		};

		this.gson = new GsonBuilder()
				.registerTypeAdapterFactory(factory)
				.disableHtmlEscaping()
				.create();
	}

	public String encode(Message message) {
		return gson.toJson(message, Message.class);
	}

	public byte[] encodeBytes(Message message) {
		byte[] payload = encode(message).getBytes(StandardCharsets.UTF_8);
		if (payload.length > MAX_MESSAGE_BYTES) {
			throw new ProtocolException("encoded message exceeds " + MAX_MESSAGE_BYTES + " bytes");
		}
		return payload;
	}

	public Message decode(String json) {
		try {
			Message message = gson.fromJson(json, Message.class);
			if (message == null) {
				throw new ProtocolException("empty message");
			}
			return message;
		} catch (JsonParseException e) {
			String detail = e.getMessage() == null ? "invalid JSON" : e.getMessage();
			throw new ProtocolException(detail, e);
		} catch (IllegalArgumentException e) {
			throw new ProtocolException("invalid message: " + e.getMessage(), e);
		}
	}

	public Message decode(byte[] payload) {
		if (payload == null) {
			throw new ProtocolException("payload is null");
		}
		if (payload.length > MAX_MESSAGE_BYTES) {
			throw new ProtocolException("frame exceeds " + MAX_MESSAGE_BYTES + " bytes");
		}
		return decode(new String(payload, StandardCharsets.UTF_8));
	}

	private static final class MessageAdapter extends TypeAdapter<Message> {
		private final Gson gson;

		private MessageAdapter(Gson gson) {
			this.gson = gson;
		}

		@Override
		public void write(JsonWriter out, Message value) throws IOException {
			if (value == null) {
				out.nullValue();
				return;
			}
			gson.toJson(toJsonObject(value), out);
		}

		@Override
		public Message read(JsonReader in) throws IOException {
			JsonElement element = JsonParser.parseReader(in);
			if (element == null || !element.isJsonObject()) {
				throw new JsonParseException("message must be a JSON object");
			}
			return readMessage(element.getAsJsonObject());
		}

		private JsonObject toJsonObject(Message message) {
			JsonObject object = new JsonObject();
			object.addProperty("type", message.type().wireName());

			switch (message) {
				case Hello hello -> {
					object.addProperty("accountId", hello.accountId());
					object.addProperty("pid", hello.pid());
					object.addProperty("nonce", hello.nonce());
					object.addProperty("modVersion", hello.modVersion());
				}
				case HelloAck ack -> {
					object.addProperty("sessionId", ack.sessionId());
					object.addProperty("heartbeatSeconds", ack.heartbeatSeconds());
					object.addProperty("maxMessageBytes", ack.maxMessageBytes());
				}
				case StateMessage state -> {
					object.addProperty("tick", state.tick());
					JsonObject player = new JsonObject();
					player.addProperty("yaw", state.player().yaw());
					player.addProperty("pitch", state.player().pitch());
					player.addProperty("health", state.player().health());
					player.addProperty("server", state.player().server());
					object.add("player", player);
					object.addProperty("screen", state.screen());
					object.addProperty("fps", state.fps());
				}
				case CommandMessage command -> {
					object.addProperty("commandId", command.commandId());
					JsonArray actions = new JsonArray();
					for (Action action : command.actions()) {
						actions.add(gson.toJsonTree(action, Action.class));
					}
					object.add("actions", actions);
				}
				case CommandAck ack -> {
					object.addProperty("commandId", ack.commandId());
					object.addProperty("accepted", ack.accepted());
					object.addProperty("appliedActions", ack.appliedActions());
					object.addProperty("reason", ack.reason());
				}
				case ErrorMessage error -> {
					object.addProperty("code", error.code().name());
					object.addProperty("message", error.message());
				}
				case StopMessage stop -> {
					object.addProperty("emergency", stop.emergency());
					object.addProperty("reason", stop.reason());
				}
				case HeartbeatMessage heartbeat -> {
					object.addProperty("monotonicMillis", heartbeat.monotonicMillis());
					object.addProperty("tick", heartbeat.tick());
				}
			}

			return object;
		}

		private Message readMessage(JsonObject object) {
			MessageType type = MessageType.fromWireName(requireString(object, "type"))
					.orElseThrow(() -> new JsonParseException("unknown message type"));

			return switch (type) {
				case HELLO -> new Hello(
						requireString(object, "accountId"),
						requireLong(object, "pid"),
						requireString(object, "nonce"),
						requireString(object, "modVersion")
				);
				case HELLO_ACK -> new HelloAck(
						requireString(object, "sessionId"),
						requireInt(object, "heartbeatSeconds"),
						requireInt(object, "maxMessageBytes")
				);
				case STATE -> new StateMessage(
						requireLong(object, "tick"),
						readPlayer(requireObject(object, "player")),
						optionalString(object, "screen", ""),
						requireInt(object, "fps")
				);
				case COMMAND -> new CommandMessage(
						requireLong(object, "commandId"),
						readActions(requireArray(object, "actions"))
				);
				case COMMAND_ACK -> new CommandAck(
						requireLong(object, "commandId"),
						requireBoolean(object, "accepted"),
						requireInt(object, "appliedActions"),
						optionalString(object, "reason", "")
				);
				case ERROR -> new ErrorMessage(
						readErrorCode(requireString(object, "code")),
						optionalString(object, "message", "")
				);
				case STOP -> new StopMessage(
						requireBoolean(object, "emergency"),
						optionalString(object, "reason", "")
				);
				case HEARTBEAT -> new HeartbeatMessage(
						requireLong(object, "monotonicMillis"),
						requireInt(object, "tick")
				);
			};
		}

		private List<Action> readActions(JsonArray array) {
			List<Action> actions = new ArrayList<>(array.size());
			for (JsonElement element : array) {
				if (!element.isJsonObject()) {
					throw new JsonParseException("action must be a JSON object");
				}
				actions.add(gson.fromJson(element, Action.class));
			}
			return actions;
		}

		private PlayerState readPlayer(JsonObject object) {
			return new PlayerState(
					requireDouble(object, "yaw"),
					requireDouble(object, "pitch"),
					(float) requireDouble(object, "health"),
					optionalString(object, "server", "")
			);
		}

		private ErrorMessage.ErrorCode readErrorCode(String value) {
			try {
				return ErrorMessage.ErrorCode.valueOf(value);
			} catch (IllegalArgumentException e) {
				throw new JsonParseException("unknown error code: " + value);
			}
		}
	}

	private static final class ActionAdapter extends TypeAdapter<Action> {
		@Override
		public void write(JsonWriter out, Action value) throws IOException {
			if (value == null) {
				out.nullValue();
				return;
			}
			out.beginObject();
			out.name("type").value(value.type().wireName());
			switch (value) {
				case MoveAction move -> {
					out.name("forward").value(move.forward());
					out.name("strafe").value(move.strafe());
					out.name("jump").value(move.jump());
					out.name("sneak").value(move.sneak());
					out.name("sprint").value(move.sprint());
				}
				case LookAction look -> {
					out.name("dyaw").value(look.dyaw());
					out.name("dpitch").value(look.dpitch());
				}
				case AttackAction ignored -> {
				}
				case UseAction ignored -> {
				}
				case StopAction ignored -> {
				}
			}
			out.endObject();
		}

		@Override
		public Action read(JsonReader in) throws IOException {
			JsonElement element = JsonParser.parseReader(in);
			if (element == null || !element.isJsonObject()) {
				throw new JsonParseException("action must be a JSON object");
			}
			JsonObject object = element.getAsJsonObject();
			ActionType type = ActionType.fromWireName(requireString(object, "type"))
					.orElseThrow(() -> new JsonParseException("unknown action type"));

			return switch (type) {
				case MOVE -> new MoveAction(
						requireDouble(object, "forward"),
						requireDouble(object, "strafe"),
						requireBoolean(object, "jump"),
						requireBoolean(object, "sneak"),
						requireBoolean(object, "sprint")
				);
				case LOOK -> new LookAction(
						requireDouble(object, "dyaw"),
						requireDouble(object, "dpitch")
				);
				case ATTACK -> new AttackAction();
				case USE -> new UseAction();
				case STOP -> new StopAction();
			};
		}
	}

	private static String requireString(JsonObject object, String name) {
		JsonElement element = require(object, name);
		if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
			throw new JsonParseException("field '" + name + "' must be a string");
		}
		return element.getAsString();
	}

	private static String optionalString(JsonObject object, String name, String fallback) {
		JsonElement element = object.get(name);
		if (element == null || element.isJsonNull()) {
			return fallback;
		}
		return element.getAsString();
	}

	private static long requireLong(JsonObject object, String name) {
		return requireNumber(object, name).getAsLong();
	}

	private static int requireInt(JsonObject object, String name) {
		return requireNumber(object, name).getAsInt();
	}

	private static double requireDouble(JsonObject object, String name) {
		return requireNumber(object, name).getAsDouble();
	}

	private static com.google.gson.JsonPrimitive requireNumber(JsonObject object, String name) {
		JsonElement element = require(object, name);
		if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
			throw new JsonParseException("field '" + name + "' must be a number");
		}
		return element.getAsJsonPrimitive();
	}

	private static boolean requireBoolean(JsonObject object, String name) {
		JsonElement element = require(object, name);
		if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isBoolean()) {
			throw new JsonParseException("field '" + name + "' must be a boolean");
		}
		return element.getAsBoolean();
	}

	private static JsonObject requireObject(JsonObject object, String name) {
		JsonElement element = require(object, name);
		if (!element.isJsonObject()) {
			throw new JsonParseException("field '" + name + "' must be an object");
		}
		return element.getAsJsonObject();
	}

	private static JsonArray requireArray(JsonObject object, String name) {
		JsonElement element = require(object, name);
		if (!element.isJsonArray()) {
			throw new JsonParseException("field '" + name + "' must be an array");
		}
		return element.getAsJsonArray();
	}

	private static JsonElement require(JsonObject object, String name) {
		JsonElement element = object.get(name);
		if (element == null || element.isJsonNull()) {
			throw new JsonParseException("missing field '" + name + "'");
		}
		return element;
	}

	static Optional<MessageType> messageType(Message message) {
		return message == null ? Optional.empty() : Optional.of(message.type());
	}
}
