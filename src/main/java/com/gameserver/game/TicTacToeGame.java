package com.gameserver.game;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Thread-safe Tic-Tac-Toe game.
 *
 * Uses a ReadWriteLock so multiple threads can read game state concurrently,
 * while writes (moves) are serialised. CopyOnWriteArrayList for observers
 * avoids ConcurrentModificationException during iteration.
 */
public class TicTacToeGame implements Game {

    private static final Logger logger = LoggerFactory.getLogger(TicTacToeGame.class);

    private final String gameId;
    private final List<String> players = new ArrayList<>(2);
    private final char[][] board = new char[3][3];
    private int currentPlayerIndex = 0;
    private boolean finished = false;
    private String winner = null;

    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final List<GameObserver> observers = new CopyOnWriteArrayList<>();

    public TicTacToeGame(String gameId) {
        this.gameId = gameId;
        for (int r = 0; r < 3; r++)
            for (int c = 0; c < 3; c++)
                board[r][c] = '-';
    }

    @Override
    public String getGameId() { return gameId; }

    @Override
    public String getGameType() { return "TIC_TAC_TOE"; }

    @Override
    public int getMaxPlayers() { return 2; }

    @Override
    public boolean addPlayer(String username) {
        lock.writeLock().lock();
        try {
            if (players.size() >= 2) return false;
            players.add(username);
            logger.info("Player {} joined game {}", username, gameId);
            notifyStateChange();
            return true;
        } finally {
            lock.writeLock().unlock();
        }
    }

    @Override
    public void removePlayer(String username) {
        lock.writeLock().lock();
        try {
            if (!finished && players.contains(username)) {
                finished = true;
                // Opponent wins by forfeit
                String loser = username;
                winner = players.stream().filter(p -> !p.equals(username)).findFirst().orElse(null);
                notifyGameOver(new GameResult(gameId, winner, loser, "DISCONNECT"));
            }
            players.remove(username);
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Process a move. moveData expected as int[2] → {row, col}.
     * Returns false for invalid moves (wrong turn, cell taken, out of bounds).
     */
    @Override
    public boolean makeMove(String username, Object moveData) {
        lock.writeLock().lock();
        try {
            if (finished || players.size() < 2) return false;
            if (!players.get(currentPlayerIndex).equals(username)) return false;

            int[] coords = (int[]) moveData;
            int row = coords[0], col = coords[1];
            if (row < 0 || row > 2 || col < 0 || col > 2) return false;
            if (board[row][col] != '-') return false;

            char symbol = (currentPlayerIndex == 0) ? 'X' : 'O';
            board[row][col] = symbol;

            if (checkWin(symbol)) {
                winner = username;
                finished = true;
                String loser = players.get(1 - currentPlayerIndex);
                notifyStateChange();
                notifyGameOver(new GameResult(gameId, winner, loser, "WIN"));
            } else if (isBoardFull()) {
                finished = true;
                notifyStateChange();
                notifyGameOver(new GameResult(gameId, null, null, "DRAW"));
            } else {
                currentPlayerIndex = 1 - currentPlayerIndex;
                notifyStateChange();
            }
            return true;
        } finally {
            lock.writeLock().unlock();
        }
    }

    private boolean checkWin(char s) {
        // Rows, columns, diagonals
        for (int i = 0; i < 3; i++) {
            if (board[i][0] == s && board[i][1] == s && board[i][2] == s) return true;
            if (board[0][i] == s && board[1][i] == s && board[2][i] == s) return true;
        }
        if (board[0][0] == s && board[1][1] == s && board[2][2] == s) return true;
        if (board[0][2] == s && board[1][1] == s && board[2][0] == s) return true;
        return false;
    }

    private boolean isBoardFull() {
        for (char[] row : board)
            for (char c : row)
                if (c == '-') return false;
        return true;
    }

    @Override
    public GameState getState() {
        lock.readLock().lock();
        try {
            // Deep-copy board so state snapshot is immutable
            char[][] boardCopy = new char[3][3];
            for (int r = 0; r < 3; r++)
                boardCopy[r] = board[r].clone();

            String status = finished ? "FINISHED"
                          : players.size() < 2 ? "WAITING" : "IN_PROGRESS";
            String currentTurn = players.size() > currentPlayerIndex
                                 ? players.get(currentPlayerIndex) : null;
            return new GameState(gameId, "TIC_TAC_TOE", List.copyOf(players),
                                 boardCopy, currentTurn, status);
        } finally {
            lock.readLock().unlock();
        }
    }

    @Override
    public boolean isFinished() {
        lock.readLock().lock();
        try { return finished; }
        finally { lock.readLock().unlock(); }
    }

    @Override
    public void addObserver(GameObserver observer) { observers.add(observer); }

    @Override
    public void removeObserver(GameObserver observer) { observers.remove(observer); }

    private void notifyStateChange() {
        GameState state = getState();     // read-lock safe since we're write-locked above
        for (GameObserver o : observers) {
            try { o.onGameStateChanged(state); }
            catch (Exception e) { logger.warn("Observer error on state change", e); }
        }
    }

    private void notifyGameOver(GameResult result) {
        for (GameObserver o : observers) {
            try { o.onGameOver(result); }
            catch (Exception e) { logger.warn("Observer error on game over", e); }
        }
    }
}
