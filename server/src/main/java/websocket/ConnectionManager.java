package websocket;

import com.google.gson.Gson;
import io.javalin.websocket.WsContext;
import websocket.messages.ServerMessage;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class ConnectionManager {

    private final Map<Integer, Map<String, WsContext>> connections =
            new ConcurrentHashMap<>();

    private final Gson gson = new Gson();

    public void add(int gameID, WsContext ctx) {
        connections.computeIfAbsent(
                gameID, id -> new ConcurrentHashMap<>()
        ).put(ctx.sessionId(), ctx);
    }

    public void remove(int gameID, WsContext ctx) {
        Map<String, WsContext> gameConnections =
                connections.get(gameID);

        if (gameConnections != null) {
            gameConnections.remove(ctx.sessionId());
        }
    }

    public void remove(WsContext ctx) {
        for (Map<String, WsContext> gameConnections :
                connections.values()) {
            gameConnections.remove(ctx.sessionId());
        }
    }

    public void send(WsContext ctx, ServerMessage message) {
        ctx.send(gson.toJson(message));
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
