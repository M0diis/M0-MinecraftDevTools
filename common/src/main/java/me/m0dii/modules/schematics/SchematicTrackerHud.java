package me.m0dii.modules.schematics;

import me.m0dii.modules.schematics.verify.SchematicVerifier;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A small panel for the loaded schematic: how much of it is built, the first layer still to do, and the materials
 * that are missing. It reads what the checker has found, so it costs nothing while nothing is loaded.
 */
public final class SchematicTrackerHud {
    private static final int ROWS = 6;
    private static final int REFRESH_TICKS = 20;

    private static List<String> lines = List.of();
    private static int age;

    private SchematicTrackerHud() {
    }

    static void render(GuiGraphicsExtractor context, DeltaTracker delta) {
        Minecraft client = Minecraft.getInstance();
        if (!me.m0dii.utils.ModConfig.schematicShowTracker || !SchematicModule.INSTANCE.isEnabled()
                || SchematicSession.placement() == null || client.player == null
                || client.gui.screen() instanceof SchematicToolsScreen) {
            return;
        }
        if (age-- <= 0) {
            age = REFRESH_TICKS;
            lines = build();
        }
        if (lines.isEmpty()) {
            return;
        }
        float scale = 0.75f;
        int lineHeight = 10;
        int width = 0;
        for (String line : lines) {
            width = Math.max(width, client.font.width(line));
        }
        int x = Math.round((client.getWindow().getGuiScaledWidth() / scale) - width - 8 / scale);
        int y = Math.round(40 / scale);
        context.pose().pushMatrix();
        context.pose().scale(scale, scale);
        context.fill(x - 3, y - 3, x + width + 3, y + lines.size() * lineHeight + 1, 0x88000000);
        for (int i = 0; i < lines.size(); i++) {
            context.text(client.font, lines.get(i), x, y + i * lineHeight, i == 0 ? 0xFFFFFFFF : 0xFFC9D1E0);
        }
        context.pose().popMatrix();
    }

    static List<String> build() {
        SchematicSession.Placement placement = SchematicSession.placement();
        List<String> result = new ArrayList<>();
        if (placement == null) {
            return result;
        }
        SchematicVerifier.Report report = SchematicSession.verification();
        if (report == null) {
            SchematicSession.requestVerify();
            result.add(placement.file() + ": checking…");
            return result;
        }
        double running = SchematicSession.verifyProgress();
        result.add(String.format(Locale.ROOT, "%s  %.1f%%%s", placement.file(), report.progress() * 100,
                running >= 0 ? String.format(Locale.ROOT, " (checking %.0f%%)", running * 100) : ""));
        int unfinished = report.firstUnfinishedLayer();
        if (unfinished >= 0) {
            result.add("next: layer " + (unfinished + 1) + " of " + report.layerTotal().length + ", "
                    + (report.missing() + report.wrong()) + " to fix");
        } else if (report.complete()) {
            result.add("every block is in place");
        }
        List<SchematicSession.Material> missing = SchematicSession.materials().stream()
                .filter(material -> material.missing() > 0).limit(ROWS).toList();
        for (SchematicSession.Material material : missing) {
            result.add(" " + material.missing() + " " + material.item().getDefaultInstance().getHoverName().getString());
        }
        return result;
    }
}
