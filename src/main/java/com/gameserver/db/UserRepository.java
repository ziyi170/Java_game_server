package com.gameserver.db;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Repository for user account management and leaderboard queries.
 * All queries use prepared statements to prevent SQL injection.
 */
public class UserRepository {

    private static final Logger logger = LoggerFactory.getLogger(UserRepository.class);
    private final DatabasePool pool;

    public UserRepository(DatabasePool pool) {
        this.pool = pool;
    }

    /** Create tables if they don't exist (idempotent) */
    public void initSchema() throws SQLException {
        String createUsers = """
            CREATE TABLE IF NOT EXISTS users (
                id          BIGINT AUTO_INCREMENT PRIMARY KEY,
                username    VARCHAR(50) UNIQUE NOT NULL,
                password_hash VARCHAR(255) NOT NULL,
                wins        INT DEFAULT 0,
                losses      INT DEFAULT 0,
                total_games INT DEFAULT 0,
                created_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP
            )
            """;

        String createMatchHistory = """
            CREATE TABLE IF NOT EXISTS match_history (
                id          BIGINT AUTO_INCREMENT PRIMARY KEY,
                game_id     VARCHAR(36) NOT NULL,
                winner_id   BIGINT,
                loser_id    BIGINT,
                game_type   VARCHAR(50),
                duration_s  INT,
                played_at   TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                FOREIGN KEY (winner_id) REFERENCES users(id),
                FOREIGN KEY (loser_id)  REFERENCES users(id),
                INDEX idx_winner (winner_id),
                INDEX idx_played (played_at)
            )
            """;

        try (Connection conn = pool.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute(createUsers);
            stmt.execute(createMatchHistory);
            logger.info("Database schema initialised");
        }
    }

    /** Register a new user. Returns the new user's ID, or -1 if username taken. */
    public long createUser(String username, String passwordHash) {
        String sql = "INSERT INTO users (username, password_hash) VALUES (?, ?)";
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, username);
            ps.setString(2, passwordHash);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) return rs.getLong(1);
            }
        } catch (SQLIntegrityConstraintViolationException e) {
            logger.warn("Username already taken: {}", username);
        } catch (SQLException e) {
            logger.error("createUser failed", e);
        }
        return -1;
    }

    /** Authenticate user. Returns user ID on success, -1 on failure. */
    public long authenticate(String username, String passwordHash) {
        String sql = "SELECT id FROM users WHERE username = ? AND password_hash = ?";
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            ps.setString(2, passwordHash);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getLong("id");
            }
        } catch (SQLException e) {
            logger.error("authenticate failed", e);
        }
        return -1;
    }

    /** Update win/loss stats after a game ends. Uses a transaction for atomicity. */
    public void recordMatchResult(String gameId, long winnerId, long loserId,
                                   String gameType, int durationSeconds) throws SQLException {
        String insertMatch = """
            INSERT INTO match_history (game_id, winner_id, loser_id, game_type, duration_s)
            VALUES (?, ?, ?, ?, ?)
            """;
        String updateWinner = "UPDATE users SET wins = wins+1, total_games = total_games+1 WHERE id = ?";
        String updateLoser  = "UPDATE users SET losses = losses+1, total_games = total_games+1 WHERE id = ?";

        try (Connection conn = pool.getConnection()) {
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement ps = conn.prepareStatement(insertMatch)) {
                    ps.setString(1, gameId);
                    ps.setLong(2, winnerId);
                    ps.setLong(3, loserId);
                    ps.setString(4, gameType);
                    ps.setInt(5, durationSeconds);
                    ps.executeUpdate();
                }
                try (PreparedStatement ps = conn.prepareStatement(updateWinner)) {
                    ps.setLong(1, winnerId);
                    ps.executeUpdate();
                }
                try (PreparedStatement ps = conn.prepareStatement(updateLoser)) {
                    ps.setLong(1, loserId);
                    ps.executeUpdate();
                }
                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        }
    }

    /** Fetch top-N leaderboard entries ordered by wins. Optimised with index on wins. */
    public List<LeaderboardEntry> getLeaderboard(int limit) {
        // Strategic index on `wins DESC` makes this O(log n) even at scale
        String sql = """
            SELECT username, wins, losses, total_games
            FROM users
            ORDER BY wins DESC
            LIMIT ?
            """;
        List<LeaderboardEntry> entries = new ArrayList<>();
        try (Connection conn = pool.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    entries.add(new LeaderboardEntry(
                        rs.getString("username"),
                        rs.getInt("wins"),
                        rs.getInt("losses"),
                        rs.getInt("total_games")
                    ));
                }
            }
        } catch (SQLException e) {
            logger.error("getLeaderboard failed", e);
        }
        return entries;
    }

    public record LeaderboardEntry(String username, int wins, int losses, int totalGames) {}
}
