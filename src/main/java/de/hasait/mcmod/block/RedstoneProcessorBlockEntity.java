package de.hasait.mcmod.block;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public class RedstoneProcessorBlockEntity extends BlockEntity {
    static final String OUTPUTS_KEY = "outputs";

    static final String PROGRAM_KEY = "program";

    static final String VARIABLES_KEY = "variables";

    private final Map<Direction, Integer> outputSignals = new ConcurrentHashMap<>();
    private final Map<String, Object> variables = new ConcurrentHashMap<>();
    private final AtomicReference<RedstoneProcessorProgram> program = new AtomicReference<>(RedstoneProcessorProgram.DEFAULT_PROGRAM);

    public RedstoneProcessorBlockEntity(BlockPos pos, BlockState state) {
        this(pos, state, ModBlocks.REDSTONE_PROCESSOR_BLOCK_ENTITY);
    }

    RedstoneProcessorBlockEntity(BlockPos pos, BlockState state, BlockEntityType<?> type) {
        super(type, pos, state);
    }

    /**
     * Returns the last configured output signal for the given side face.
     *
     * @param side the side face
     * @return signal strength from 0 to 15
     */
    public int getOutputSignal(Direction side) {
        return outputSignals.getOrDefault(side, 0);
    }

    /**
     * Sets the redstone output signal for the given side face.
     *
     * @param side   the side face
     * @param signal redstone signal strength from 0 to 15
     */
    public void setOutputSignal(Direction side, int signal) {
        int clampedSignal = Math.clamp(signal, 0, 15);
        if (signal == 0) {
            outputSignals.remove(side);
        } else {
            outputSignals.put(side, clampedSignal);
        }
        setChanged();

        Level world = getLevel();
        if (world != null && !world.isClientSide()) {
            world.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), Block.UPDATE_ALL);
        }
    }

    public String getProgram() {
        return program.get().getSource();
    }

    public void setProgram(String programSource) {
        RedstoneProcessorProgram parsedProgram = new RedstoneProcessorProgram(programSource);
        if (!program.get().getSource().equals(parsedProgram.getSource())) {
            variables.clear();
        }
        program.set(parsedProgram);
        setChanged();
        evaluateProgram(getLevel());
    }

    public void evaluateProgram(Level level) {
        if (level != null && !level.isClientSide()) {
            Map<String, Object> previousVariables = Map.copyOf(variables);
            program.get().evaluate(level, getBlockPos(), variables);
            if (!variables.equals(previousVariables)) {
                setChanged();
            }
        }
    }

    static void serverTick(Level level, BlockPos pos, BlockState state, RedstoneProcessorBlockEntity blockEntity) {
        if (level != null && !level.isClientSide() && blockEntity.program.get().usesTime()) {
            blockEntity.evaluateProgram(level);
        }
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);

        ValueOutput outputsNbt = output.child(OUTPUTS_KEY);
        for (Direction direction : Direction.values()) {
            int signal = getOutputSignal(direction);
            if (signal > 0) {
                outputsNbt.putInt(direction.getSerializedName(), signal);
            }
        }

        output.putString(PROGRAM_KEY, program.get().getSource());

        ValueOutput variablesOutput = output.child(VARIABLES_KEY);
        ValueOutput integersOutput = variablesOutput.child("integers");
        for (String name : program.get().integerVariables()) {
            Object value = variables.get(name);
            if (value instanceof Integer integer) {
                integersOutput.putInt(name, integer);
            }
        }
        ValueOutput booleansOutput = variablesOutput.child("booleans");
        for (String name : program.get().booleanVariables()) {
            Object value = variables.get(name);
            if (value instanceof Boolean bool) {
                booleansOutput.putBoolean(name, bool);
            }
        }
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);

        outputSignals.clear();
        variables.clear();
        program.set(RedstoneProcessorProgram.DEFAULT_PROGRAM);
        input.child(OUTPUTS_KEY).ifPresent(outputsNbt -> {
            for (Direction direction : Direction.values()) {
                int signal = Math.clamp(outputsNbt.getIntOr(direction.getSerializedName(), 0), 0, 15);
                if (signal > 0) {
                    outputSignals.put(direction, signal);
                }
            }
        });

        input.getString(PROGRAM_KEY).ifPresent(programSource -> program.set(new RedstoneProcessorProgram(programSource)));

        input.child(VARIABLES_KEY).ifPresent(variablesInput -> {
            variablesInput.child("integers").ifPresent(integersInput -> {
                for (String name : program.get().integerVariables()) {
                    int value = integersInput.getIntOr(name, 0);
                    if (value != 0) {
                        variables.put(name, value);
                    }
                }
            });
            variablesInput.child("booleans").ifPresent(booleansInput -> {
                for (String name : program.get().booleanVariables()) {
                    boolean value = booleansInput.getBooleanOr(name, false);
                    if (value) {
                        variables.put(name, true);
                    }
                }
            });
        });
    }
}
