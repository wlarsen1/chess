
package ui;

import chess.ChessBoard;
import chess.ChessGame.TeamColor;
import chess.ChessPiece;
import chess.ChessPosition;
import chess.ChessMove;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static ui.EscapeSequences.*;

public class BoardRenderer {

    public static String render(ChessBoard board, TeamColor perspective) {
        return render(board, perspective, null, List.of());
    }

    public static String render(
            ChessBoard board,
            TeamColor perspective,
            ChessPosition selectedPosition,
            Collection<ChessMove> legalMoves) {

        boolean flipped = perspective == TeamColor.BLACK;

        Set<ChessPosition> legalDestinations = new HashSet<>();

        if (legalMoves != null) {
            for (ChessMove move : legalMoves) {
                legalDestinations.add(move.getEndPosition());
            }
        }

        String files = flipped
                ? "    h  g  f  e  d  c  b  a"
                : "    a  b  c  d  e  f  g  h";

        StringBuilder output = new StringBuilder();
        output.append(files).append('\n');

        for (int displayRow = 0; displayRow < 8; displayRow++) {

            int rank = flipped ? displayRow + 1 : 8 - displayRow;

            output.append(' ').append(rank).append(' ');

            for (int displayCol = 0; displayCol < 8; displayCol++) {

                int file = flipped
                        ? 8 - displayCol
                        : displayCol + 1;

                ChessPosition position =
                        new ChessPosition(rank, file);

                ChessPiece piece = board.getPiece(position);

                appendSquare(
                        output,
                        position,
                        piece,
                        selectedPosition,
                        legalDestinations
                );
            }

            output.append(' ').append(rank).append('\n');
        }

        return output.append(files).append('\n').toString();
    }



    private static void appendSquare(
            StringBuilder output,
            ChessPosition position,
            ChessPiece piece,
            ChessPosition selectedPosition,
            Set<ChessPosition> legalDestinations) {

        boolean lightSquare =
                (position.getRow() + position.getColumn()) % 2 != 0;

        boolean selected = position.equals(selectedPosition);
        boolean legalMove = legalDestinations.contains(position);

        // Set the square's background color.
        if (selected) {
            output.append(
                    lightSquare
                            ? SET_BG_COLOR_YELLOW
                            : SET_BG_COLOR_DARK_YELLOW
            );
        } else if (legalMove) {
            output.append(
                    lightSquare
                            ? SET_BG_COLOR_GREEN
                            : SET_BG_COLOR_DARK_GREEN
            );
        } else {
            output.append(
                    lightSquare
                            ? SET_BG_COLOR_WHITE
                            : SET_BG_COLOR_DARK_GREY
            );
        }

        // Display the piece on top of the background.
        if (piece == null) {
            output.append("   ");
        } else {
            boolean white = piece.getTeamColor() == TeamColor.WHITE;

            output.append(
                    white
                            ? SET_TEXT_COLOR_RED
                            : SET_TEXT_COLOR_BLUE
            );

            output.append(' ')
                    .append(pieceLetter(piece))
                    .append(' ');
        }

        output.append(RESET_TEXT_COLOR)
                .append(RESET_BG_COLOR);
    }



    private static char pieceLetter(ChessPiece piece) {
        return switch (piece.getPieceType()) {
            case KING -> 'K';
            case QUEEN -> 'Q';
            case BISHOP -> 'B';
            case KNIGHT -> 'N';
            case ROOK -> 'R';
            case PAWN -> 'P';
        };
    }


}

