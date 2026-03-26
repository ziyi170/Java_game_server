package com.gameserver.protocol;

import com.google.gson.Gson;

/**
 * Defines the JSON message protocol for client-server communication.
 * All messages follow: { "type": "...", "payload": { ... } }
 */
public class Message {

    public enum Type {
        // Client → Server
        LOGIN, CREATE_GAME, JOIN_GAME, MAKE_MOVE, LEAVE_GAME, GET_LEADERBOARD,
        // Server → Client
        LOGIN_SUCCESS, LOGIN_FAIL,
        GAME_CREATED, GAME_JOINED, GAME_STATE, GAME_OVER,
        LEADERBOARD,
        ERROR
    }

    private String type;
    private Object payload;

    private static final Gson GSON = new Gson();

    public Message(Type type, Object payload) {
        this.type = type.name();
        this.payload = payload;
    }

    public String getType() { return type; }
    public Object getPayload() { return payload; }

    public String toJson() {
        return GSON.toJson(this);
    }

    public static Message fromJson(String json) {
        return GSON.fromJson(json, Message.class);
    }

    @Override
    public String toString() {
        return "Message{type=" + type + ", payload=" + payload + "}";
    }
}
