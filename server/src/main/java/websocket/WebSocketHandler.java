package websocket;

import com.google.gson.Gson;
import io.javalin.websocket.WsConfig;
import io.javalin.websocket.WsMessageContext;
import websocket.commands.UserGameCommand;
import websocket.messages.ErrorMessage;
import dataaccess.AuthDAO;
import dataaccess.GameDAO;
import dataaccess.DataAccessException;
import model.AuthData;
import model.GameData;
import websocket.messages.LoadGameMessage;
import websocket.messages.NotificationMessage;
import chess.ChessGame;
import chess.ChessMove;
import chess.ChessPosition;
import chess.InvalidMoveException;
import websocket.commands.MakeMoveCommand;
import io.javalin.websocket.WsContext;

public class WebSocketHandler {

    private final Gson gson = new Gson();

    private final ConnectionManager connections =
            new ConnectionManager();

    private final AuthDAO auths;
    private final GameDAO games;

    private record GameRequest(
            AuthData auth,
            int gameID,
            GameData gameData
    ) {}

    public WebSocketHandler(AuthDAO auths, GameDAO games) {
        this.auths = auths;
        this.games = games;
    }

    public void configure(WsConfig ws) {
        ws.onConnect(ctx -> ctx.enableAutomaticPings());

        ws.onMessage(this::handleMessage);
        ws.onClose(this::handleDisconnect);
    }

    private synchronized void handleDisconnect(WsContext ctx) {

        ConnectionManager.SessionInfo session =
                connections.remove(ctx);

        if (session == null) {
            return;
        }

        int gameID = session.gameID();
        String username = session.username();

        // Don't remove the player if they have another active connection.
        if (connections.hasConnection(gameID, username)) {
            return;
        }

        try {
            GameData gameData = games.getGame(gameID);

            if (gameData == null) {
                return;
            }

            boolean wasPlayer =
                    username.equals(gameData.whiteUsername()) ||
                            username.equals(gameData.blackUsername());

            if (wasPlayer) {
                removePlayer(username, gameData);
            }

            connections.broadcast(
                    gameID,
                    new NotificationMessage(
                            username + " disconnected"
                    ),
                    null
            );

        } catch (DataAccessException e) {
            System.err.println(
                    "Failed to clean up disconnected player: "
                            + e.getMessage()
            );
        }
    }


    private String positionToNotation(ChessPosition position) {
        char file = (char) ('a' + position.getColumn() - 1);
        int rank = position.getRow();

        return "" + file + rank;
    }


