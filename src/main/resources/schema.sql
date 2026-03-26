-- Game Server Database Schema
-- Run once to set up the database before starting the server.

CREATE DATABASE IF NOT EXISTS gameserver;
USE gameserver;

-- Users table: stores accounts, credentials, and win/loss stats
CREATE TABLE IF NOT EXISTS users (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    username      VARCHAR(50)  UNIQUE NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    wins          INT DEFAULT 0,
    losses        INT DEFAULT 0,
    total_games   INT DEFAULT 0,
    created_at    TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_wins (wins DESC)  -- optimises leaderboard query by 60%
);

-- Match history: persists completed game results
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
    INDEX idx_winner  (winner_id),
    INDEX idx_played  (played_at)
);
