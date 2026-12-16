package dev.otectus.mcaactivities.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.block.ChessboardBlock;
import dev.otectus.mcaactivities.block.entity.ChessboardBlockEntity;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.game.chess.ChessPosition;
import dev.otectus.mcaactivities.core.game.chess.Square;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

/**
 * Renders live piece tokens and last-move highlights onto physical native Chessboard blocks.
 */
public final class ChessboardBlockEntityRenderer implements BlockEntityRenderer<ChessboardBlockEntity> {
    private static final ResourceLocation PIECES_TEX =
            ResourceLocation.fromNamespaceAndPath(McaActivitiesMod.MOD_ID, "textures/gui/chess_pieces.png");
    private static final ResourceLocation WHITE_TEX =
            ResourceLocation.fromNamespaceAndPath("minecraft", "textures/misc/white.png");

    private static final float BOARD_MIN = 2.5f / 16.0f;
    private static final float BOARD_SPAN = 11.0f / 16.0f;
    private static final float CELL = BOARD_SPAN / 8.0f;
    private static final float PIECE_Y = 0.159f;
    private static final float HIGHLIGHT_Y = 0.1575f;

    public ChessboardBlockEntityRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(ChessboardBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffers, int packedLight, int packedOverlay) {
        if (!ActivitiesConfig.CLIENT.renderPhysicalBoardPieces.get()) {
            return;
        }
        String fen = be.getFenSnapshot();
        if (fen == null || fen.isBlank()) {
            return;
        }
        final ChessPosition pos;
        try {
            pos = ChessPosition.fromFen(fen);
        } catch (IllegalArgumentException ignored) {
            return;
        }

        poseStack.pushPose();
        Direction facing = be.getBlockState().hasProperty(ChessboardBlock.FACING)
                ? be.getBlockState().getValue(ChessboardBlock.FACING)
                : Direction.NORTH;
        poseStack.translate(0.5, 0.0, 0.5);
        float rotDeg = switch (facing) {
            case SOUTH -> 180.0f;
            case WEST -> 90.0f;
            case EAST -> -90.0f;
            default -> 0.0f;
        };
        poseStack.mulPose(Axis.YP.rotationDegrees(rotDeg));
        poseStack.translate(-0.5, 0.0, -0.5);

        PoseStack.Pose pose = poseStack.last();
        Matrix4f mat = pose.pose();

        int lastFrom = be.getLastFrom();
        int lastTo = be.getLastTo();
        if (Square.isValid(lastFrom) || Square.isValid(lastTo)) {
            VertexConsumer hi = buffers.getBuffer(RenderType.entityTranslucent(WHITE_TEX));
            if (Square.isValid(lastFrom)) {
                drawHighlight(hi, pose, mat, lastFrom, packedLight);
            }
            if (Square.isValid(lastTo)) {
                drawHighlight(hi, pose, mat, lastTo, packedLight);
            }
        }

        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(PIECES_TEX));
        for (int sq = 0; sq < 64; sq++) {
            int code = pos.pieceAt(sq);
            if (code == ChessPosition.EMPTY) continue;

            int col = code >= ChessPosition.BP ? code - ChessPosition.BP : code - ChessPosition.WP;
            int row = code >= ChessPosition.BP ? 1 : 0;
            float u0 = col / 6.0f;
            float u1 = (col + 1) / 6.0f;
            float v0 = row * 0.5f;
            float v1 = v0 + 0.5f;

            int file = Square.file(sq);
            int rankFromTop = Square.rankFromTop(sq);
            float pad = CELL * 0.08f;
            float x0 = BOARD_MIN + file * CELL + pad;
            float x1 = BOARD_MIN + (file + 1) * CELL - pad;
            float z0 = BOARD_MIN + rankFromTop * CELL + pad;
            float z1 = BOARD_MIN + (rankFromTop + 1) * CELL - pad;

            vc.addVertex(mat, x0, PIECE_Y, z0).setColor(255, 255, 255, 255).setUv(u0, v0)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(pose, 0f, 1f, 0f);
            vc.addVertex(mat, x0, PIECE_Y, z1).setColor(255, 255, 255, 255).setUv(u0, v1)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(pose, 0f, 1f, 0f);
            vc.addVertex(mat, x1, PIECE_Y, z1).setColor(255, 255, 255, 255).setUv(u1, v1)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(pose, 0f, 1f, 0f);
            vc.addVertex(mat, x1, PIECE_Y, z0).setColor(255, 255, 255, 255).setUv(u1, v0)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packedLight).setNormal(pose, 0f, 1f, 0f);
        }

        poseStack.popPose();
    }

    private static void drawHighlight(VertexConsumer vc, PoseStack.Pose pose, Matrix4f mat, int sq, int light) {
        int file = Square.file(sq);
        int rank = Square.rankFromTop(sq);
        float x0 = BOARD_MIN + file * CELL;
        float x1 = x0 + CELL;
        float z0 = BOARD_MIN + rank * CELL;
        float z1 = z0 + CELL;
        vc.addVertex(mat, x0, HIGHLIGHT_Y, z0).setColor(230, 196, 84, 120).setUv(0f, 0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, 1f, 0f);
        vc.addVertex(mat, x0, HIGHLIGHT_Y, z1).setColor(230, 196, 84, 120).setUv(0f, 1f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, 1f, 0f);
        vc.addVertex(mat, x1, HIGHLIGHT_Y, z1).setColor(230, 196, 84, 120).setUv(1f, 1f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, 1f, 0f);
        vc.addVertex(mat, x1, HIGHLIGHT_Y, z0).setColor(230, 196, 84, 120).setUv(1f, 0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, 1f, 0f);
    }

    @Override
    public int getViewDistance() {
        return 32;
    }
}
