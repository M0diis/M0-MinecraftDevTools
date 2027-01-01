package bettercommandblockui.main.ui.screen;

import bettercommandblockui.main.ChainHandler;
import bettercommandblockui.main.Tuple;
import bettercommandblockui.main.ui.CyclingTexturedButtonWidget;
import bettercommandblockui.main.ui.MultiLineTextFieldWidget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundSetCommandBlockPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.BaseCommandBlock;
import net.minecraft.world.level.block.CommandBlock;
import net.minecraft.world.level.block.entity.CommandBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

import java.util.LinkedList;
import java.util.List;
import java.util.Objects;

import static bettercommandblockui.main.BetterCommandBlockUI.*;
import static net.minecraft.world.level.block.entity.CommandBlockEntity.Mode.*;

public class BetterCommandBlockScreen extends AbstractBetterCommandBlockScreen {
    private CyclingTexturedButtonWidget<CommandBlockEntity.Mode> modeButton;
    private CyclingTexturedButtonWidget<Boolean> conditionalModeButton;
    private CyclingTexturedButtonWidget<Boolean> redstoneTriggerButton;
    private CommandBlockEntity.Mode mode = REDSTONE;

    private BlockState blockState;
    private final ChainHandler chainHandler;
    private Button chainNext;
    private final List<Button> chainPrior;
    CommandBlockEntity blockEntity;
    private boolean conditional;
    private boolean autoActivate;

    public static BetterCommandBlockScreen instance;

    public BetterCommandBlockScreen(CommandBlockEntity blockEntity, BaseCommandBlock commandExecutor) {
        this.blockEntity = blockEntity;
        this.commandExecutor = commandExecutor;
        this.chainHandler = new ChainHandler(this, this.blockEntity.getBlockPos());
        this.chainPrior = new LinkedList<>();
        instance = this;
    }

    @Override
    public void init() {
        super.init();

        int textBoxWidth = this.width - (2 * screenMarginX + 2 * cycleButtonWidth + 2 * buttonMargin);
        int sideButtonX = this.width / 2 - (cycleButtonWidth + buttonMargin + textBoxWidth / 2);

        Component[] modeTooltips = {
                Component.translatable("advMode.mode.redstone"),
                Component.translatable("advMode.mode.sequence"),
                Component.translatable("advMode.mode.auto")};
        this.modeButton = this.addRenderableWidget(
                new CyclingTexturedButtonWidget<>(
                        sideButtonX,
                        this.height / 2 - (buttonHeight + buttonHeight / 2 + buttonMargin),
                        cycleButtonWidth,
                        buttonHeight,
                        Component.nullToEmpty(""),
                        (button -> this.mode = ((CyclingTexturedButtonWidget<CommandBlockEntity.Mode>) button).getValue()),
                        minecraft.gui.screen(),
                        new net.minecraft.client.gui.components.WidgetSprites[]{BUTTON_IMPULSE, BUTTON_CHAIN, BUTTON_REPEAT},
                        0,
                        new CommandBlockEntity.Mode[]{REDSTONE, SEQUENCE, AUTO},
                        modeTooltips
                ));

        Component[] conditionalTooltips = {
                Component.translatable("advMode.mode.unconditional"),
                Component.translatable("advMode.mode.conditional")};
        this.conditionalModeButton = this.addRenderableWidget(
                new CyclingTexturedButtonWidget<>(
                        sideButtonX,
                        this.height / 2 - buttonHeight / 2,
                        cycleButtonWidth,
                        buttonHeight,
                        Component.nullToEmpty(""),
                        (button -> this.conditional = ((CyclingTexturedButtonWidget<Boolean>) button).getValue()),
                        minecraft.gui.screen(),
                        new net.minecraft.client.gui.components.WidgetSprites[]{BUTTON_UNCONDITIONAL, BUTTON_CONDITIONAL},
                        0,
                        new Boolean[]{false, true},
                        conditionalTooltips
                ));

        Component[] activeTooltips = {
                Component.translatable("advMode.mode.redstoneTriggered"),
                Component.translatable("advMode.mode.autoexec.bat")};
        this.redstoneTriggerButton = this.addRenderableWidget(
                new CyclingTexturedButtonWidget<>(
                        sideButtonX,
                        this.height / 2 + buttonHeight / 2 + buttonMargin,
                        cycleButtonWidth,
                        buttonHeight,
                        Component.nullToEmpty(""),
                        (button -> this.autoActivate = ((CyclingTexturedButtonWidget<Boolean>) button).getValue()),
                        minecraft.gui.screen(),
                        new net.minecraft.client.gui.components.WidgetSprites[]{BUTTON_POWER_INACTIVE, BUTTON_POWER_ACTIVE},
                        0,
                        new Boolean[]{false, true},
                        activeTooltips
                ));

        if (chainHandler.isInChain()) {
            BlockState next = chainHandler.getNext();
            List<Tuple<BlockState, Direction>> prior = chainHandler.getPrior();


            BlockPos position = blockEntity.getBlockPos();
            blockState = Minecraft.getInstance().level.getBlockState(position);

            if (next != null && next.getBlock().equals(BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("minecraft", "chain_command_block")))) {
                Direction dir = Minecraft.getInstance().level.getBlockState(position).getValue(CommandBlock.FACING);
                chainNext = this.addRenderableWidget(
                        new ImageButton(49, 5, 20, 20, blockStateToButtonTextures(next), (button -> {
                            moveAlongChain(dir);
                        }), Component.nullToEmpty(""))
                );
                chainNext.setTooltip(Tooltip.create(Component.translatable("bcbui.chain.next")));
            }

            if (!prior.isEmpty()) {
                int y = 5;
                for (Tuple<BlockState, Direction> entry : prior) {
                    chainPrior.add(this.addRenderableWidget(
                            new ImageButton(5, y, 20, 20, blockStateToButtonTextures(entry.getA()), (button -> {
                                moveAlongChain(entry.getB());
                            }), Component.nullToEmpty(""))
                    ));
                    chainPrior.getLast().setTooltip(Tooltip.create(directionToText(entry.getB())));
                    y += 22;
                }
            }
        }

