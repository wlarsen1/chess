
package client;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonParseException;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.Objects;
import java.util.concurrent.CompletionStage;

import websocket.commands.UserGameCommand;
import websocket.messages.ServerMessage;
import websocket.messages.LoadGameMessage;
import websocket.messages.ErrorMessage;
import websocket.messages.NotificationMessage;

public class WebSocketCommunicator implements WebSocket.Listener {

    private final Gson gson = new Gson();
    private final HttpClient httpClient = HttpClient.newHttpClient();
    private final URI serverUri;
    private final ServerMessageObserver observer;

    private WebSocket webSocket;
    private final StringBuilder messageBuffer = new StringBuilder();

    public WebSocketCommunicator(
            int port,
            ServerMessageObserver observer) {

        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Invalid port");
        }

        this.serverUri = URI.create("ws://localhost:" + port + "/ws");
        this.observer = Objects.requireNonNull(observer);
    }

    public void connect() {
        webSocket = httpClient.newWebSocketBuilder()
                .buildAsync(serverUri, this)
                .join();
    }

    public void sendCommand(UserGameCommand command) {
        if (webSocket == null) {
            throw new IllegalStateException(
                    "WebSocket is not connected"
            );
        }

        webSocket.sendText(gson.toJson(command), true).join();
    }

    public void close() {
        if (webSocket != null) {
            webSocket.sendClose(
                    WebSocket.NORMAL_CLOSURE,
                    "Leaving game"
            ).join();
        }
    }

    @Override
    public void onOpen(WebSocket webSocket) {
        this.webSocket = webSocket;
        webSocket.request(1);
    }

    @Override
    public CompletionStage<?> onText(
            WebSocket webSocket,
            CharSequence data,
            boolean last) {

        messageBuffer.append(data);

        if (last) {
            String message = messageBuffer.toString();
            messageBuffer.setLength(0);

            handleServerMessage(message);
        }

        webSocket.request(1);
        return null;
    }

    private void handleServerMessage(String json) {
        try {
            JsonObject object = JsonParser.parseString(json)
                    .getAsJsonObject();

            String type = object.get("serverMessageType")
                    .getAsString();

            ServerMessage message = switch (
                    ServerMessage.ServerMessageType.valueOf(type)) {

                case LOAD_GAME ->
                        gson.fromJson(json, LoadGameMessage.class);

                case ERROR ->
                        gson.fromJson(json, ErrorMessage.class);

                case NOTIFICATION ->
                        gson.fromJson(json, NotificationMessage.class);
            };

            observer.notify(message);

        } catch (JsonParseException | IllegalArgumentException e) {
            observer.notify(
                    new ErrorMessage("Invalid server message")
            );
        }
    }

    @Override
    public void onError(WebSocket webSocket, Throwable error) {
        observer.notify(
                new ErrorMessage(
                        "WebSocket connection failed: " + error.getMessage()
                )
        );
    }

    @Override
    public CompletionStage<?> onClose(
            WebSocket webSocket,
            int statusCode,
            String reason) {

        this.webSocket = null;

        if (statusCode != WebSocket.NORMAL_CLOSURE) {
            observer.notify(
                    new NotificationMessage(
                            "Disconnected from game."
                    )
            );
        }

        return null;
    }
}

