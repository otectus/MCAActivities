package dev.otectus.mcaactivities.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.client.gui.ActivitiesButton;
import dev.otectus.mcaactivities.client.gui.ActivitiesPalette;
import dev.otectus.mcaactivities.client.gui.ActivitiesTextures;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.game.GameStatus;
import dev.otectus.mcaactivities.core.game.chess.ChessMove;
import dev.otectus.mcaactivities.core.game.chess.ChessMoveGenerator;
import dev.otectus.mcaactivities.core.game.chess.ChessPosition;
import dev.otectus.mcaactivities.core.game.chess.PieceColor;
import dev.otectus.mcaactivities.core.game.chess.Square;
import dev.otectus.mcaactivities.network.ActivitiesNetwork;
import dev.otectus.mcaactivities.network.packets.C2SChessActionPacket;
import dev.otectus.mcaactivities.network.packets.S2COpenChessScreenPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Interactive medieval-fantasy 8x8 Chess screen supporting legal move hints,
 * keyboard navigation, promotion selection, draw claims/offers, spectators, and rematches.
 */
public final class ChessScreen extends Screen {
    private static final ResourceLocation PIECES_TEX =
            ResourceLocation.fromNamespaceAndPath(McaActivitiesMod.MOD_ID, "textures/gui/chess_pieces.png");
    private static final int SQ_SIZE = 22;
    private static final int BOARD_PX = SQ_SIZE * 8;
    private static final int PANEL_W = 342;
    private static final int PANEL_H = 228;

    private S2COpenChessScreenPacket state;
    private ChessPosition position;
    private int selectedSq = -1;
    private int cursorSq = Square.of(4, 6); // e2
    private final Map<Integer, ChessMove> legalTargets = new HashMap<>();
    private final Map<Integer, Boolean> promoTargets = new HashMap<>();
    private int pendingPromoFrom = -1;
    private int pendingPromoTo = -1;

    private ActivitiesButton offerDrawBtn;
    private ActivitiesButton claimDrawBtn;
    private ActivitiesButton resignBtn;
    private ActivitiesButton rematchBtn;

    public ChessScreen(S2COpenChessScreenPacket initial) {
        super(Component.translatable("gui.mcaactivities.chess.title"));
        this.state = initial;
        this.position = safePos(initial.fen());
        if (initial.awaitingPromotionChoice() && initial.promoFrom() >= 0 && initial.promoTo() >= 0) {
            this.pendingPromoFrom = initial.promoFrom();
            this.pendingPromoTo = initial.promoTo();
        }
    }

    public UUID matchId() {
        return state.matchId();
    }

    public void updateState(S2COpenChessScreenPacket next) {
        this.state = next;
        this.position = safePos(next.fen());
        this.selectedSq = -1;
        this.pendingPromoFrom = next.awaitingPromotionChoice() ? next.promoFrom() : -1;
        this.pendingPromoTo = next.awaitingPromotionChoice() ? next.promoTo() : -1;
        this.legalTargets.clear();
        this.promoTargets.clear();
        rebuildButtons();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        super.init();
        rebuildButtons();
    }

