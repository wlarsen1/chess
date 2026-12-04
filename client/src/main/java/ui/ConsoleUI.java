package ui;

import client.ServerException;
import client.ServerFacade;
import model.AuthData;
import model.GameData;
import java.util.List;
import chess.ChessBoard;
import chess.ChessGame.TeamColor;
import client.WebSocketCommunicator;
import client.ServerMessageObserver;
import websocket.commands.UserGameCommand;
import websocket.messages.ServerMessage;
import websocket.messages.LoadGameMessage;
import websocket.messages.ErrorMessage;
import websocket.messages.NotificationMessage;
import java.util.Locale;
import java.util.Scanner;
import chess.ChessMove;
import chess.ChessPosition;
import chess.ChessPiece;
import websocket.commands.MakeMoveCommand;

public class ConsoleUI implements ServerMessageObserver {

    private final ServerFacade facade;
    private AuthData session;
    private List<GameData> listedGames = List.of();
    private WebSocketCommunicator webSocket;
    private TeamColor playerColor = TeamColor.WHITE;
    private volatile ChessBoard currentBoard;
    private Integer currentGameID;
    private boolean observing;

    public ConsoleUI(ServerFacade facade) {
        this.facade = facade;
    }

    public void run() {
        Scanner scanner = new Scanner(System.in);

        System.out.println("Welcome to 240 Chess!");
        System.out.println("Type help to see available commands.");

        while (true) {
            String status = session == null ? "LOGGED_OUT" : "LOGGED_IN";
            System.out.print("\n[" + status + "] >>> ");

            if (!scanner.hasNextLine()) {
                return;
            }

            String input = scanner.nextLine().trim();
            if (input.isEmpty()) {
                continue;
            }

            try {
                if (handleCommand(input)) {
                    return;
                }
            } catch (ServerException ex) {
                System.out.println(ex.getMessage());
            }
        }
    }

    private boolean handleCommand(String input) throws ServerException {
        String[] tokens = input.split("\\s+");
        if (webSocket != null) {
            return handleGameplayCommand(tokens);
        }
        String command = tokens[0].toLowerCase(Locale.ROOT);

        switch (command) {
            case "help" -> {
                if (tokens.length == 1) {
                    printHelp();
                } else {
                    System.out.println("Usage: help");
                }
            }
            case "quit" -> {
                if (tokens.length == 1) {
                    System.out.println("Goodbye!");
                    return true;
                }
                System.out.println("Usage: quit");
            }
            case "register" -> register(tokens);
            case "login" -> login(tokens);
            case "logout" -> logout(tokens);
            case "create" -> createGame(input.substring(tokens[0].length()).strip());
            case "list" -> listGames(tokens);
            case "join" -> joinGame(tokens);
            case "observe" -> observeGame(tokens);
            default -> System.out.println(
                    "Unknown command. Type help to see available commands."
            );
        }

        return false;
    }

    private boolean handleGameplayCommand(String[] tokens) {
        String command = tokens[0].toLowerCase(Locale.ROOT);

        switch (command) {

            case "help" -> {
                if (tokens.length == 1) {
                    printGameplayHelp();
                } else {
                    System.out.println("Usage: help");
                }
            }

            case "redraw" -> {
                if (tokens.length == 1) {
                    redrawBoard();
                } else {
                    System.out.println("Usage: redraw");
                }
            }

            case "move" -> makeMove(tokens);

            case "leave" -> leaveGame(tokens);

            case "resign" -> resignGame(tokens);

            case "quit" -> {
                if (tokens.length == 1) {
                    webSocket.close();
                    System.out.println("Goodbye!");
                    return true;
                }

                System.out.println("Usage: quit");
            }

            default -> System.out.println(
                    "Unknown gameplay command. Type help for commands."
            );
        }

        return false;
    }

    private void makeMove(String[] tokens) {

        if (tokens.length != 3 && tokens.length != 4) {
            System.out.println(
                    "Usage: move <start> <end> [promotion]"
            );
            return;
        }

        if (observing) {
            System.out.println("Observers cannot make moves.");
            return;
        }

        try {
            ChessPosition start = parsePosition(tokens[1]);
            ChessPosition end = parsePosition(tokens[2]);

// Check whether the pawn needs to be promoted
            ChessPiece piece = currentBoard.getPiece(start);

            if (piece != null && piece.getPieceType() == ChessPiece.PieceType.PAWN) {

                boolean promotionNeeded =
                        (piece.getTeamColor() == TeamColor.WHITE && end.getRow() == 8)
                                || (piece.getTeamColor() == TeamColor.BLACK && end.getRow() == 1);

                if (promotionNeeded && tokens.length == 3) {
                    System.out.println("Your pawn is reaching the opposite side of the board!");
                    System.out.println("You must choose a piece to promote it to.");
                    System.out.println("Add a third argument to your move command:");
                    System.out.println("  Q - Queen");
                    System.out.println("  R - Rook");
                    System.out.println("  B - Bishop");
                    System.out.println("  N - Knight");
                    System.out.println("Example: move c7 c8 Q");
                    return;
                }
            }

            ChessPiece.PieceType promotion = null;

            if (tokens.length == 4) {
                promotion = parsePromotion(tokens[3]);
            }

            ChessMove move = new ChessMove(
                    start,
                    end,
                    promotion
            );

            webSocket.sendCommand(
                    new MakeMoveCommand(
                            session.authToken(),
                            currentGameID,
                            move
                    )
            );

        } catch (IllegalArgumentException e) {
            System.out.println(e.getMessage());
        }
    }

