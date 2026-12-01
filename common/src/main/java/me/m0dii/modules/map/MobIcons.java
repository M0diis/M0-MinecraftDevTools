package me.m0dii.modules.map;

import com.mojang.blaze3d.vertex.PoseStack;
import me.m0dii.M0DevTools;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Vector3f;

import java.util.*;

/**
 * Mob head icons, made from the mob's own model and texture: the front faces of its head, seen from the front.
 * That works for any mob, including resource pack textures and modded mobs.
 */
public final class MobIcons {
    /** Textures are looked up again after this many ticks (mobs can change their look). */
    private static final int TEXTURE_TICKS = 40;
    private static final int MAX_FACES = 64;
    private static final int PRECISION = 8;
    private static final Map<String, String> EYES = Map.of(
            "textures/entity/enderman/enderman.png", "textures/entity/enderman/enderman_eyes.png",
            "textures/entity/spider/spider.png", "textures/entity/spider/spider_eyes.png",
            "textures/entity/spider/cave_spider.png", "textures/entity/spider/spider_eyes.png");

    private record Face(float minX, float minY, float maxX, float maxY, float u0, float u1, float v0, float v1, float depth) {
    }

    private record Icon(List<Face> faces, float centerX, float centerY, float extent, boolean exact) {
    }

    private record Look(Identifier texture, boolean baby, int tick) {
    }

    /** Keyed by texture; icons seen while the mob was drawn in the world are exact. */
    private static final Map<Identifier, Icon> ICONS = new HashMap<>();
    private static final Map<Entity, Look> LOOKS = new WeakHashMap<>();
    private static final Set<Object> FAILED = new HashSet<>();

    private MobIcons() {
    }

    /**
     * Called while a mob is drawn in the world: only then is the renderer certain to hold the model that belongs
     * to the texture (baby and climate variants use different models).
     */
    public static <S extends LivingEntityRenderState> void observe(LivingEntityRenderer<?, S, ?> renderer, S state) {
        if (!MinimapModule.INSTANCE.wantsMobHeads() && !WorldMapModule.INSTANCE.wantsMobHeads()) {
            return;
        }
        try {
            Identifier texture = renderer.getTextureLocation(state);
            Icon known = ICONS.get(texture);
            if (known == null || !known.exact()) {
                ICONS.put(texture, build(renderer.getModel(), true));
            }
        } catch (RuntimeException e) {
            if (FAILED.add(renderer)) {
                M0DevTools.LOGGER.warn("No map icon for {}: {}", renderer.getClass().getSimpleName(), e.toString());
            }
        }
    }

    /** Draws the mob's head centred on the point; {@code false} when there is none, so a dot can be drawn instead. */
    static boolean draw(GuiGraphicsExtractor context, LivingEntity entity, int x, int y, int size, int frameColor) {
        Look look = look(entity);
        if (look == null) {
            return false;
        }
        Icon icon = ICONS.get(look.texture());
        if (icon == null && !look.baby()) {
            icon = guess(entity, look.texture());
        }
        if (icon == null || icon.faces().isEmpty() || icon.extent() <= 0) {
            return false;
        }
        float scale = size / icon.extent();
        context.pose().pushMatrix();
        context.pose().translate(x, y);
        context.pose().scale(scale / PRECISION, scale / PRECISION);
        blit(context, icon, look.texture());
        // Glowing eyes are a separate layer; without them these heads are just dark blobs.
        String eyes = EYES.get(look.texture().getPath());
        if (eyes != null) {
            blit(context, icon, Identifier.withDefaultNamespace(eyes));
        }
        context.pose().popMatrix();
        if (frameColor != 0) {
            int half = size / 2 + 1;
            context.outline(x - half, y - half, half * 2 + 1, half * 2 + 1, frameColor);
        }
        return true;
    }

    private static void blit(GuiGraphicsExtractor context, Icon icon, Identifier texture) {
        for (Face face : icon.faces()) {
            context.blit(texture,
                    Math.round((face.minX() - icon.centerX()) * PRECISION),
                    Math.round((face.minY() - icon.centerY()) * PRECISION),
                    Math.round((face.maxX() - icon.centerX()) * PRECISION),
                    Math.round((face.maxY() - icon.centerY()) * PRECISION),
                    face.u0(), face.u1(), face.v0(), face.v1());
        }
    }

