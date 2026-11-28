package websocket;

import com.google.gson.Gson;
import io.javalin.websocket.WsConfig;
import io.javalin.websocket.WsMessageContext;
import websocket.commands.UserGameCommand;
import websocket.messages.ErrorMessage;

public class WebSocketHandler {

    private final Gson gson = new Gson();

    public void configure(WsConfig ws) {
        ws.onMessage(this::handleMessage);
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
        ctx.send(gson.toJson(new ErrorMessage(message)));
    }
}