    private GameRequest validateGameRequest(
            WsMessageContext ctx,
            UserGameCommand command
    ) throws DataAccessException {

        if (command.getAuthToken() == null) {
            sendError(ctx, "Invalid auth token");
            return null;
        }

        AuthData auth = auths.getAuth(command.getAuthToken());

        if (auth == null) {
            sendError(ctx, "Invalid auth token");
            return null;
        }

        Integer gameID = command.getGameID();

        if (gameID == null) {
            sendError(ctx, "Invalid game ID");
            return null;
        }

        GameData gameData = games.getGame(gameID);

        if (gameData == null) {
            sendError(ctx, "Game not found");
            return null;
        }

        return new GameRequest(auth, gameID, gameData);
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
                case CONNECT -> connect(ctx, command);
                case MAKE_MOVE -> makeMove(
                        ctx,
                        gson.fromJson(ctx.message(), MakeMoveCommand.class)
                );
                case LEAVE -> leave(ctx, command);
                case RESIGN -> resign(ctx, command);
            }

        } catch (DataAccessException e) {
            sendError(ctx, "Database operation failed");
        } catch (RuntimeException e) {
            sendError(ctx, "Unable to process command");
        }
    }

    private void connect(WsMessageContext ctx,
                         UserGameCommand command)
            throws DataAccessException {

        GameRequest request = validateGameRequest(ctx, command);

        if (request == null) {
            return;
        }

        AuthData auth = request.auth();
        int gameID = request.gameID();
        GameData game = request.gameData();
        String username = auth.username();

        connections.remove(ctx);
        connections.add(gameID, username, ctx);
        connections.send(ctx, new LoadGameMessage(game.game()));

        String role = getPlayerRole(username, game);

        connections.broadcast(
                gameID,
                new NotificationMessage(
                        username + " connected as " + role
                ),
                ctx
        );
    }

    private synchronized void makeMove(
            WsMessageContext ctx,
            MakeMoveCommand command)
            throws DataAccessException {

        GameRequest request = validateGameRequest(ctx, command);

        if (request == null) {
            return;
        }

        AuthData auth = request.auth();
        int gameID = request.gameID();
        GameData gameData = request.gameData();

        String username = auth.username();
        ChessGame game = gameData.game();

        ChessGame.TeamColor playerColor =
                getPlayerColor(username, gameData);

        if (playerColor == null) {
            sendError(ctx, "Observers cannot make moves");
            return;
        }

        if (playerColor != game.getTeamTurn()) {
            sendError(ctx, "It is not your turn");
            return;
        }

        ChessMove move = command.getMove();

        if (move == null ||
                move.getStartPosition() == null ||
                move.getEndPosition() == null) {
            sendError(ctx, "Invalid move");
            return;
        }

        try {
            game.makeMove(move);
        } catch (InvalidMoveException e) {
            sendError(ctx, e.getMessage());
            return;
        }

        String statusMessage = evaluateGameStatus(gameData);

        games.updateGame(gameData);

        broadcastMove(gameID, ctx, username, game, move);

        if (statusMessage != null) {
            connections.broadcast(
                    gameID,
                    new NotificationMessage(statusMessage),
                    null
            );
        }
    }

    private String evaluateGameStatus(GameData gameData) {

        ChessGame game = gameData.game();
        ChessGame.TeamColor currentTurn = game.getTeamTurn();

        String username = currentTurn == ChessGame.TeamColor.WHITE
                ? gameData.whiteUsername()
                : gameData.blackUsername();

        if (username == null) {
            username = currentTurn.toString();
        }

        if (game.isInCheckmate(currentTurn)) {
            game.setGameOver(true);
            return username + " is in checkmate";
        }

        if (game.isInStalemate(currentTurn)) {
            game.setGameOver(true);
            return "Game ended in stalemate";
        }

        if (game.isInCheck(currentTurn)) {
            return username + " is in check";
        }

        return null;
    }

    private synchronized void leave(
            WsMessageContext ctx,
            UserGameCommand command)
            throws DataAccessException {

        GameRequest request = validateGameRequest(ctx, command);

        if (request == null) {
            return;
        }

        AuthData auth = request.auth();
        int gameID = request.gameID();
        GameData gameData = request.gameData();

        String username = auth.username();

        removePlayer(username, gameData);

        connections.remove(gameID, ctx);

        connections.broadcast(
                gameID,
                new NotificationMessage(
                        username + " left the game"
                ),
                ctx
        );
    }

    private synchronized void resign(
            WsMessageContext ctx,
            UserGameCommand command)
            throws DataAccessException {

        GameRequest request = validateGameRequest(ctx, command);

        if (request == null) {
            return;
        }

        AuthData auth = request.auth();
        int gameID = request.gameID();
        GameData gameData = request.gameData();

        String username = auth.username();

        ChessGame.TeamColor playerColor =
                getPlayerColor(username, gameData);

        if (playerColor == null) {
            sendError(ctx, "Observers cannot resign");
            return;
        }

        ChessGame game = gameData.game();

        System.out.println(
                "DEBUG: Resigning game " + gameID
                        + " | Game over: " + game.isGameOver()
                        + " | Username: " + username
        );

        if (game.isGameOver()) {
            sendError(ctx, "Game is already over");
            return;
        }

        game.setGameOver(true);

        games.updateGame(gameData);

        connections.broadcast(
                gameID,
                new NotificationMessage(
                        username + " resigned"
                ),
                null
        );
    }

    private void removePlayer(String username, GameData game)
            throws DataAccessException {

        String whiteUsername = game.whiteUsername();
        String blackUsername = game.blackUsername();

        if (username.equals(whiteUsername)) {
            whiteUsername = null;
        } else if (username.equals(blackUsername)) {
            blackUsername = null;
        } else {
            return;
        }

        GameData updatedGame = new GameData(
                game.gameID(),
                whiteUsername,
                blackUsername,
                game.gameName(),
                game.game()
        );

        games.updateGame(updatedGame);
    }

    private ChessGame.TeamColor getPlayerColor(
            String username, GameData game) {

        if (username.equals(game.whiteUsername())) {
            return ChessGame.TeamColor.WHITE;
        }

        if (username.equals(game.blackUsername())) {
            return ChessGame.TeamColor.BLACK;
        }

        return null;
    }


    private void broadcastMove(
            int gameID,
            WsMessageContext ctx,
            String username,
            ChessGame game,
            ChessMove move) {

        connections.broadcast(
                gameID,
                new LoadGameMessage(game),
                null
        );

        String moveNotation =
                positionToNotation(move.getStartPosition())
                        + " -> "
                        + positionToNotation(move.getEndPosition());

        // Include the promoted piece when applicable.
        if (move.getPromotionPiece() != null) {
            moveNotation += "="
                    + move.getPromotionPiece().name().charAt(0);
        }

        connections.broadcast(
                gameID,
                new NotificationMessage(
                        username + " moved " + moveNotation
                ),
                ctx
        );
    }

    private String getPlayerRole(String username, GameData game) {
        if (username.equals(game.whiteUsername())) {
            return "WHITE";
        }

        if (username.equals(game.blackUsername())) {
            return "BLACK";
        }

        return "an observer";
    }

    private void sendError(WsMessageContext ctx, String message) {
        connections.send(ctx, new ErrorMessage(message));
    }
}
