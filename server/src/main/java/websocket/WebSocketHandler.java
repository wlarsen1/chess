package websocket;

import com.google.gson.Gson;
import io.javalin.websocket.WsConfig;
import io.javalin.websocket.WsMessageContext;
import websocket.commands.UserGameCommand;
import websocket.messages.ErrorMessage;

public class WebSocketHandler {

    private final Gson gson = new Gson();

    private final ConnectionManager connections =
            new ConnectionManager();

    public void configure(WsConfig ws) {
        ws.onMessage(this::handleMessage);
        ws.onClose(ctx -> connections.remove(ctx));
    }

    private void handleMessage(WsMessageContext ctx) {
        try {
            UserGameCommand command = gson.fromJson(
                    ctx.message(), UserGameCommand.class
            );

            if (command == null || command.getCommandType() == null) {
                sendError(ctx, "Invalid command");
                return;
            }

            switch (command.getCommandType()) {
                case CONNECT -> sendError(ctx, "CONNECT not implemented");
                case MAKE_MOVE -> sendError(ctx, "MAKE_MOVE not implemented");
                case LEAVE -> sendError(ctx, "LEAVE not implemented");
                case RESIGN -> sendError(ctx, "RESIGN not implemented");
            }

        } catch (RuntimeException e) {
            sendError(ctx, "Unable to process command");
        }
    }

    private void sendError(WsMessageContext ctx, String message) {
        connections.send(ctx, new ErrorMessage(message));
    }
}
