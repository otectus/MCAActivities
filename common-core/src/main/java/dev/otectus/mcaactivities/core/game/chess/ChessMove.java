package dev.otectus.mcaactivities.core.game.chess;

import java.util.Objects;

public record ChessMove(
        int from,
        int to,
        PieceType promotion,
        boolean capture,
        boolean enPassant,
        boolean castleKingSide,
        boolean castleQueenSide,
        boolean doublePawnPush
) {
    public String toUci() {
        String base = Square.toAlgebraic(from) + Square.toAlgebraic(to);
        return promotion == null ? base : base + promotion.lowerChar();
    }

    public boolean sameCoreMove(int otherFrom, int otherTo, PieceType otherPromo) {
        return from == otherFrom && to == otherTo && Objects.equals(promotion, otherPromo);
    }

    public boolean isCastling() {
        return castleKingSide || castleQueenSide;
    }
}
