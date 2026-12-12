package de.hasait.mcmod.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import de.hasait.mcmod.block.RedstoneProcessorNetworking;
import de.hasait.mcmod.block.RedstoneProcessorProgram;

public class RedstoneProcessorScreen extends Screen {

    private final BlockPos pos;
    private final String initialSource;
    private MultiLineEditBox programField;
    private Button saveButton;
    private StringWidget statusWidget;
    private boolean awaitingResponse;

    public RedstoneProcessorScreen(BlockPos pos, String source) {
        super(Component.literal("Redstone Processor"));
        this.pos = pos;
        this.initialSource = source;
    }

    @Override
    protected void init() {
        String draft = programField == null ? initialSource : programField.getValue();
        int fieldWidth = Math.max(10, Math.min(360, width - 20));
        int left = (width - fieldWidth) / 2;
        int fieldHeight = Math.max(20, Math.min(160, height - 110));
        int top = Math.max(38, (height - fieldHeight - 48) / 2);

        addRenderableWidget(new StringWidget(0, top - 35, width, 12, title, font));
        addRenderableWidget(new StringWidget(left, top - 18, fieldWidth, 12,
                Component.literal("cn ce cs cw cx co I/O; outputs 0 to 15."), font));

        programField = MultiLineEditBox.builder().setX(left).setY(top)
                .build(font, fieldWidth, fieldHeight, Component.literal("Program"));
        programField.setCharacterLimit(RedstoneProcessorProgram.MAX_PROGRAM_LENGTH);
        programField.setValue(draft);
        programField.setValueListener(text -> validateDraft());
        programField.active = !awaitingResponse;
        addRenderableWidget(programField);

        statusWidget = new StringWidget(left, top + fieldHeight + 5, fieldWidth, 12, Component.literal(""), font);
        addRenderableWidget(statusWidget);

        int buttonWidth = (fieldWidth - 8) / 2;
        int buttonY = top + fieldHeight + 28;
        saveButton = addRenderableWidget(Button.builder(Component.literal("Save"), button -> save())
                .bounds(left, buttonY, buttonWidth, 20)
                .build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose())
                .bounds(left + buttonWidth + 8, buttonY, buttonWidth, 20)
                .build());
        validateDraft();
        if (awaitingResponse) {
            statusWidget.setMessage(Component.literal("Saving..."));
        } else {
            setInitialFocus(programField);
        }
    }

    private void save() {
        if (awaitingResponse) {
            return;
        }
        awaitingResponse = true;
        saveButton.active = false;
        programField.active = false;
        clearFocus();
        statusWidget.setMessage(Component.literal("Saving..."));
        ClientPlayNetworking.send(new RedstoneProcessorNetworking.EditorUpdatePayload(pos, programField.getValue()));
    }

    private void validateDraft() {
        RedstoneProcessorProgram draft = new RedstoneProcessorProgram(programField.getValue());
        statusWidget.setMessage(Component.literal(draft.isValid() ? "Ready to save" : draft.getValidationError()));
        saveButton.active = !awaitingResponse;
    }

    public void onServerResult(RedstoneProcessorNetworking.EditorResultPayload result) {
        if (!pos.equals(result.pos())) {
            return;
        }
        awaitingResponse = false;
        programField.active = true;
        if (result.accepted()) {
            programField.setValue(result.program());
            statusWidget.setMessage(Component.literal(result.message()));
            saveButton.active = true;
        } else {
            validateDraft();
            statusWidget.setMessage(Component.literal(result.message()));
        }
    }

    @Override
    public void onClose() {
        McModClient.closeProcessorScreen(this);
        minecraft.setScreenAndShow(null);
    }
}