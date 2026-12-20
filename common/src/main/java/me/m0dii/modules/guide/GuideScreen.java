package me.m0dii.modules.guide;

import com.google.gson.Gson;
import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.ModInfo;
import me.m0dii.gui.theme.MinGuiSize;
import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import me.m0dii.gui.theme.ThemedScreen;
import me.m0dii.modules.Module;
import me.m0dii.modules.clickgui.ModuleBrowserScreen;
import me.m0dii.modules.clickgui.ModuleRegistry;
import me.m0dii.modules.macros.gui.MacroWorkbenchScreen;
import me.m0dii.utils.ModText;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The in-game tutorial: topics on the left, the picked one on the right. A topic can show pictures of the screens it
 * is about, with numbered parts that explain themselves, and has buttons that open the real thing.
 */
public class GuideScreen extends Screen implements ThemedScreen, MinGuiSize {
    /** A button under a topic. {@code run} is {@code modules}, {@code tab:X}, {@code module:id} or {@code screen:id}. */
    public record Action(String label, String run) {
    }

    /** A part of a picture, in the picture file's pixels: {@code [x, y, width, height]}. */
    public record Spot(int[] rect, String title, String text) {
    }

    /** {@code image} is a file in {@code textures/guide}; {@code crop} is the part of it that is shown. */
    public record Shot(String image, int[] crop, List<Spot> spots) {
        public Identifier texture() {
            return Identifier.fromNamespaceAndPath("m0-dev-tools", "textures/guide/" + image + ".png");
        }
    }

    public record Topic(String id, String title, List<String> body, @Nullable List<Action> actions,
                        @Nullable List<Shot> shots) {
    }

    /** One marked part, numbered through all pictures of the topic. */
    private record Step(Shot shot, Spot spot) {
    }

    private record Area(int x, int y, int width, int height) {
        boolean contains(double px, double py) {
            return px >= x && px < x + width && py >= y && py < y + height;
        }
    }

    /** The size every picture file has. */
    private static final int SHOT_W = 1280;
    private static final int SHOT_H = 720;
    private static final Pattern KEY = Pattern.compile("\\{key:([^}]+)}");
    private static final int ROW_H = 15;
    private static final int TOP = 46;
    private static final int LINE_H = 10;
    private static final int DIM_OUTSIDE = 0x66000000;
    private static final List<Topic> TOPICS = load();
    private static String lastTopic = "getting_started";

    private final @Nullable Screen parent;
    private List<Topic> shown = TOPICS;
    private Topic topic;
    private List<Step> steps = List.of();
    private int step;
    private boolean zoomed;
    private int listScroll;
    private int scroll;
    private int contentHeight;
    private String search = "";
    private EditBox searchBox;
    private final List<Button> buttons = new ArrayList<>();
    /** Where the picture and its step arrows were drawn in this frame. */
    private @Nullable Area picture;
    private @Nullable Area back;
    private @Nullable Area next;

    public GuideScreen(@Nullable Screen parent) {
        super(Component.literal("Guide"));
        this.parent = parent;
        this.topic = TOPICS.stream().filter(t -> t.id().equals(lastTopic)).findFirst().orElse(TOPICS.getFirst());
    }

