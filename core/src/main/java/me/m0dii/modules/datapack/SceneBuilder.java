package me.m0dii.modules.datapack;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/** Turns structures and assembled jigsaw pieces into cubes for {@link IsoScene}. */
public final class SceneBuilder {
    private SceneBuilder() {
    }

    static boolean skipped(String name) {
        return name.startsWith("minecraft:air") || name.startsWith("minecraft:cave_air") || name.startsWith("minecraft:void_air")
                || name.startsWith("minecraft:structure_void");
    }

    /** @param jigsawRgb colour for jigsaw blocks, or negative to leave them out */
    public static List<IsoScene.Voxel> single(Structure structure, ToIntFunction<String> colour, int jigsawRgb) {
        List<IsoScene.Voxel> out = new ArrayList<>(structure.blocks().size());
        for (Structure.Block block : structure.blocks()) {
            String name = name(structure, block.state());
            if (skipped(name)) {
                continue;
            }
            if (name.startsWith("minecraft:jigsaw")) {
                if (jigsawRgb >= 0) {
                    out.add(new IsoScene.Voxel(block.x(), block.y(), block.z(), jigsawRgb));
                }
                continue;
            }
            out.add(new IsoScene.Voxel(block.x(), block.y(), block.z(), colour.applyAsInt(name), name));
        }
        return out;
    }

    public static List<IsoScene.Voxel> assembled(JigsawAssembler.Result result, ToIntFunction<String> colour, boolean byPiece) {
        List<IsoScene.Voxel> out = new ArrayList<>();
        for (JigsawAssembler.Piece piece : result.pieces()) {
            Structure structure = piece.structure();
            int pieceColour = Color.HSBtoRGB((piece.index() * 0.61803f) % 1f, 0.55f, 0.85f) & 0xFFFFFF;
            for (Structure.Block block : structure.blocks()) {
                String name = name(structure, block.state());
                if (skipped(name) || name.startsWith("minecraft:jigsaw")) {
                    continue;
                }
                int[] at = JigsawAssembler.turnedPosition(block.x(), block.z(), structure.size(), piece.turns());
                out.add(new IsoScene.Voxel(piece.x() + at[0], piece.y() + block.y(), piece.z() + at[1],
                        byPiece ? pieceColour : colour.applyAsInt(name), byPiece ? null : name));
            }
        }
        return out;
    }

    private static String name(Structure structure, int state) {
        return state >= 0 && state < structure.palette().size() ? structure.palette().get(state) : "minecraft:air";
    }
}