    private void rebuildButtons() {
        clearWidgets();
        int x0 = (this.width - PANEL_W) / 2;
        int y0 = (this.height - PANEL_H) / 2;
        int sideX = x0 + 206;

        boolean terminal = !GameStatus.ACTIVE.name().equals(state.status());
        boolean spectator = "SPECTATOR".equalsIgnoreCase(state.playerSide());

        if (pendingPromoFrom >= 0 && pendingPromoTo >= 0) {
            char[] promos = {'q', 'r', 'b', 'n'};
            String[] labels = {"Q", "R", "B", "N"};
            for (int i = 0; i < 4; i++) {
                final char ch = promos[i];
                addRenderableWidget(ActivitiesButton.plain(
                        x0 + 46 + i * 26, y0 + 100, 22, 22,
                        Component.literal(labels[i]), b -> {
                            int f = pendingPromoFrom;
                            int t = pendingPromoTo;
                            pendingPromoFrom = -1;
                            pendingPromoTo = -1;
                            sendMove(f, t, ch);
                        }));
            }
        }

        if (state.clockMissing() && !terminal && !spectator) {
            addRenderableWidget(ActivitiesButton.plain(
                    sideX, y0 + 128, 122, 18,
                    Component.translatable("gui.mcaactivities.chess.continue_untimed"),
                    b -> sendAction(C2SChessActionPacket.Action.CONTINUE_UNTIMED)));
        }

        Component drawLabel = state.opponentOfferedDraw()
                ? Component.translatable("gui.mcaactivities.chess.accept_draw")
                : Component.translatable("gui.mcaactivities.chess.offer_draw");
        offerDrawBtn = addRenderableWidget(ActivitiesButton.plain(
                sideX, y0 + 148, 122, 18,
                drawLabel, b -> sendAction(C2SChessActionPacket.Action.OFFER_OR_ACCEPT_DRAW)));
        offerDrawBtn.active = !terminal && !spectator;

        claimDrawBtn = addRenderableWidget(ActivitiesButton.plain(
                sideX, y0 + 168, 122, 18,
                Component.translatable("gui.mcaactivities.chess.claim_draw"),
                b -> sendAction(C2SChessActionPacket.Action.CLAIM_DRAW)));
        claimDrawBtn.active = !terminal && !spectator && state.canClaimDraw();

        resignBtn = addRenderableWidget(ActivitiesButton.withIcon(
                sideX, y0 + 188, 59, 18,
                Component.translatable("gui.mcaactivities.chess.resign"),
                ActivitiesTextures.Icon.FLAG_RESIGN,
                b -> sendAction(C2SChessActionPacket.Action.RESIGN)));
        resignBtn.active = !terminal && !spectator;

        rematchBtn = addRenderableWidget(ActivitiesButton.withIcon(
                sideX + 63, y0 + 188, 59, 18,
                Component.translatable("gui.mcaactivities.chess.rematch"),
                ActivitiesTextures.Icon.REMATCH,
                b -> sendAction(C2SChessActionPacket.Action.REMATCH)));
        rematchBtn.active = terminal && !spectator;
    }

    private void sendAction(C2SChessActionPacket.Action action) {
        ActivitiesNetwork.sendToServer(new C2SChessActionPacket(state.matchId(), action, -1, -1, '\0', state.revision()));
    }

    private void sendMove(int from, int to, char promo) {
        ActivitiesNetwork.sendToServer(new C2SChessActionPacket(
                state.matchId(), C2SChessActionPacket.Action.MOVE, from, to, promo, state.revision()));
    }

    private boolean isFlipped() {
        return "BLACK".equalsIgnoreCase(state.playerSide());
    }

    private boolean isMyTurn() {
        if (!GameStatus.ACTIVE.name().equals(state.status())) return false;
        String side = state.playerSide();
        if ("SPECTATOR".equalsIgnoreCase(side)) return false;
        if ("BOTH".equalsIgnoreCase(side)) return true;
        return ("WHITE".equalsIgnoreCase(side) && position.sideToMove() == PieceColor.WHITE)
                || ("BLACK".equalsIgnoreCase(side) && position.sideToMove() == PieceColor.BLACK);
    }

    private int displayRowColToSq(int row, int col) {
        int r = isFlipped() ? 7 - row : row;
        int f = isFlipped() ? 7 - col : col;
        return Square.of(f, r);
    }