    private ChessPosition parsePosition(String square) {

        if (!square.matches("(?i)[a-h][1-8]")) {
            throw new IllegalArgumentException(
                    "Invalid position. Use coordinates like e2 or e4."
            );
        }

        int column = Character.toLowerCase(square.charAt(0)) - 'a' + 1;
        int row = square.charAt(1) - '0';

        return new ChessPosition(row, column);
    }

    private ChessPiece.PieceType parsePromotion(String piece) {

        return switch (piece.toUpperCase(Locale.ROOT)) {
            case "Q", "QUEEN" -> ChessPiece.PieceType.QUEEN;
            case "R", "ROOK" -> ChessPiece.PieceType.ROOK;
            case "B", "BISHOP" -> ChessPiece.PieceType.BISHOP;
            case "N", "KNIGHT" -> ChessPiece.PieceType.KNIGHT;

            default -> throw new IllegalArgumentException(
                    "Promotion must be queen, rook, bishop, or knight."
            );
        };
    }

    private void leaveGame(String[] tokens) {

        if (tokens.length != 1) {
            System.out.println("Usage: leave");
            return;
        }

        try {
            webSocket.sendCommand(
                    new UserGameCommand(
                            UserGameCommand.CommandType.LEAVE,
                            session.authToken(),
                            currentGameID
                    )
            );

            webSocket.close();

            webSocket = null;
            currentGameID = null;
            currentBoard = null;
            observing = false;

            System.out.println("You left the game.");

        } catch (RuntimeException e) {
            System.out.println(
                    "Unable to leave game: " + e.getMessage()
            );
        }
    }

    private void resignGame(String[] tokens) {

        if (tokens.length != 1) {
            System.out.println("Usage: resign");
            return;
        }

        if (observing) {
            System.out.println("Observers cannot resign.");
            return;
        }

        webSocket.sendCommand(
                new UserGameCommand(
                        UserGameCommand.CommandType.RESIGN,
                        session.authToken(),
                        currentGameID
                )
        );

        System.out.println("Resignation submitted.");
    }

    private void register(String[] tokens) throws ServerException {
        if (session != null) {
            System.out.println("You are already signed in.");
            return;
        }
        if (tokens.length != 4) {
            System.out.println("Usage: register <username> <password> <email>");
            return;
        }

        session = facade.register(tokens[1], tokens[2], tokens[3]);
        System.out.println("Registered and signed in as " + session.username() + ".");
    }

    private void login(String[] tokens) throws ServerException {
        if (session != null) {
            System.out.println("You are already signed in.");
            return;
        }
        if (tokens.length != 3) {
            System.out.println("Usage: login <username> <password>");
            return;
        }

        session = facade.login(tokens[1], tokens[2]);
        System.out.println("Signed in as " + session.username() + ".");
    }

    private void logout(String[] tokens) throws ServerException {
        if (session == null) {
            listedGames = List.of();
            System.out.println("You are already signed out.");
            return;
        }

        if (tokens.length != 1) {
            System.out.println("Usage: logout");
            return;
        }

        facade.logout(session.authToken());
        session = null;
        System.out.println("Signed out.");
    }

    private void createGame(String gameName) throws ServerException {
        if (session == null) {
            System.out.println("Sign in to create a game.");
            return;
        }

        if (gameName.isBlank()) {
            System.out.println("Usage: create <game name>");
            return;
        }

        facade.createGame(session.authToken(), gameName);
        System.out.println("Created game: " + gameName);
    }

    private void listGames(String[] tokens) throws ServerException {
        if (session == null) {
            System.out.println("Sign in to list games.");
            return;
        }

        if (tokens.length != 1) {
            System.out.println("Usage: list");
            return;
        }

        listedGames = facade.listGames(session.authToken());

        if (listedGames.isEmpty()) {
            System.out.println("No games yet. Use create <game name> to start one.");
            return;
        }

        for (int index = 0; index < listedGames.size(); index++) {
            GameData game = listedGames.get(index);
            String white = game.whiteUsername() == null ? "Open" : game.whiteUsername();
            String black = game.blackUsername() == null ? "Open" : game.blackUsername();

            System.out.printf("%d. %s | White: %s | Black: %s%n",
                    index + 1, game.gameName(), white, black);
        }
    }

