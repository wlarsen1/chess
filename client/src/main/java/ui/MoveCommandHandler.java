
package ui;

import chess.ChessBoard;
import chess.ChessGame.TeamColor;
import chess.ChessMove;
import chess.ChessPiece;
import chess.ChessPosition;
import client.WebSocketCommunicator;
import websocket.commands.MakeMoveCommand;

import java.util.Locale;

public class MoveCommandHandler {

    private final WebSocketCommunicator webSocket;
    private final String authToken;
    private final Integer gameID;
    private final ChessBoard currentBoard;
    private final boolean observing;

    public MoveCommandHandler(
            WebSocketCommunicator webSocket,
            String authToken,
            Integer gameID,
            ChessBoard currentBoard,
            boolean observing) {

        this.webSocket = webSocket;
        this.authToken = authToken;
        this.gameID = gameID;
        this.currentBoard = currentBoard;
        this.observing = observing;
    }

    public void makeMove(String[] tokens) {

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

            ChessPiece piece = currentBoard == null
                    ? null : currentBoard.getPiece(start);

            if (piece != null
                    && piece.getPieceType() == ChessPiece.PieceType.PAWN) {

                boolean promotionNeeded =
                        (piece.getTeamColor() == TeamColor.WHITE
                                && end.getRow() == 8)
                                || (piece.getTeamColor() == TeamColor.BLACK
                                && end.getRow() == 1);

                if (promotionNeeded && tokens.length == 3) {
                    System.out.println(
                            "Your pawn is reaching the opposite side of the board!"
                    );
                    System.out.println(
                            "You must choose a piece to promote it to."
                    );
                    System.out.println(
                            "Add a third argument to your move command:"
                    );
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
                            authToken,
                            gameID,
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
}