    private int[] boardOrigin() {
        int x0 = (this.width - PANEL_W) / 2;
        int y0 = (this.height - PANEL_H) / 2;
        return new int[]{x0 + 18, y0 + 30};
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button != 0 || pendingPromoFrom >= 0) {
            return false;
        }
        int[] orig = boardOrigin();
        int bx = orig[0];
        int by = orig[1];
        if (mouseX >= bx && mouseX < bx + BOARD_PX && mouseY >= by && mouseY < by + BOARD_PX) {
            int col = (int) ((mouseX - bx) / SQ_SIZE);
            int row = (int) ((mouseY - by) / SQ_SIZE);
            int sq = displayRowColToSq(row, col);
            cursorSq = sq;
            activateSquare(sq);
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (pendingPromoFrom >= 0) {
            if (keyCode == InputConstants.KEY_ESCAPE) {
                pendingPromoFrom = -1;
                pendingPromoTo = -1;
                rebuildButtons();
                return true;
            }
            if (keyCode == InputConstants.KEY_Q) { finishPromo('q'); return true; }
            if (keyCode == InputConstants.KEY_R) { finishPromo('r'); return true; }
            if (keyCode == InputConstants.KEY_B) { finishPromo('b'); return true; }
            if (keyCode == InputConstants.KEY_N) { finishPromo('n'); return true; }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }

        int file = Square.file(cursorSq);
        int rank = Square.rankFromTop(cursorSq);
        int step = isFlipped() ? -1 : 1;
        if (keyCode == InputConstants.KEY_LEFT) {
            file = Math.max(0, Math.min(7, file - step));
            cursorSq = Square.of(file, rank);
            return true;
        }
        if (keyCode == InputConstants.KEY_RIGHT) {
            file = Math.max(0, Math.min(7, file + step));
            cursorSq = Square.of(file, rank);
            return true;
        }
        if (keyCode == InputConstants.KEY_UP) {
            rank = Math.max(0, Math.min(7, rank - step));
            cursorSq = Square.of(file, rank);
            return true;
        }
        if (keyCode == InputConstants.KEY_DOWN) {
            rank = Math.max(0, Math.min(7, rank + step));
            cursorSq = Square.of(file, rank);
            return true;
        }
        if (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_SPACE) {
            activateSquare(cursorSq);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void finishPromo(char ch) {
        int f = pendingPromoFrom;
        int t = pendingPromoTo;
        pendingPromoFrom = -1;
        pendingPromoTo = -1;
        sendMove(f, t, ch);
    }

    private void activateSquare(int sq) {
        if (!isMyTurn()) return;
        if (selectedSq >= 0 && legalTargets.containsKey(sq)) {
            if (Boolean.TRUE.equals(promoTargets.get(sq))) {
                pendingPromoFrom = selectedSq;
                pendingPromoTo = sq;
                rebuildButtons();
                return;
            }
            ChessMove move = legalTargets.get(sq);
            sendMove(move.from(), move.to(), '\0');
            return;
        }

        int piece = position.pieceAt(sq);
        boolean ownsPiece = piece != ChessPosition.EMPTY
                && ((position.sideToMove() == PieceColor.WHITE && piece <= ChessPosition.WK)
                || (position.sideToMove() == PieceColor.BLACK && piece >= ChessPosition.BP));
        if (ownsPiece) {
            selectedSq = sq;
            legalTargets.clear();
            promoTargets.clear();
            for (ChessMove m : ChessMoveGenerator.generateLegalMovesFrom(position, sq)) {
                legalTargets.putIfAbsent(m.to(), m);
                if (m.promotion() != null) {
                    promoTargets.put(m.to(), true);
                }
            }
        } else {
            selectedSq = -1;
            legalTargets.clear();
            promoTargets.clear();
        }
    }

    @Override
    public void renderBackground(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {}

    @Override
    public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        ActivitiesTextures.drawBackdropDim(gg, this.width, this.height);
        int x0 = (this.width - PANEL_W) / 2;
        int y0 = (this.height - PANEL_H) / 2;

        ActivitiesTextures.drawPanelFrame(gg, x0, y0, PANEL_W, PANEL_H);
        ActivitiesTextures.drawTitleBanner(gg, this.font, x0 + PANEL_W / 2, y0 - 11,
                PANEL_W - 28, this.title, ActivitiesTextures.Icon.CHESS);

        int[] orig = boardOrigin();
        int bx = orig[0];
        int by = orig[1];
        ActivitiesTextures.drawWoodFrame(gg, bx - 4, by - 4, BOARD_PX + 8, BOARD_PX + 8);
        RenderSystem.disableBlend();

        int whiteKingSq = position.kingSquare(PieceColor.WHITE);
        int blackKingSq = position.kingSquare(PieceColor.BLACK);
        int checkedKingSq = position.isInCheck(position.sideToMove())
                ? (position.sideToMove() == PieceColor.WHITE ? whiteKingSq : blackKingSq)
                : -1;
        boolean cb = ActivitiesConfig.CLIENT.colorBlindMoveIndicators.get();

        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                int sq = displayRowColToSq(r, c);
                int sx = bx + c * SQ_SIZE;
                int sy = by + r * SQ_SIZE;
                boolean light = Square.isLightSquare(sq);
                int fill = light ? 0xFFD9C39E : 0xFF7A5638;
                gg.fill(sx, sy, sx + SQ_SIZE, sy + SQ_SIZE, fill);

                if (sq == state.lastFrom() || sq == state.lastTo()) {
                    gg.fill(sx, sy, sx + SQ_SIZE, sy + SQ_SIZE, 0x55E8C86E);
                }
                if (sq == selectedSq) {
                    gg.renderOutline(sx + 1, sy + 1, SQ_SIZE - 2, SQ_SIZE - 2, ActivitiesPalette.AMBER_ACCENT);
                }
                if (sq == checkedKingSq) {
                    gg.renderOutline(sx, sy, SQ_SIZE, SQ_SIZE, 0xFFE84848);
                }
                if (sq == cursorSq) {
                    gg.renderOutline(sx + 2, sy + 2, SQ_SIZE - 4, SQ_SIZE - 4, ActivitiesPalette.GOLD_HIGHLIGHT);
                }

                int code = position.pieceAt(sq);
                if (code != ChessPosition.EMPTY) {
                    int colIdx = code >= ChessPosition.BP ? code - ChessPosition.BP : code - ChessPosition.WP;
                    int rowIdx = code >= ChessPosition.BP ? 1 : 0;
                    gg.blit(PIECES_TEX, sx + 1, sy + 1, SQ_SIZE - 2, SQ_SIZE - 2,
                            colIdx * 32.0f, rowIdx * 32.0f, 32, 32, 192, 64);
                }

                ChessMove legal = legalTargets.get(sq);
                if (legal != null) {
                    if (legal.capture() || position.pieceAt(sq) != ChessPosition.EMPTY) {
                        gg.renderOutline(sx + 2, sy + 2, SQ_SIZE - 4, SQ_SIZE - 4, 0xFFD9534F);
                        if (cb) {
                            gg.drawString(this.font, "x", sx + SQ_SIZE - 7, sy + 1, 0xFFD9534F, false);
                        }
                    } else {
                        int cx = sx + SQ_SIZE / 2 - 2;
                        int cy = sy + SQ_SIZE / 2 - 2;
                        gg.fill(cx, cy, cx + 4, cy + 4, 0xAA2F6E3E);
                        if (cb) {
                            gg.renderOutline(cx - 1, cy - 1, 6, 6, 0xFFFFFFFF);
                        }
                    }
                }
            }
        }

        // File & Rank coordinates around the board
        for (int i = 0; i < 8; i++) {
            char fileCh = (char) ('a' + (isFlipped() ? 7 - i : i));
            char rankCh = (char) ('1' + (isFlipped() ? i : 7 - i));
            gg.drawString(this.font, String.valueOf(fileCh), bx + i * SQ_SIZE + 8, by + BOARD_PX + 3, 0xFFCCB896, false);
            gg.drawString(this.font, String.valueOf(rankCh), bx - 9, by + i * SQ_SIZE + 7, 0xFFCCB896, false);
        }

        // Sidebar: players, paired clock, difficulty/practice badge, status, and SAN move history
        int sideX = x0 + 206;
        String bClock = state.clockPaired() ? " [" + fmtClock(state.blackClockMs()) + "]" : "";
        String wClock = state.clockPaired() ? " [" + fmtClock(state.whiteClockMs()) + "]" : "";
        ActivitiesTextures.drawFitted(gg, this.font, Component.translatable("gui.mcaactivities.chess.black", state.blackName() + bClock),
                sideX, y0 + 22, 124, ActivitiesPalette.TEXT_SECONDARY, true);
        ActivitiesTextures.drawFitted(gg, this.font, Component.translatable("gui.mcaactivities.chess.white", state.whiteName() + wClock),
                sideX, y0 + 34, 124, ActivitiesPalette.TEXT_PRIMARY, true);

        String turnName = position.sideToMove() == PieceColor.WHITE ? state.whiteName() : state.blackName();
        String badge = state.practiceMatch()
                ? " " + Component.translatable("gui.mcaactivities.chess.practice_badge").getString()
                : (!state.difficultyLabel().isBlank() ? " [" + state.difficultyLabel() + "]" : "");
        ActivitiesTextures.drawFitted(gg, this.font, Component.literal(
                        Component.translatable("gui.mcaactivities.chess.turn", turnName).getString() + badge),
                sideX, y0 + 47, 124, isMyTurn() ? ActivitiesPalette.POSITIVE_GREEN : ActivitiesPalette.AMBER_ACCENT, true);

        if (state.clockMissing()) {
            ActivitiesTextures.drawFitted(gg, this.font, Component.translatable("gui.mcaactivities.chess.clock_missing"),
                    sideX, y0 + 59, 124, ActivitiesPalette.ALERT_RED, true);
        } else if (checkedKingSq >= 0) {
            gg.drawString(this.font, Component.translatable("gui.mcaactivities.chess.check"),
                    sideX, y0 + 59, ActivitiesPalette.ALERT_RED, true);
        } else if (!GameStatus.ACTIVE.name().equals(state.status())) {
            Component outcome = state.winnerName().isBlank()
                    ? Component.literal(state.endReason())
                    : Component.translatable("gui.mcaactivities.chess.winner", state.winnerName());
            ActivitiesTextures.drawFitted(gg, this.font, outcome,
                    sideX, y0 + 59, 124, ActivitiesPalette.POSITIVE_GREEN, true);
        }

        // SAN Move history box
        ActivitiesTextures.drawDarkWell(gg, sideX, y0 + 76, 122, 68);
        RenderSystem.disableBlend();
        List<String> sans = state.sanHistory();
        int pairs = (sans.size() + 1) / 2;
        int startPair = Math.max(0, pairs - 6);
        int hy = y0 + 81;
        for (int p = startPair; p < pairs; p++) {
            int iW = p * 2;
            String wSan = sans.get(iW);
            String bSan = (iW + 1 < sans.size()) ? sans.get(iW + 1) : "";
            String line = (p + 1) + ". " + wSan + (bSan.isEmpty() ? "" : " " + bSan);
            ActivitiesTextures.drawFitted(gg, this.font, Component.literal(line),
                    sideX + 5, hy, 112, ActivitiesPalette.TEXT_PRIMARY, false);
            hy += 10;
        }

        if (pendingPromoFrom >= 0) {
            ActivitiesTextures.drawPanelFrame(gg, x0 + 38, y0 + 80, 120, 50);
            RenderSystem.disableBlend();
            gg.drawString(this.font, Component.translatable("gui.mcaactivities.chess.promote"),
                    x0 + 46, y0 + 88, ActivitiesPalette.TITLE_GOLD, true);
        }

        super.render(gg, mouseX, mouseY, partialTick);
    }

    private static String fmtClock(long ms) {
        long sec = Math.max(0L, (ms + 999L) / 1000L);
        return String.format("%d:%02d", sec / 60L, sec % 60L);
    }

    private static ChessPosition safePos(String fen) {
        try {
            return ChessPosition.fromFen(fen);
        } catch (IllegalArgumentException e) {
            return ChessPosition.standard();
        }
    }
}