    private void joinGame(String[] tokens) throws ServerException {
        if (session == null) {
            System.out.println("Sign in to join a game.");
            return;
        }

        if (tokens.length != 3) {
            System.out.println("Usage: join <game number> <white|black>");
            return;
        }

        TeamColor color = switch (tokens[2].toLowerCase(Locale.ROOT)) {
            case "white" -> TeamColor.WHITE;
            case "black" -> TeamColor.BLACK;
            default -> throw new ServerException("Choose white or black.");
        };

        listedGames = facade.listGames(session.authToken());

        GameData game = selectListedGame(tokens[1]);
        facade.joinGame(session.authToken(), color.name(), game.gameID());

        System.out.println("Joined " + game.gameName() + " as "
                + color.name().toLowerCase(Locale.ROOT) + ".");
        connectToGame(game, color, false);
    }

    private void observeGame(String[] tokens) throws ServerException {
        if (session == null) {
            System.out.println("Sign in to observe a game.");
            return;
        }

        if (tokens.length != 2) {
            System.out.println("Usage: observe <game number>");
            return;
        }

        listedGames = facade.listGames(session.authToken());

        GameData game = selectListedGame(tokens[1]);

        System.out.println("Observing " + game.gameName() + ".");

        connectToGame(game, TeamColor.WHITE, true);
    }

    private void connectToGame(
            GameData game,
            TeamColor perspective,
            boolean isObserving) {

        playerColor = perspective;
        currentGameID = game.gameID();
        observing = isObserving;

        webSocket = new WebSocketCommunicator(8080, this);

        try {
            webSocket.connect();

            UserGameCommand command = new UserGameCommand(
                    UserGameCommand.CommandType.CONNECT,
                    session.authToken(),
                    game.gameID()
            );

            webSocket.sendCommand(command);

        } catch (RuntimeException e) {
            System.out.println(
                    "Unable to connect to game: " + e.getMessage()
            );

            webSocket = null;
            currentGameID = null;
        }
    }

    @Override
    public void notify(ServerMessage message) {

        if (message instanceof LoadGameMessage loadMessage) {

            currentBoard = loadMessage.getGame().getBoard();

            System.out.println("\nGame board updated:");
            redrawBoard();

        } else if (message instanceof ErrorMessage error) {

            System.out.println(error.getErrorMessage());

        } else if (message instanceof NotificationMessage notification) {

            System.out.println("\n" + notification.getMessage());
        }
    }

    private GameData selectListedGame(String input) throws ServerException {
        if (listedGames.isEmpty()) {
            throw new ServerException("Use list to see available game numbers.");
        }

        int gameNumber;
        try {
            gameNumber = Integer.parseInt(input);
        } catch (NumberFormatException ex) {
            throw new ServerException("Enter a game number from the list.");
        }

        if (gameNumber < 1 || gameNumber > listedGames.size()) {
            throw new ServerException("Choose a game number from your last list.");
        }

        return listedGames.get(gameNumber - 1);
    }

    private void printStartingBoard(TeamColor perspective) {
        ChessBoard board = new ChessBoard();
        board.resetBoard();
        System.out.print(BoardRenderer.render(board, perspective));
    }

    private void printGameplayHelp() {

        System.out.println("\nGameplay commands:");
        System.out.println("  move <start> <end> - make a chess move");
        System.out.println("  redraw - redraw the chessboard");
        System.out.println("  leave - leave the game");
        System.out.println("  resign - resign from the game");
        System.out.println("  help - show gameplay commands");
        System.out.println("  quit - exit the program");
    }

    private void redrawBoard() {
        if (currentBoard == null) {
            System.out.println("The game board has not been received yet.");
            return;
        }

        System.out.println("\nCurrent game board:");

        System.out.print(BoardRenderer.render(
                currentBoard,
                playerColor
        ));
    }

    private void printHelp() {
        System.out.println("Available commands:");

        if (session == null) {
            System.out.println("  register <username> <password> <email> - create an account");
            System.out.println("  login <username> <password> - sign in");
        } else {
            System.out.println("  create <game name> - create a game");
            System.out.println("  list - show available games");
            System.out.println("  join <game number> <white|black> - play a game");
            System.out.println(
                    "  observe <game number> - view a game"
            );
            System.out.println("  logout - sign out");
        }

        System.out.println("  help - show available commands");
        System.out.println("  quit - exit the program");
    }
}