    private static List<Topic> load() {
        try (InputStream in = GuideScreen.class.getResourceAsStream("/assets/m0-dev-tools/guide.json")) {
            if (in != null) {
                try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                    return List.of(new Gson().fromJson(reader, Topic[].class));
                }
            }
        } catch (IOException | RuntimeException e) {
            ModInfo.LOGGER.warn("Could not read the guide: {}", e.getMessage());
        }
        return List.of(new Topic("getting_started", "Guide", List.of("The guide text is missing."), null, null));
    }

    public static List<Topic> topics() {
        return TOPICS;
    }

    public String topicId() {
        return topic.id();
    }

    @Override
    public int minGuiWidth() {
        return 480;
    }

    @Override
    public int minGuiHeight() {
        return 270;
    }

    private int listWidth() {
        return Math.clamp(this.width / 4, 108, 150);
    }

    private int textLeft() {
        return 12 + listWidth() + 12;
    }

    private int textWidth() {
        return Math.min(this.width - textLeft() - 18, 520);
    }

    private int textBottom() {
        return this.height - 48;
    }

    private int listRows() {
        return Math.max(1, (this.height - TOP - 12) / ROW_H);
    }

    @Override
    protected void init() {
        searchBox = new EditBox(this.font, 12, 22, listWidth(), 18, Component.literal("Search the guide"));
        searchBox.setHint(Component.literal("Search the guide"));
        searchBox.setValue(search);
        searchBox.setResponder(this::filter);
        this.addRenderableWidget(searchBox);
        this.setFocused(searchBox);
        buttons.clear();
        int keepStep = step;
        show(topic);
        step = Math.clamp(keepStep, 0, Math.max(0, steps.size() - 1));
        zoom(zoomed);
        listScroll = Math.clamp(shown.indexOf(topic) - listRows() / 2, 0, Math.max(0, shown.size() - listRows()));
    }

    private void filter(String text) {
        search = text;
        String needle = text.strip().toLowerCase(Locale.ROOT);
        shown = TOPICS.stream().filter(t -> searchable(t).contains(needle)).toList();
        listScroll = 0;
        if (!shown.isEmpty() && !shown.contains(topic)) {
            show(shown.getFirst());
        }
    }

    private static String searchable(Topic t) {
        StringBuilder text = new StringBuilder(t.title()).append(' ').append(String.join(" ", t.body()));
        if (t.shots() != null) {
            t.shots().forEach(shot -> shot.spots()
                    .forEach(spot -> text.append(' ').append(spot.title()).append(' ').append(spot.text())));
        }
        return text.toString().toLowerCase(Locale.ROOT);
    }

    public void show(String id) {
        TOPICS.stream().filter(t -> t.id().equals(id)).findFirst().ifPresent(this::show);
    }

    private void show(Topic picked) {
        topic = picked;
        lastTopic = picked.id();
        scroll = 0;
        step = 0;
        List<Step> all = new ArrayList<>();
        if (picked.shots() != null) {
            picked.shots().forEach(shot -> shot.spots().forEach(spot -> all.add(new Step(shot, spot))));
        }
        steps = all;

        buttons.forEach(this::removeWidget);
        buttons.clear();
        int x = textLeft();
        for (Action action : picked.actions() == null ? List.<Action>of() : picked.actions()) {
            int width = this.font.width(action.label()) + 16;
            button(action.label(), x, width, () -> run(action.run()));
            x += width + 4;
        }
        if (TOPICS.indexOf(picked) + 1 < TOPICS.size()) {
            button("Next topic ›", this.width - 88, 76, () -> step(1));
        }
    }

    private void button(String label, int x, int width, Runnable action) {
        buttons.add(this.addRenderableWidget(Button.builder(Component.literal(label), pressed -> action.run())
                .bounds(x, this.height - 40, width, 20)
                .build()));
    }

    /** Shows the picture of the current step over the whole window, or goes back to the topic. */
    public void zoom(boolean on) {
        zoomed = on && !steps.isEmpty();
        searchBox.visible = !zoomed;
        buttons.forEach(button -> button.visible = !zoomed);
        this.setFocused(zoomed ? null : searchBox);
    }

    private void select(int index) {
        if (!steps.isEmpty()) {
            step = Math.floorMod(index, steps.size());
        }
    }

    /** Puts the keys the player really has bound in place of {@code {key:...}}. */
    private String withKeys(String text) {
        Matcher matcher = KEY.matcher(text);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String name = Arrays.stream(this.minecraft.options.keyMappings)
                    .filter(mapping -> mapping.getName().equals(matcher.group(1)))
                    .findFirst()
                    .filter(mapping -> !mapping.isUnbound())
                    .map(mapping -> mapping.getTranslatedKeyMessage().getString())
                    .orElse("(no key set)");
            matcher.appendReplacement(out, Matcher.quoteReplacement("\u00a7a" + name + "\u00a7r"));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private List<FormattedCharSequence> wrap(String text, int width, int color) {
        // Commands and their arguments stand out, as they do in the mod's chat messages.
        return this.font.split(ModText.highlight(withKeys(text), color & 0xFFFFFF), width);
    }

    private void run(String run) {
        int colon = run.indexOf(':');
        String kind = colon < 0 ? run : run.substring(0, colon);
        String value = run.substring(colon + 1);
        Module module = ModuleRegistry.allModules().stream().filter(m -> m.getId().equals(value)).findFirst().orElse(null);
        switch (kind) {
            case "modules" -> this.minecraft.gui.setScreen(new ModuleBrowserScreen(this));
            case "module" -> this.minecraft.gui.setScreen(new ModuleBrowserScreen(this, module));
            case "tab" -> this.minecraft.gui.setScreen(
                    MacroWorkbenchScreen.create(this, MacroWorkbenchScreen.Tab.valueOf(value)));
            case "screen" -> {
                if (module != null && module.screen() != null) {
                    this.minecraft.gui.setScreen(module.screen().apply(this));
                }
            }
            default -> ModInfo.LOGGER.warn("Unknown guide action {}", run);
        }
    }

    private void step(int by) {
        if (shown.isEmpty()) {
            return;
        }
        int index = Math.clamp(shown.indexOf(topic) + by, 0, shown.size() - 1);
        show(shown.get(index));
        listScroll = Math.clamp(listScroll, Math.max(0, index - listRows() + 1), index);
    }

    // ---- rendering -------------------------------------------------------------------------------------------

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, Theme.SCRIM);
        picture = null;
        back = null;
        next = null;
        if (zoomed) {
            renderZoomed(context, mouseX, mouseY);
        } else {
            context.text(this.font, "Guide", 12, 8, Theme.TEXT, false);
            renderTopics(context, mouseX, mouseY);
            renderTopic(context, mouseX, mouseY);
        }
        super.extractRenderState(context, mouseX, mouseY, delta);
    }

    private void renderTopics(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        ThemeDraw.card(context, 10, TOP - 2, listWidth() + 4, listRows() * ROW_H + 4);
        for (int i = 0; i < listRows() && i + listScroll < shown.size(); i++) {
            Topic entry = shown.get(i + listScroll);
            int y = TOP + i * ROW_H;
            boolean hover = mouseX >= 12 && mouseX < 12 + listWidth() && mouseY >= y && mouseY < y + ROW_H;
            if (entry == topic || hover) {
                context.fill(12, y, 12 + listWidth(), y + ROW_H, entry == topic ? Theme.ACCENT : Theme.SURFACE_HOVER);
            }
            context.text(this.font, ThemeDraw.fit(this.font, entry.title(), listWidth() - 8), 16, y + 4,
                    Theme.TEXT, false);
        }
    }

    private void renderTopic(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        int left = textLeft();
        int width = textWidth();
        int viewHeight = textBottom() - TOP;
        ThemeDraw.card(context, left - 6, 20, width + 12, textBottom() - 18);
        context.text(this.font, topic.title(), left, 28, Theme.ACCENT_TEXT, false);
        scroll = Math.clamp(scroll, 0, Math.max(0, contentHeight - viewHeight));
        context.enableScissor(left - 4, TOP - 2, left + width + 4, textBottom());
        int y = TOP - scroll;
        if (!steps.isEmpty()) {
            Step current = steps.get(step);
            // Room is left below the picture for the step row and a line or two of its explanation.
            Area area = fit(current.shot(), left, y, width, Math.max(60, viewHeight - 40));
            boolean visible = mouseY >= TOP && mouseY < textBottom();
            int hovered = visible ? stepAt(current.shot(), area, mouseX, mouseY) : -1;
            drawShot(context, current.shot(), area, hovered >= 0 ? hovered : step);
            picture = area;
            y += area.height() + 4;
            y = renderStep(context, hovered >= 0 ? hovered : step, left, y, width, mouseX, mouseY);
            context.text(this.font, ThemeDraw.fit(this.font, "Click the picture to enlarge · ← → step through", width),
                    left, y + 2, Theme.TEXT_DIM, false);
            y += 16;
            context.fill(left, y - 3, left + width, y - 2, Theme.BORDER);
            y += 3;
        }
        for (String paragraph : topic.body()) {
            for (FormattedCharSequence line : wrap(paragraph, width, Theme.TEXT_MUTED)) {
                context.text(this.font, line, left, y, Theme.TEXT_MUTED, false);
                y += LINE_H;
            }
            y += 5;
        }
        context.disableScissor();
        contentHeight = y + scroll - TOP;
        if (contentHeight > viewHeight) {
            String more = scroll < contentHeight - viewHeight ? "scroll for more ↓" : "↑";
            context.text(this.font, more, left + width - this.font.width(more), 28, Theme.TEXT_DIM, false);
        }
    }

    private void renderZoomed(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        Shot shot = steps.get(step).shot();
        int captionHeight = 40;
        Area area = fit(shot, 8, 8, this.width - 16, this.height - 16 - captionHeight);
        int hovered = stepAt(shot, area, mouseX, mouseY);
        drawShot(context, shot, area, hovered >= 0 ? hovered : step);
        picture = area;
        renderStep(context, hovered >= 0 ? hovered : step, 12, area.y() + area.height() + 5, this.width - 24,
                mouseX, mouseY);
    }

    /** The "‹ 2/5 · Title ›" row and the explanation below it; returns where the next thing goes. */
    private int renderStep(GuiGraphicsExtractor context, int index, int x, int y, int width, int mouseX, int mouseY) {
        Step current = steps.get(index);
        back = new Area(x, y, 14, 12);
        next = new Area(x + 18, y, 14, 12);
        for (Area arrow : List.of(back, next)) {
            ThemeDraw.box(context, arrow.x(), arrow.y(), arrow.width(), arrow.height(),
                    arrow.contains(mouseX, mouseY) ? Theme.SURFACE_HOVER : Theme.SURFACE_PRESSED);
        }
        context.text(this.font, "‹", x + 5, y + 2, Theme.TEXT, false);
        context.text(this.font, "›", x + 23, y + 2, Theme.TEXT, false);
        String title = (index + 1) + "/" + steps.size() + " · " + current.spot().title();
        context.text(this.font, ThemeDraw.fit(this.font, title, width - 40), x + 38, y + 2, Theme.ACCENT_TEXT, false);
        y += 15;
        for (FormattedCharSequence line : wrap(current.spot().text(), width, Theme.TEXT)) {
            context.text(this.font, line, x, y, Theme.TEXT, false);
            y += LINE_H;
        }
        return y;
    }

    private static Area fit(Shot shot, int x, int y, int maxWidth, int maxHeight) {
        double scale = Math.min(maxWidth / (double) shot.crop()[2], maxHeight / (double) shot.crop()[3]);
        int width = (int) (shot.crop()[2] * scale);
        int height = (int) (shot.crop()[3] * scale);
        return new Area(x + (maxWidth - width) / 2, y, width, height);
    }

    /** Where a part of the picture file lands on screen. */
    private static Area onScreen(Shot shot, Area area, int[] rect) {
        double scale = area.width() / (double) shot.crop()[2];
        return new Area(area.x() + (int) ((rect[0] - shot.crop()[0]) * scale),
                area.y() + (int) ((rect[1] - shot.crop()[1]) * scale),
                Math.max(4, (int) Math.ceil(rect[2] * scale)), Math.max(4, (int) Math.ceil(rect[3] * scale)));
    }

    /** The marked part under the mouse, the smallest where they overlap, or -1. */
    private int stepAt(Shot shot, Area area, double x, double y) {
        int best = -1;
        long smallest = Long.MAX_VALUE;
        if (!area.contains(x, y)) {
            return best;
        }
        for (int i = 0; i < steps.size(); i++) {
            if (steps.get(i).shot() != shot) {
                continue;
            }
            Area part = onScreen(shot, area, steps.get(i).spot().rect());
            long size = (long) part.width() * part.height();
            if (size < smallest && (part.contains(x, y) || marker(area, part).contains(x, y))) {
                best = i;
                smallest = size;
            }
        }
        return best;
    }

    private static Area marker(Area picture, Area part) {
        return new Area(Math.clamp(part.x() - 5, picture.x(), picture.x() + picture.width() - 11),
                Math.clamp(part.y() - 5, picture.y(), picture.y() + picture.height() - 11), 11, 11);
    }

    private void drawShot(GuiGraphicsExtractor context, Shot shot, Area area, int lit) {
        int[] crop = shot.crop();
        context.blit(RenderPipelines.GUI_TEXTURED, shot.texture(), area.x(), area.y(), crop[0], crop[1],
                area.width(), area.height(), crop[2], crop[3], SHOT_W, SHOT_H);
        ThemeDraw.outline(context, area.x() - 1, area.y() - 1, area.width() + 2, area.height() + 2, Theme.BORDER);
        if (steps.get(lit).shot() == shot) {
            Area part = onScreen(shot, area, steps.get(lit).spot().rect());
            int right = area.x() + area.width();
            int bottom = area.y() + area.height();
            int partRight = Math.min(right, part.x() + part.width());
            int partBottom = Math.min(bottom, part.y() + part.height());
            context.fill(area.x(), area.y(), right, part.y(), DIM_OUTSIDE);
            context.fill(area.x(), partBottom, right, bottom, DIM_OUTSIDE);
            context.fill(area.x(), part.y(), part.x(), partBottom, DIM_OUTSIDE);
            context.fill(partRight, part.y(), right, partBottom, DIM_OUTSIDE);
            ThemeDraw.outline(context, part.x() - 1, part.y() - 1, part.width() + 2, part.height() + 2, Theme.ACCENT);
        }
        for (int i = 0; i < steps.size(); i++) {
            if (steps.get(i).shot() != shot) {
                continue;
            }
            Area mark = marker(area, onScreen(shot, area, steps.get(i).spot().rect()));
            context.fill(mark.x(), mark.y(), mark.x() + mark.width(), mark.y() + mark.height(),
                    i == lit ? Theme.ACCENT : Theme.SURFACE_RAISED);
            ThemeDraw.outline(context, mark.x(), mark.y(), mark.width(), mark.height(), Theme.ACCENT);
            context.centeredText(this.font, String.valueOf(i + 1), mark.x() + 6, mark.y() + 2, Theme.TEXT);
        }
    }

    // ---- input -----------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        double x = click.x();
        double y = click.y();
        // Parts of the column that are scrolled out of view cannot be clicked.
        boolean inView = zoomed || y >= TOP && y < textBottom();
        if (inView && back != null && back.contains(x, y)) {
            select(step - 1);
            return true;
        }
        if (inView && next != null && next.contains(x, y)) {
            select(step + 1);
            return true;
        }
        if (inView && picture != null && picture.contains(x, y)) {
            int hit = stepAt(steps.get(step).shot(), picture, x, y);
            if (hit >= 0) {
                step = hit;
            } else {
                zoom(!zoomed);
            }
            return true;
        }
        if (zoomed) {
            zoom(false);
            return true;
        }
        int row = (int) Math.floor((y - TOP) / ROW_H);
        if (x >= 12 && x < 12 + listWidth() && row >= 0 && row < listRows() && row + listScroll < shown.size()) {
            show(shown.get(row + listScroll));
            return true;
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        int by = (int) Math.signum(vertical);
        if (zoomed) {
            select(step - by);
        } else if (mouseX < textLeft() - 6) {
            listScroll = Math.clamp(listScroll - by, 0, Math.max(0, shown.size() - listRows()));
        } else {
            scroll -= by * 24;
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.input();
        // With text in the search box the arrows move its cursor instead.
        if ((key == InputConstants.KEY_LEFT || key == InputConstants.KEY_RIGHT) && (zoomed || search.isEmpty())) {
            select(step + (key == InputConstants.KEY_LEFT ? -1 : 1));
            return true;
        }
        if (zoomed && key == InputConstants.KEY_ESCAPE) {
            zoom(false);
            return true;
        }
        if (!zoomed && (key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN)) {
            step(key == InputConstants.KEY_UP ? -1 : 1);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