        setButtonsActive(false);
    }

    @Override
    protected void setButtonsActive(boolean value) {
        super.setButtonsActive(value);
        this.modeButton.setActive(value);
        this.conditionalModeButton.setActive(value);
        this.redstoneTriggerButton.setActive(value);
    }

    public void moveAlongChain(Direction dir) {
        if (wasModified() && AUTOSAVE) {
            commit();
        }
        BlockPos position = blockEntity.getBlockPos();
        assert Minecraft.getInstance().gameMode != null;
        Minecraft.getInstance().gameMode.useItemOn(Minecraft.getInstance().player, InteractionHand.MAIN_HAND, new BlockHitResult(
                net.minecraft.world.phys.Vec3.atCenterOf(position.offset(dir.getUnitVec3i())), Direction.UP, position.offset(dir.getUnitVec3i()), false
        ));
    }

    @Override
    protected boolean wasModified() {
        boolean bl = super.wasModified();
        return bl
                || modeButton.getValue() != priorState.type
                || conditionalModeButton.getValue() != priorState.conditional
                || redstoneTriggerButton.getValue() != priorState.needsRedstone;
    }

    @Override
    public void returnFromConfig() {
        updateCommandBlock();
        super.returnFromConfig();
    }

    public void updateCommandBlock() {
        updated = true;
        BaseCommandBlock commandBlockExecutor = this.blockEntity.getCommandBlock();
        ((MultiLineTextFieldWidget) this.consoleCommandTextField).setRawText(commandBlockExecutor.getCommand());
        this.trackOutput = commandBlockExecutor.isTrackOutput();
        this.mode = this.blockEntity.getMode();
        this.conditional = this.blockEntity.isConditional();
        this.autoActivate = this.blockEntity.isAutomatic();

        this.priorState = new CommandBlockState(mode, conditional, autoActivate, trackOutput);

        if (!TRACK_OUTPUT_DEFAULT_USED) {
            int trackingOutputIndex = trackOutput ? 0 : 1;
            this.toggleTrackingOutputButton.setIndex(trackingOutputIndex);
        }

        showModes();

        this.setPreviousOutputText(trackOutput);
        this.setButtonsActive(true);
    }

    private void showModes() {
        this.modeButton.setIndex(switch (this.mode) {
            case SEQUENCE -> 1;
            case AUTO -> 2;
            default -> 0;
        });
        this.conditionalModeButton.setIndex(this.conditional ? 1 : 0);
        this.redstoneTriggerButton.setIndex(this.autoActivate ? 1 : 0);
    }

    @Override
    public void resize(int width, int height) {
        // init() makes new buttons and forgets what the block had.
        CommandBlockState prior = this.priorState;
        super.resize(width, height);
        if (updated) {
            this.priorState = prior;
            showModes();
        } else {
            setButtonsActive(false);
        }
    }

    @Override
    protected void commit() {
        super.commit();
        priorState.needsRedstone = redstoneTriggerButton.getValue();
        priorState.type = modeButton.getValue();
        priorState.conditional = conditional;
    }

    protected void syncSettingsToServer(BaseCommandBlock commandExecutor) {
        assert this.minecraft != null;
        Objects.requireNonNull(this.minecraft.getConnection()).send(
                new ServerboundSetCommandBlockPacket(
                        blockEntity.getBlockPos(),
                        this.consoleCommandTextField.getValue(),
                        this.mode,
                        this.trackOutput,
                        this.conditional,
                        this.autoActivate));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        super.extractRenderState(context, mouseX, mouseY, delta);
        renderAsterisk(context, modeButton, modeButton.getValue() != priorState.type);
        renderAsterisk(context, conditionalModeButton, conditionalModeButton.getValue() != priorState.conditional);
        renderAsterisk(context, redstoneTriggerButton, redstoneTriggerButton.getValue() != priorState.needsRedstone);

        if (chainHandler.isInChain()) {
            //context.fill(28,6,46,24, 0xFF000000);
            //context.drawBorder(27, 5, 20, 20, 0xFFA0A0A0);
            Identifier texture = blockStateToButtonTextures(blockState).enabled();
            context.blitSprite(RenderPipelines.GUI_TEXTURED, texture, 27, 5, 20, 20);
            context.fill(27, 5, 46, 24, 0x8F000000);
            renderAsterisk(context, 47, 1, wasModified());

            if (!updated) {
                if (showOutput) {
                    context.fill(
                            previousOutputTextField.getX(),
                            previousOutputTextField.getY(),
                            previousOutputTextField.getX() + previousOutputTextField.getWidth(),
                            previousOutputTextField.getY() + previousOutputTextField.getHeight(),
                            0x8F000000);
                } else {
                    context.fill(
                            consoleCommandTextField.getX(),
                            consoleCommandTextField.getY(),
                            consoleCommandTextField.getX() + consoleCommandTextField.getWidth(),
                            consoleCommandTextField.getY() + consoleCommandTextField.getHeight(),
                            0x8F000000);
                }
                context.centeredText(font, Component.translatable("bcbui.chain.tooFar"), width / 2, height / 2, 0xFFA0A0A0);
            }
        }
    }
}
