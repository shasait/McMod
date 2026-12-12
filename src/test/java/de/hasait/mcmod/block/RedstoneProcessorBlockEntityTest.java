package de.hasait.mcmod.block;

import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RedstoneProcessorBlockEntityTest {

    private static final BlockPos POS = new BlockPos(10, 20, 30);

    @BeforeAll
    static void bootstrapMinecraft() {
        MinecraftTestBootstrap.bootstrap();
    }

    @Test
    void evaluatesVerticalInputsAndOutputs() {
        Level level = mock(Level.class);
        RedstoneProcessorBlockEntity blockEntity = newBlockEntity(level);
        when(level.getSignal(POS.above(), Direction.UP)).thenReturn(7);
        when(level.getSignal(POS.below(), Direction.DOWN)).thenReturn(11);

        blockEntity.setProgram("co = cx; cx = co");

        assertEquals(7, blockEntity.getOutputSignal(Direction.DOWN));
        assertEquals(11, blockEntity.getOutputSignal(Direction.UP));
    }

    @Test
    void persistsInvalidProgramAndAllowsItToBeFixedAfterLoading() {
        Level level = mock(Level.class);
        RedstoneProcessorBlockEntity blockEntity = newBlockEntity(level);
        blockEntity.setProgram("cn = 7");
        String invalidSource = "cn = 10000";
        blockEntity.setProgram(invalidSource);
        assertEquals(invalidSource, blockEntity.getProgram());
        assertEquals(7, blockEntity.getOutputSignal(Direction.NORTH));

        ValueOutput output = mock(ValueOutput.class);
        ValueOutput outputsOutput = mock(ValueOutput.class);
        ValueOutput variablesOutput = mock(ValueOutput.class);
        when(output.child(RedstoneProcessorBlockEntity.OUTPUTS_KEY)).thenReturn(outputsOutput);
        when(output.child(RedstoneProcessorBlockEntity.VARIABLES_KEY)).thenReturn(variablesOutput);
        when(variablesOutput.child("integers")).thenReturn(mock(ValueOutput.class));
        when(variablesOutput.child("booleans")).thenReturn(mock(ValueOutput.class));
        blockEntity.saveAdditional(output);
        ArgumentCaptor<String> savedSource = ArgumentCaptor.forClass(String.class);
        verify(output).putString(eq(RedstoneProcessorBlockEntity.PROGRAM_KEY), savedSource.capture());
        assertEquals(invalidSource, savedSource.getValue());
        verify(outputsOutput).putInt("north", 7);

        ValueInput input = mock(ValueInput.class);
        ValueInput outputsInput = mock(ValueInput.class);
        when(input.getString(RedstoneProcessorBlockEntity.PROGRAM_KEY)).thenReturn(Optional.of(savedSource.getValue()));
        when(input.child(RedstoneProcessorBlockEntity.OUTPUTS_KEY)).thenReturn(Optional.of(outputsInput));
        when(outputsInput.getIntOr("north", 0)).thenReturn(7);
        RedstoneProcessorBlockEntity loaded = newBlockEntity(level);
        loaded.loadAdditional(input);
        assertEquals(invalidSource, loaded.getProgram());
        loaded.evaluateProgram(level);
        assertEquals(7, loaded.getOutputSignal(Direction.NORTH));

        loaded.setProgram("cn = 3");
        assertEquals("cn = 3", loaded.getProgram());
        assertEquals(3, loaded.getOutputSignal(Direction.NORTH));
    }

    @Test
    void retainsProgramsThatExceedTheSupportedLengthAsInvalid() {
        String source = "x".repeat(RedstoneProcessorProgram.MAX_PROGRAM_LENGTH + 1);

        RedstoneProcessorProgram program = new RedstoneProcessorProgram(source);
        assertEquals(source, program.getSource());
        assertFalse(program.isValid());
    }

    @Test
    void serverTickReevaluatesTimeProgramAndStopsAfterReplacement() {
        Level level = mock(Level.class);
        RedstoneProcessorBlockEntity blockEntity = newBlockEntity(level);
        when(level.getGameTime()).thenReturn(1L, 2L);
        blockEntity.setProgram("cn = t == 1 ? 15 : 0");
        assertEquals(15, blockEntity.getOutputSignal(Direction.NORTH));

        RedstoneProcessorBlockEntity.serverTick(level, POS, blockEntity.getBlockState(), blockEntity);
        assertEquals(0, blockEntity.getOutputSignal(Direction.NORTH));

        blockEntity.setProgram("cn = 5");
        assertEquals(5, blockEntity.getOutputSignal(Direction.NORTH));
        RedstoneProcessorBlockEntity.serverTick(level, POS, blockEntity.getBlockState(), blockEntity);

        assertEquals(5, blockEntity.getOutputSignal(Direction.NORTH));
        verify(level, times(2)).getGameTime();
    }

    @Test
    void serverTickEvaluatesLoadedTimeProgram() {
        Level level = mock(Level.class);
        RedstoneProcessorBlockEntity blockEntity = newBlockEntity(level);
        ValueInput input = mock(ValueInput.class);
        when(input.getString(RedstoneProcessorBlockEntity.PROGRAM_KEY)).thenReturn(Optional.of("cn = t == 23 ? 8 : 0"));
        when(level.getGameTime()).thenReturn(23L);
        blockEntity.loadAdditional(input);

        RedstoneProcessorBlockEntity.serverTick(level, POS, blockEntity.getBlockState(), blockEntity);

        assertEquals(8, blockEntity.getOutputSignal(Direction.NORTH));
    }

    @Test
    void serverTickDoesNotEvaluateTimeProgramsOnClient() {
        Level level = mock(Level.class);
        RedstoneProcessorBlockEntity blockEntity = newBlockEntity(level);
        when(level.isClientSide()).thenReturn(true);
        blockEntity.setProgram("cn = t");

        RedstoneProcessorBlockEntity.serverTick(level, POS, blockEntity.getBlockState(), blockEntity);

        assertEquals(0, blockEntity.getOutputSignal(Direction.NORTH));
        verify(level, never()).getGameTime();
    }

    @Test
    void evaluatesTheDocumentedLocalVariablePulseProgram() {
        Level level = mock(Level.class);
        RedstoneProcessorBlockEntity blockEntity = newBlockEntity(level);
        when(level.getGameTime()).thenReturn(100L, 101L, 120L, 121L);
        when(level.getSignal(POS.relative(Direction.NORTH), Direction.NORTH)).thenReturn(15, 0, 0, 0, 0);

        blockEntity.setProgram("b1 = i1 > 0 and cn == 0; i1 = cn; i2 = b1 ? t + 20 : i2; ce = t < i2 ? 15 : 0");
        assertEquals(0, blockEntity.getOutputSignal(Direction.EAST));

        RedstoneProcessorBlockEntity.serverTick(level, POS, blockEntity.getBlockState(), blockEntity);
        assertEquals(15, blockEntity.getOutputSignal(Direction.EAST));

        RedstoneProcessorBlockEntity.serverTick(level, POS, blockEntity.getBlockState(), blockEntity);
        assertEquals(15, blockEntity.getOutputSignal(Direction.EAST));

        RedstoneProcessorBlockEntity.serverTick(level, POS, blockEntity.getBlockState(), blockEntity);
        assertEquals(0, blockEntity.getOutputSignal(Direction.EAST));
    }

    @Test
    void localVariablesAreIndependentAndResetWhenTheProgramChanges() {
        Level firstLevel = mock(Level.class);
        Level secondLevel = mock(Level.class);
        RedstoneProcessorBlockEntity first = newBlockEntity(firstLevel);
        RedstoneProcessorBlockEntity second = newBlockEntity(secondLevel);
        String program = "i1 = i1 + 1; cn = i1";

        first.setProgram(program);
        second.setProgram(program);
        assertEquals(1, first.getOutputSignal(Direction.NORTH));
        assertEquals(1, second.getOutputSignal(Direction.NORTH));

        first.setProgram(program);
        assertEquals(2, first.getOutputSignal(Direction.NORTH));

        first.setProgram("i1 = i1 + 2; cn = i1");
        assertEquals(2, first.getOutputSignal(Direction.NORTH));
        first.setProgram(program);
        assertEquals(1, first.getOutputSignal(Direction.NORTH));
        assertEquals(1, second.getOutputSignal(Direction.NORTH));
    }

    @Test
    void savesAndRestoresLocalVariables() {
        Level level = mock(Level.class);
        RedstoneProcessorBlockEntity blockEntity = newBlockEntity(level);
        String program = "b1 = true; i1 = i1 + 1; cn = b1 ? i1 : 0";
        blockEntity.setProgram(program);
        assertEquals(1, blockEntity.getOutputSignal(Direction.NORTH));

        ValueOutput output = mock(ValueOutput.class);
        ValueOutput outputsOutput = mock(ValueOutput.class);
        ValueOutput variablesOutput = mock(ValueOutput.class);
        ValueOutput integersOutput = mock(ValueOutput.class);
        ValueOutput booleansOutput = mock(ValueOutput.class);
        when(output.child(RedstoneProcessorBlockEntity.OUTPUTS_KEY)).thenReturn(outputsOutput);
        when(output.child(RedstoneProcessorBlockEntity.VARIABLES_KEY)).thenReturn(variablesOutput);
        when(variablesOutput.child("integers")).thenReturn(integersOutput);
        when(variablesOutput.child("booleans")).thenReturn(booleansOutput);
        blockEntity.saveAdditional(output);
        verify(integersOutput).putInt("i1", 1);
        verify(booleansOutput).putBoolean("b1", true);

        ValueInput input = mock(ValueInput.class);
        ValueInput variablesInput = mock(ValueInput.class);
        ValueInput integersInput = mock(ValueInput.class);
        ValueInput booleansInput = mock(ValueInput.class);
        when(input.getString(RedstoneProcessorBlockEntity.PROGRAM_KEY)).thenReturn(Optional.of(program));
        when(input.child(RedstoneProcessorBlockEntity.OUTPUTS_KEY)).thenReturn(Optional.empty());
        when(input.child(RedstoneProcessorBlockEntity.VARIABLES_KEY)).thenReturn(Optional.of(variablesInput));
        when(variablesInput.child("integers")).thenReturn(Optional.of(integersInput));
        when(variablesInput.child("booleans")).thenReturn(Optional.of(booleansInput));
        when(integersInput.getIntOr("i1", 0)).thenReturn(1);
        when(booleansInput.getBooleanOr("b1", false)).thenReturn(true);

        RedstoneProcessorBlockEntity loaded = newBlockEntity(level);
        loaded.loadAdditional(input);
        loaded.evaluateProgram(level);

        assertEquals(2, loaded.getOutputSignal(Direction.NORTH));
    }

    private static RedstoneProcessorBlockEntity newBlockEntity(Level level) {
        BlockState state = Blocks.FURNACE.defaultBlockState();
        RedstoneProcessorBlockEntity blockEntity = new RedstoneProcessorBlockEntity(
                POS,
                state,
                BuiltInRegistries.BLOCK_ENTITY_TYPE.getValue(Identifier.withDefaultNamespace("furnace"))
        );
        blockEntity.setLevel(level);
        when(level.getBlockEntity(POS)).thenReturn(blockEntity);
        when(level.isClientSide()).thenReturn(false);
        return blockEntity;
    }

}