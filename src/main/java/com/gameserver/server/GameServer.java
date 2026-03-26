package com.gameserver.server;

import com.gameserver.db.DatabasePool;
import com.gameserver.db.UserRepository;
import com.gameserver.game.GameRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.*;

/**
 * Main entry point for the multiplayer game server.
 *
 * Accepts TCP connections on SERVER_PORT (default 8080) and dispatches each
 * client to a thread from a cached thread pool. A scheduled cleanup task
 * purges finished games every 60 seconds to prevent memory leaks.
 *
 * Graceful shutdown is handled via a JVM shutdown hook.
 */
public class GameServer {

    private static final Logger logger = LoggerFactory.getLogger(GameServer.class);

    private static final int PORT         = Integer.parseInt(System.getenv().getOrDefault("SERVER_PORT", "8080"));
    private static final int MAX_THREADS  = Integer.parseInt(System.getenv().getOrDefault("MAX_THREADS", "100"));

    private final ExecutorService threadPool;
    private final ScheduledExecutorService scheduler;
    private final GameRegistry gameRegistry;
    private final UserRepository userRepo;
    private ServerSocket serverSocket;
    private volatile boolean running = false;

    public GameServer() throws Exception {
        // Initialise DB schema
        DatabasePool dbPool = DatabasePool.getInstance();
        this.userRepo = new UserRepository(dbPool);
        userRepo.initSchema();

        this.gameRegistry = new GameRegistry();

        // Cached thread pool: handles bursts of concurrent connections efficiently
        this.threadPool = new ThreadPoolExecutor(
            10, MAX_THREADS,
            60L, TimeUnit.SECONDS,
            new SynchronousQueue<>(),
            new ThreadFactory() {
                int count = 0;
                public Thread newThread(Runnable r) {
                    Thread t = new Thread(r, "client-handler-" + ++count);
                    t.setDaemon(true);
                    return t;
                }
            },
            new ThreadPoolExecutor.CallerRunsPolicy()
        );

        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "cleanup-scheduler");
            t.setDaemon(true);
            return t;
        });
    }

    public void start() throws IOException {
        serverSocket = new ServerSocket(PORT);
        serverSocket.setReuseAddress(true);
        running = true;

        // Periodic cleanup of finished games
        scheduler.scheduleAtFixedRate(gameRegistry::purgeFinished, 60, 60, TimeUnit.SECONDS);

        // Graceful shutdown on SIGTERM / Ctrl-C
        Runtime.getRuntime().addShutdownHook(new Thread(this::stop, "shutdown-hook"));

        logger.info("🎮 Game server started on port {} (max {} concurrent clients)", PORT, MAX_THREADS);

        while (running) {
            try {
                Socket clientSocket = serverSocket.accept();
                clientSocket.setTcpNoDelay(true);  // reduce latency for game messages
                ClientHandler handler = new ClientHandler(clientSocket, userRepo, gameRegistry);
                threadPool.submit(handler);
                logger.debug("Accepted connection from {}", clientSocket.getRemoteSocketAddress());
            } catch (IOException e) {
                if (running) logger.error("Error accepting connection", e);
            }
        }
    }

    public void stop() {
        logger.info("Shutting down server...");
        running = false;
        try { if (serverSocket != null) serverSocket.close(); } catch (IOException ignored) {}
        threadPool.shutdown();
        scheduler.shutdown();
        DatabasePool.getInstance().close();
        logger.info("Server shutdown complete");
    }

    public static void main(String[] args) throws Exception {
        GameServer server = new GameServer();
        server.start();
    }
}
