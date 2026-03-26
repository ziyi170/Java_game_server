package com.gameserver.server;

import com.gameserver.db.UserRepository;
import com.gameserver.game.*;
import com.gameserver.protocol.Message;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.net.Socket;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;

/**
 * Handles a single TCP client connection on its own thread.
 *
 * Implements GameObserver so it receives game events (state changes, game over)
 * and forwards them to the connected client over the socket.
 *
 * Thread-safety: sendMessage() is synchronised on the PrintWriter so concurrent
 * game event callbacks cannot interleave partial JSON lines.
 */
public class ClientHandler implements Runnable, GameObserver {

    private static final Logger logger = LoggerFactory.getLogger(ClientHandler.class);
    private static final Gson GSON = new Gson();

    private final Socket socket;
    private final UserRepository userRepo;
    private final GameRegistry gameRegistry;

    private PrintWriter out;
    private String username;
    private long userId = -1;
    private Game currentGame;

    public ClientHandler(Socket socket, UserRepository userRepo, GameRegistry gameRegistry) {
        this.socket = socket;
        this.userRepo = userRepo;
        this.gameRegistry = gameRegistry;
    }

    @Override
    public void run() {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
             PrintWriter writer = new PrintWriter(socket.getOutputStream(), true)) {

            this.out = writer;
            logger.info("Client connected from {}", socket.getRemoteSocketAddress());

            String line;
            while ((line = in.readLine()) != null) {
                handleRawMessage(line);
            }

        } catch (IOException e) {
            logger.warn("Client disconnected: {}", username != null ? username : "unauthenticated");
        } finally {
            cleanup();
        }
    }

    private void handleRawMessage(String raw) {
        try {
            Message msg = Message.fromJson(raw);
            switch (Message.Type.valueOf(msg.getType())) {
                case LOGIN         -> handleLogin(msg);
                case CREATE_GAME   -> handleCreateGame(msg);
                case JOIN_GAME     -> handleJoinGame(msg);
                case MAKE_MOVE     -> handleMakeMove(msg);
                case LEAVE_GAME    -> handleLeaveGame();
                case GET_LEADERBOARD -> handleGetLeaderboard(msg);
                default            -> sendError("Unknown message type");
            }
        } catch (Exception e) {
            logger.warn("Error processing message from {}: {}", username, e.getMessage());
            sendError("Invalid message format");
        }
    }

    // ── Auth ──────────────────────────────────────────────────────────────────

    private void handleLogin(Message msg) {
        JsonObject payload = GSON.toJsonTree(msg.getPayload()).getAsJsonObject();
        String user = payload.get("username").getAsString();
        String pass = payload.get("password").getAsString();
        String hash = sha256(pass);

        long id = userRepo.authenticate(user, hash);
        if (id == -1) id = userRepo.createUser(user, hash); // auto-register

        if (id > 0) {
            this.username = user;
            this.userId = id;
            sendMessage(new Message(Message.Type.LOGIN_SUCCESS, Map.of("username", username)));
            logger.info("User logged in: {}", username);
        } else {
            sendMessage(new Message(Message.Type.LOGIN_FAIL, Map.of("reason", "Authentication failed")));
        }
    }

    // ── Game lifecycle ────────────────────────────────────────────────────────

    private void handleCreateGame(Message msg) {
        if (!isAuthenticated()) return;
        JsonObject payload = GSON.toJsonTree(msg.getPayload()).getAsJsonObject();
        String gameType = payload.has("gameType") ? payload.get("gameType").getAsString() : "TIC_TAC_TOE";

        Game game = GameFactory.createGame(gameType);
        game.addObserver(this);
        game.addPlayer(username);
        gameRegistry.register(game);
        currentGame = game;

        sendMessage(new Message(Message.Type.GAME_CREATED,
            Map.of("gameId", game.getGameId(), "gameType", game.getGameType())));
    }

    private void handleJoinGame(Message msg) {
        if (!isAuthenticated()) return;
        JsonObject payload = GSON.toJsonTree(msg.getPayload()).getAsJsonObject();
        String gameId = payload.get("gameId").getAsString();

        gameRegistry.find(gameId).ifPresentOrElse(game -> {
            if (game.addPlayer(username)) {
                game.addObserver(this);
                currentGame = game;
                sendMessage(new Message(Message.Type.GAME_JOINED,
                    Map.of("gameId", gameId, "state", game.getState())));
            } else {
                sendError("Game is full or not available");
            }
        }, () -> sendError("Game not found: " + gameId));
    }

    private void handleMakeMove(Message msg) {
        if (!isAuthenticated() || currentGame == null) return;
        JsonObject payload = GSON.toJsonTree(msg.getPayload()).getAsJsonObject();

        // Deserialise move as [row, col] int array for TicTacToe
        int[] coords = GSON.fromJson(payload.get("move"), int[].class);
        boolean valid = currentGame.makeMove(username, coords);
        if (!valid) sendError("Invalid move");
    }

    private void handleLeaveGame() {
        if (currentGame != null) {
            currentGame.removePlayer(username);
            currentGame.removeObserver(this);
            currentGame = null;
        }
    }

    private void handleGetLeaderboard(Message msg) {
        if (!isAuthenticated()) return;
        JsonObject payload = msg.getPayload() != null
            ? GSON.toJsonTree(msg.getPayload()).getAsJsonObject()
            : new JsonObject();
        int limit = payload.has("limit") ? payload.get("limit").getAsInt() : 10;
        var entries = userRepo.getLeaderboard(limit);
        sendMessage(new Message(Message.Type.LEADERBOARD, Map.of("entries", entries)));
    }

    // ── GameObserver callbacks ────────────────────────────────────────────────

    @Override
    public void onGameStateChanged(GameState state) {
        sendMessage(new Message(Message.Type.GAME_STATE, state));
    }

    @Override
    public void onGameOver(GameResult result) {
        sendMessage(new Message(Message.Type.GAME_OVER, result));
        if (currentGame != null) {
            currentGame.removeObserver(this);
            currentGame = null;
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private synchronized void sendMessage(Message msg) {
        if (out != null && !socket.isClosed()) {
            out.println(msg.toJson());
        }
    }

    private void sendError(String reason) {
        sendMessage(new Message(Message.Type.ERROR, Map.of("reason", reason)));
    }

    private boolean isAuthenticated() {
        if (userId < 0) {
            sendError("Not authenticated. Send LOGIN first.");
            return false;
        }
        return true;
    }

    private void cleanup() {
        handleLeaveGame();
        try { if (!socket.isClosed()) socket.close(); }
        catch (IOException ignored) {}
    }

    private static String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(input.getBytes()));
        } catch (Exception e) {
            throw new RuntimeException("SHA-256 unavailable", e);
        }
    }
}
