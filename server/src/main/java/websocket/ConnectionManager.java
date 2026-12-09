package websocket;

import com.google.gson.Gson;
import io.javalin.websocket.WsContext;
import websocket.messages.ServerMessage;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class ConnectionManager {

    private final Map<Integer, Map<String, WsContext>> connections =
            new ConcurrentHashMap<>();

    private final Map<String, SessionInfo> sessions =
            new ConcurrentHashMap<>();

    private final Gson gson = new Gson();

    public record SessionInfo(int gameID, String username) {}

    public void add(int gameID, String username, WsContext ctx) {
        connections.computeIfAbsent(
                gameID, id -> new ConcurrentHashMap<>()
        ).put(ctx.sessionId(), ctx);

        sessions.put(
                ctx.sessionId(),
                new SessionInfo(gameID, username)
        );
    }

    public SessionInfo remove(int gameID, WsContext ctx) {
        SessionInfo info = sessions.get(ctx.sessionId());

        if (info != null && info.gameID() == gameID) {
            sessions.remove(ctx.sessionId(), info);
        } else {
            info = null;
        }

        removeConnection(gameID, ctx);
        return info;
    }

    public SessionInfo remove(WsContext ctx) {
        SessionInfo info = sessions.remove(ctx.sessionId());

        if (info != null) {
            removeConnection(info.gameID(), ctx);
        } else {
            for (Integer gameID : connections.keySet()) {
                removeConnection(gameID, ctx);
            }
        }

        return info;
    }

    private void removeConnection(int gameID, WsContext ctx) {
        Map<String, WsContext> gameConnections =
                connections.get(gameID);

        if (gameConnections != null) {
            gameConnections.remove(ctx.sessionId());

            if (gameConnections.isEmpty()) {
                connections.remove(gameID, gameConnections);
            }
        }
    }

    public boolean hasConnection(int gameID, String username) {
        return sessions.values().stream().anyMatch(
                session -> session.gameID() == gameID
                        && session.username().equals(username)
        );
    }

    public void send(WsContext ctx, ServerMessage message) {
        if (ctx.session.isOpen()) {
            ctx.send(gson.toJson(message));
        }
    }
    public void broadcast(int gameID, ServerMessage message,
                          WsContext excludedClient) {

        Map<String, WsContext> gameConnections =
                connections.get(gameID);

        if (gameConnections == null) {
            return;
        }

        for (WsContext connection : gameConnections.values()) {
            if (excludedClient == null ||
                    !connection.sessionId().equals(
                            excludedClient.sessionId())) {

                send(connection, message);
            }
        }
    }
}