    @SuppressWarnings("unchecked")
    private static Look look(LivingEntity entity) {
        Look cached = LOOKS.get(entity);
        if (cached != null && entity.tickCount - cached.tick() < TEXTURE_TICKS) {
            return cached;
        }
        EntityRenderer<? super LivingEntity, ?> renderer =
                Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity);
        if (!(renderer instanceof LivingEntityRenderer<?, ?, ?>) || FAILED.contains(renderer)) {
            return null;
        }
        try {
            var living = (LivingEntityRenderer<LivingEntity, LivingEntityRenderState, ?>) (Object) renderer;
            LivingEntityRenderState state = living.createRenderState(entity, 1.0f);
            Look look = new Look(living.getTextureLocation(state), state.isBaby, entity.tickCount);
            LOOKS.put(entity, look);
            return look;
        } catch (RuntimeException e) {
            FAILED.add(renderer);
            M0DevTools.LOGGER.warn("No map icon for {}: {}", renderer.getClass().getSimpleName(), e.toString());
            return null;
        }
    }

    /** For mobs not yet drawn in the world (behind you): the renderer's current model. Replaced once seen. */
    private static Icon guess(LivingEntity entity, Identifier texture) {
        EntityRenderer<?, ?> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity);
        if (!(renderer instanceof LivingEntityRenderer<?, ?, ?> living)) {
            return null;
        }
        try {
            Icon icon = build(living.getModel(), false);
            ICONS.put(texture, icon);
            return icon;
        } catch (RuntimeException e) {
            FAILED.add(renderer);
            return null;
        }
    }

    private record PathFace(String path, Face face) {
    }

    private static Icon build(Model<?> model, boolean exact) {
        // Rendering sets the pose again before every draw, so this does not disturb anything.
        model.resetPose();
        List<PathFace> found = new ArrayList<>();
        model.root().visit(new PoseStack(), (pose, path, index, cube) -> {
            for (ModelPart.Polygon polygon : cube.polygons) {
                if (pose.pose().transformDirection(new Vector3f(polygon.normal())).normalize().z() > -0.7f) {
                    continue; // not facing the front
                }
                float minX = Float.MAX_VALUE;
                float minY = Float.MAX_VALUE;
                float maxX = -Float.MAX_VALUE;
                float maxY = -Float.MAX_VALUE;
                float depth = 0;
                float topLeft = Float.MAX_VALUE;
                float bottomRight = -Float.MAX_VALUE;
                float u0 = 0;
                float v0 = 0;
                float u1 = 0;
                float v1 = 0;
                for (ModelPart.Vertex vertex : polygon.vertices()) {
                    Vector3f point = pose.pose().transformPosition(
                            new Vector3f(vertex.worldX(), vertex.worldY(), vertex.worldZ())).mul(16.0f);
                    minX = Math.min(minX, point.x());
                    minY = Math.min(minY, point.y());
                    maxX = Math.max(maxX, point.x());
                    maxY = Math.max(maxY, point.y());
                    depth += point.z() / polygon.vertices().length;
                    if (point.x() + point.y() < topLeft) {
                        topLeft = point.x() + point.y();
                        u0 = vertex.u();
                        v0 = vertex.v();
                    }
                    if (point.x() + point.y() > bottomRight) {
                        bottomRight = point.x() + point.y();
                        u1 = vertex.u();
                        v1 = vertex.v();
                    }
                }
                if (maxX - minX > 0.2f && maxY - minY > 0.2f) {
                    found.add(new PathFace(path, new Face(minX, minY, maxX, maxY, u0, u1, v0, v1, depth)));
                }
            }
        });

        List<Face> faces = headFaces(found);
        // Farthest first, so that snouts and horns end up on top.
        faces.sort(Comparator.comparingDouble(Face::depth).reversed());
        if (faces.size() > MAX_FACES) {
            faces = faces.subList(faces.size() - MAX_FACES, faces.size());
        }
        float minX = Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        for (Face face : faces) {
            minX = Math.min(minX, face.minX());
            minY = Math.min(minY, face.minY());
            maxX = Math.max(maxX, face.maxX());
            maxY = Math.max(maxY, face.maxY());
        }
        return new Icon(List.copyOf(faces), (minX + maxX) / 2, (minY + maxY) / 2,
                Math.max(maxX - minX, maxY - minY), exact);
    }

    /** The faces below the part called "head"; the whole body for mobs that are all one piece (slimes, fish). */
    private static List<Face> headFaces(List<PathFace> all) {
        for (java.util.function.Predicate<String> isHead : List.<java.util.function.Predicate<String>>of(
                "head"::equals, "head_parts"::equals, segment -> segment.contains("head"))) {
            List<Face> result = new ArrayList<>();
            for (PathFace candidate : all) {
                for (String segment : candidate.path().split("/")) {
                    if (isHead.test(segment)) {
                        result.add(candidate.face());
                        break;
                    }
                }
            }
            if (!result.isEmpty()) {
                return result;
            }
        }
        return new ArrayList<>(all.stream().map(PathFace::face).toList());
    }

    static void clear() {
        ICONS.clear();
        LOOKS.clear();
        FAILED.clear();
    }
}
