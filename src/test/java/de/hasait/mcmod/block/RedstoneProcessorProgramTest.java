package de.hasait.mcmod.block;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RedstoneProcessorProgramTest {

    private static final BlockPos POS = new BlockPos(10, 20, 30);

    private Level level;
    private RedstoneProcessorBlockEntity blockEntity;
    private Map<Direction, Integer> outputs;

    @BeforeAll
    static void bootstrapMinecraft() {
        MinecraftTestBootstrap.bootstrap();
    }

    @BeforeEach
    void setUp() {
        level = mock(Level.class);
        blockEntity = mock(RedstoneProcessorBlockEntity.class);
        outputs = new EnumMap<>(Direction.class);

        BlockState blockState = mock(BlockState.class);
        when(blockState.getBlock()).thenReturn(mock(Block.class));
        when(blockEntity.getBlockState()).thenReturn(blockState);
        when(level.getBlockEntity(POS)).thenReturn(blockEntity);
        when(level.getSignal(any(BlockPos.class), any(Direction.class))).thenReturn(0);
        when(blockEntity.getOutputSignal(any(Direction.class))).thenAnswer(invocation -> outputs.getOrDefault(invocation.getArgument(0), 0));
        doAnswer(invocation -> {
            outputs.put(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(blockEntity).setOutputSignal(any(Direction.class), anyInt());
    }

    @Test
    void evaluatesTheBlockAndOrExampleUsingTheExpectedSides() {
        when(level.getSignal(POS.relative(Direction.NORTH), Direction.NORTH)).thenReturn(15);
        when(level.getSignal(POS.relative(Direction.EAST), Direction.EAST)).thenReturn(0);
        String program = "cs = cn > 0 and ce > 0 ? 15 : 0; cw = cn > 0 or ce > 0 ? 15 : 0";

        RedstoneProcessorProgram processorProgram = new RedstoneProcessorProgram(program);
        processorProgram.evaluate(level, POS);

        assertEquals(program, processorProgram.getSource());
        assertTrue(processorProgram.isValid());
        assertEquals(0, outputs.getOrDefault(Direction.SOUTH, 0));
        assertEquals(15, outputs.get(Direction.WEST));
        verify(level, times(2)).getSignal(POS.relative(Direction.NORTH), Direction.NORTH);
        verify(level).getSignal(POS.relative(Direction.EAST), Direction.EAST);
        verify(blockEntity, never()).setOutputSignal(Direction.SOUTH, 0);
        verify(blockEntity).setOutputSignal(Direction.WEST, 15);
    }

    @Test
    void supportsEveryConnectorAsOutput() {
        new RedstoneProcessorProgram("cn = 1; ce = 2; cs = 3; cw = 4").evaluate(level, POS);

        assertEquals(1, outputs.get(Direction.NORTH));
        assertEquals(2, outputs.get(Direction.EAST));
        assertEquals(3, outputs.get(Direction.SOUTH));
        assertEquals(4, outputs.get(Direction.WEST));
    }

    @Test
    void separatesAssignmentsByNewlinesAndSemicolons() {
        new RedstoneProcessorProgram("\ncn = 1;\r\n\r\nce = 2\ncs = 3; cw = 4\r\n")
                .evaluate(level, POS);

        assertEquals(1, outputs.get(Direction.NORTH));
        assertEquals(2, outputs.get(Direction.EAST));
        assertEquals(3, outputs.get(Direction.SOUTH));
        assertEquals(4, outputs.get(Direction.WEST));
        assertInvalid("cn = 1 +\nce = 2");
        assertInvalid("cn = 1\ncn = 2");
    }

    @Test
    void readsAllFourInputSidesUsingTheirConnectorDirections() {
        for (Direction side : new Direction[]{Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
            when(level.getSignal(POS.relative(side), side)).thenReturn(side.ordinal() + 1);
        }

        new RedstoneProcessorProgram("cn = cn; ce = ce; cs = cs; cw = cw").evaluate(level, POS);

        for (Direction side : new Direction[]{Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
            verify(level).getSignal(POS.relative(side), side);
            assertEquals(side.ordinal() + 1, outputs.get(side));
        }
    }

    @Test
    void evaluateIntegerOperators() {
        new RedstoneProcessorProgram("cn = 1 + 5; ce = 5 - 2; cs = 3 * 5; cw = 10 / 5")
                .evaluate(level, POS);

        assertEquals(6, outputs.get(Direction.NORTH));
        assertEquals(3, outputs.get(Direction.EAST));
        assertEquals(15, outputs.get(Direction.SOUTH));
        assertEquals(2, outputs.get(Direction.WEST));
    }

    @Test
    void evaluateRemainderOperator() {
        Map<String, Object> variables = new HashMap<>();

        new RedstoneProcessorProgram("i1 = 0 % 3; i2 = 1 % 3; i3 = 2 % 3; i4 = 3 % 3; i5 = 4 % 3; i6 = 5 % 3")
                .evaluate(level, POS, variables);

        assertEquals(0, variables.get("i1"));
        assertEquals(1, variables.get("i2"));
        assertEquals(2, variables.get("i3"));
        assertEquals(0, variables.get("i4"));
        assertEquals(1, variables.get("i5"));
        assertEquals(2, variables.get("i6"));
    }

    @Test
    void evaluateBooleanOperators() {
        Map<String, Object> variables = new HashMap<>();
        new RedstoneProcessorProgram("b1 = true and true; b2 = true and false; b3 = true or true; b4 = false or true; b5 = false or false")
                .evaluate(level, POS, variables);

        assertEquals(true, variables.get("b1"));
        assertEquals(false, variables.get("b2"));
        assertEquals(true, variables.get("b3"));
        assertEquals(true, variables.get("b4"));
        assertEquals(false, variables.get("b5"));
    }

    @Test
    void evaluatesComparisonsAndBooleanOperatorPrecedence() {
        new RedstoneProcessorProgram("cn = true or false and false ? 6 : 0")
                .evaluate(level, POS);

        assertEquals(6, outputs.get(Direction.NORTH));
    }

    @Test
    void evaluatesTypedLocalVariablesInStatementOrder() {
        Map<String, Object> variables = new HashMap<>();
        RedstoneProcessorProgram program = new RedstoneProcessorProgram(
                "i1 = i1 + 4; b1 = i1 == 4; i2 = b1 ? 9999 + 1 : -9999 - 1; b2 = false ? b1 : true; cn = i2 == 9999 + 1 ? 1 : 0; ce = b2 ? 15 : 0"
        );

        program.evaluate(level, POS, variables);

        assertEquals(4, variables.get("i1"));
        assertEquals(10000, variables.get("i2"));
        assertEquals(true, variables.get("b1"));
        assertEquals(true, variables.get("b2"));
        assertEquals(1, outputs.get(Direction.NORTH));
        assertEquals(15, outputs.get(Direction.EAST));
    }

    @Test
    void retainsLocalValuesAcrossEvaluationsAndAllowsRepeatedAssignments() {
        Map<String, Object> variables = new HashMap<>();
        RedstoneProcessorProgram program = new RedstoneProcessorProgram("i1 = i1 + 1; i1 = i1 + 1; cn = i1");

        program.evaluate(level, POS, variables);
        assertEquals(2, variables.get("i1"));
        assertEquals(2, outputs.get(Direction.NORTH));

        program.evaluate(level, POS, variables);
        assertEquals(4, variables.get("i1"));
        assertEquals(4, outputs.get(Direction.NORTH));
    }

    @Test
    void initializesBooleanLocalsToFalseAndRetainsTheirAssignments() {
        Map<String, Object> variables = new HashMap<>();
        RedstoneProcessorProgram program = new RedstoneProcessorProgram("cn = b1 ? 15 : 0; b1 = true");

        program.evaluate(level, POS, variables);
        assertEquals(0, outputs.getOrDefault(Direction.NORTH, 0));
        assertEquals(true, variables.get("b1"));

        program.evaluate(level, POS, variables);
        assertEquals(15, outputs.get(Direction.NORTH));
    }

    @Test
    void acceptsSixCharacterVariablesAndRejectsInvalidNamesAndTypes() {
        new RedstoneProcessorProgram("i12345 = 7; bFoo = i12345 > 0; cn = bFoo ? i12345 : 0")
                .evaluate(level, POS);
        assertEquals(7, outputs.get(Direction.NORTH));

        assertInvalid("i = 1; cn = 0");
        assertInvalid("i123456 = 1; cn = 0");
        assertInvalid("b = true; cn = 0");
        assertInvalid("b123456 = true; cn = 0");
        assertInvalid("i1 = true; cn = 0");
        assertInvalid("b1 = 1; cn = 0");
        assertInvalid("cn = b1 + 1");
        assertInvalid("cn = i1 and true ? 1 : 0");
        assertInvalid("t = 1");
    }

    @Test
    void evaluatesIntegerOperatorsWithPrecedenceAndLeftAssociativity() {
        new RedstoneProcessorProgram("cn = 1 - 3 + 7; ce = 12 / 3 / 2; cs = 2 + 3 * 4; cw = (2 + 3) * 4")
                .evaluate(level, POS);

        assertEquals(5, outputs.get(Direction.NORTH));
        assertEquals(2, outputs.get(Direction.EAST));
        assertEquals(14, outputs.get(Direction.SOUTH));
        assertEquals(15, outputs.get(Direction.WEST));
    }

    @Test
    void evaluatesTickWithOneSnapshotAcrossAssignments() {
        when(level.getGameTime()).thenReturn(9L, 12L);
        RedstoneProcessorProgram program = new RedstoneProcessorProgram("cn = t; ce = t");

        assertTrue(program.usesTime());
        program.evaluate(level, POS);
        assertEquals(9, outputs.get(Direction.NORTH));
        assertEquals(9, outputs.get(Direction.EAST));

        program.evaluate(level, POS);
        assertEquals(12, outputs.get(Direction.NORTH));
        assertEquals(12, outputs.get(Direction.EAST));
        verify(level, times(2)).getGameTime();
    }

    @Test
    void treatsTickAsSignedThirtyTwoBitGameTime() {
        when(level.getGameTime()).thenReturn((long) Integer.MAX_VALUE + 1);

        new RedstoneProcessorProgram("cn = t < 0 ? 1 : 0").evaluate(level, POS);

        assertEquals(1, outputs.get(Direction.NORTH));
    }

    @Test
    void acceptsSignedIntegerLiteralBoundariesAndClampsAssignedOutputs() {
        new RedstoneProcessorProgram("cn = -9999; ce = 9999").evaluate(level, POS);

        assertEquals(0, outputs.getOrDefault(Direction.NORTH, 0));
        assertEquals(15, outputs.get(Direction.EAST));
    }

    @Test
    void distinguishesNegativeLiteralsFromSubtraction() {
        new RedstoneProcessorProgram("cn = 1--1; ce = 1 - - 2; cs = 16; cw = 0").evaluate(level, POS);

        assertEquals(2, outputs.get(Direction.NORTH));
        assertEquals(3, outputs.get(Direction.EAST));
        assertEquals(15, outputs.get(Direction.SOUTH));
        assertEquals(0, outputs.getOrDefault(Direction.WEST, 0));
    }

    @Test
    void evaluatesArithmeticWithConnectorValuesComparisonsAndDivisionRounding() {
        when(level.getSignal(POS.relative(Direction.NORTH), Direction.NORTH)).thenReturn(7);
        when(level.getSignal(POS.relative(Direction.EAST), Direction.EAST)).thenReturn(2);

        new RedstoneProcessorProgram("cn = cn / 2 == 3 ? 9 : 0; cs = cn + ce * 2; cw = cn / ce")
                .evaluate(level, POS);

        assertEquals(9, outputs.get(Direction.NORTH));
        assertEquals(11, outputs.get(Direction.SOUTH));
        assertEquals(3, outputs.get(Direction.WEST));
    }

    @Test
    void evaluatesDivisionByZeroAsZeroAndShortCircuitsConditionalBranches() {
        new RedstoneProcessorProgram("cn = 8 / ce; ce = true ? 5 : cs / 0; cw = false ? cs : 7")
                .evaluate(level, POS);

        assertEquals(0, outputs.getOrDefault(Direction.NORTH, 0));
        assertEquals(5, outputs.get(Direction.EAST));
        assertEquals(7, outputs.get(Direction.WEST));
        verify(level).getSignal(POS.relative(Direction.EAST), Direction.EAST);
        verify(level, never()).getSignal(POS.relative(Direction.NORTH), Direction.NORTH);
        verify(level, never()).getSignal(POS.relative(Direction.SOUTH), Direction.SOUTH);
        verify(level, never()).getSignal(POS.relative(Direction.WEST), Direction.WEST);
    }

    @Test
    void supportsNestedConditionalExpressionsAndConnectorReads() {
        when(level.getSignal(POS.relative(Direction.NORTH), Direction.NORTH)).thenReturn(7);
        when(level.getSignal(POS.relative(Direction.EAST), Direction.EAST)).thenReturn(0);

        new RedstoneProcessorProgram("cs = cn > 0 ? ce > 0 ? 9 : 6 : 3; cw = cn").evaluate(level, POS);

        assertEquals(6, outputs.get(Direction.SOUTH));
        assertEquals(7, outputs.get(Direction.WEST));
    }

    @Test
    void shortCircuitsBooleanOperators() {
        new RedstoneProcessorProgram("cs = false and cn > 0 ? 15 : 0; cw = true or ce > 0 ? 15 : 0").evaluate(level, POS);

        assertEquals(15, outputs.get(Direction.WEST));
        verify(level, never()).getSignal(any(BlockPos.class), any(Direction.class));
        verify(blockEntity, never()).setOutputSignal(Direction.SOUTH, 0);
    }

    @Test
    void doesNotWriteAnUnchangedOutput() {
        outputs.put(Direction.NORTH, 5);

        new RedstoneProcessorProgram("cn = 5").evaluate(level, POS);

        verify(blockEntity, never()).setOutputSignal(any(Direction.class), anyInt());
        verify(level, never()).updateNeighborsAt(any(BlockPos.class), any(Block.class));
    }

    @Test
    void replacingAProgramClearsOutputsNoLongerAssignedAndEvaluatesTheNewProgram() {
        outputs.put(Direction.NORTH, 15);
        outputs.put(Direction.EAST, 10);

        new RedstoneProcessorProgram("cn = 3").evaluate(level, POS);

        assertEquals(3, outputs.get(Direction.NORTH));
        assertEquals(0, outputs.get(Direction.EAST));
        verify(blockEntity).setOutputSignal(Direction.NORTH, 3);
        verify(blockEntity).setOutputSignal(Direction.EAST, 0);
    }

    @Test
    void complexProgram1() {
        Map<String, Object> variables = new HashMap<>();

        when(level.getSignal(POS.relative(Direction.NORTH), Direction.NORTH)).thenReturn(7);

        var program = new RedstoneProcessorProgram("cw = 15; i1 = cn > 0 ? (i1 > 14 ? 0 : i1 + 1) : i1; ce = i1");
        program.evaluate(level, POS, variables);

        assertEquals(1, variables.get("i1"));
        assertNull(outputs.get(Direction.NORTH));
        assertEquals(1, outputs.get(Direction.EAST));
        assertNull(outputs.get(Direction.SOUTH));
        assertEquals(15, outputs.get(Direction.WEST));

        program.evaluate(level, POS, variables);

        assertEquals(2, variables.get("i1"));
        assertNull(outputs.get(Direction.NORTH));
        assertEquals(2, outputs.get(Direction.EAST));
        assertNull(outputs.get(Direction.SOUTH));
        assertEquals(15, outputs.get(Direction.WEST));
    }

    @Test
    void rejectsMalformedProgramsAndInvalidTypesBeforeEvaluation() {
        assertInvalid("cn = 1;"); // no statement after semicolon
        assertInvalid("cn = 1 ce = 2"); // missing semicolon
        assertInvalid("cn == 1"); // boolean-expression not allowed here
        assertInvalid("cn = 1 trailing"); // trailing characters after assignment
        assertInvalid("cn = (1 > 0"); // incomplete braces
        assertInvalid("cn = true"); // connectors only accept int-expression
        assertInvalid("cn = 1 and true"); // boolean expression not allowed here and and-expression cannot take int-expression
        assertInvalid("cn = 1 > true ? 1 : 0"); // greater-than-expression cannot take boolean-expression
        assertInvalid("cn = t and true"); // tick is integer-valued
        assertInvalid("cn = true ? t : false"); // conditional branches must both be integers
        assertInvalid("t = 1"); // tick is read-only and not an output connector
        assertInvalid("cn = true + 1"); // arithmetic requires integer operands
        assertInvalid("cn = 2 * false"); // arithmetic requires integer operands
        assertInvalid("cn = 1 +"); // missing arithmetic operand
        assertInvalid("cn = 4 / (2 - )"); // incomplete arithmetic expression
        assertInvalid("c5 = 0"); // c5 is an invalid connector
        assertInvalid("cn = c5"); // c5 is an invalid connector
        assertInvalid("cn = 10000"); // positive literal out of range
        assertInvalid("cn = -10000"); // negative literal out of range
        assertInvalid("cn = - 10000"); // whitespace between sign and out-of-range literal
        assertInvalid("cn = 999999999999999999999999"); // oversized positive literal
        assertInvalid("cn = -999999999999999999999999"); // oversized negative literal
        assertInvalid("cn = -"); // missing negative literal
        assertInvalid("cn = --1"); // repeated unary minus
        assertInvalid("cn = 1; cn = 2"); // duplicate assignment not allowed
    }

    private static void assertInvalid(String source) {
        RedstoneProcessorProgram program = new RedstoneProcessorProgram(source);
        assertEquals(source, program.getSource());
        assertFalse(program.isValid(), source);
    }

    @Test
    void invalidProgramEvaluationLeavesOutputsVariablesAndWorldUntouched() {
        String source = "i1 = i1 + 1; cn = t + ce; cw =";
        RedstoneProcessorProgram program = new RedstoneProcessorProgram(source);
        Map<String, Object> variables = new HashMap<>(Map.of("i1", 4, "b1", true));
        outputs.put(Direction.NORTH, 9);
        clearInvocations(level, blockEntity);

        assertEquals(source, program.getSource());
        assertFalse(program.isValid());
        program.evaluate(level, POS, variables);
        program.evaluate(level, POS);

        assertEquals(Map.of("i1", 4, "b1", true), variables);
        assertEquals(Map.of(Direction.NORTH, 9), outputs);
        verifyNoInteractions(level, blockEntity);
    }

    @Test
    void supportsSixDirectionalConnectorsForInputsAndOutputs() {
        Direction[] sides = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.UP, Direction.DOWN};
        for (int i = 0; i < sides.length; i++) {
            when(level.getSignal(POS.relative(sides[i]), sides[i])).thenReturn(i + 1);
        }

        new RedstoneProcessorProgram("cn = cn; ce = ce; cs = cs; cw = cw; cx = cx; co = co").evaluate(level, POS);

        for (int i = 0; i < sides.length; i++) {
            verify(level).getSignal(POS.relative(sides[i]), sides[i]);
            assertEquals(i + 1, outputs.get(sides[i]));
        }
    }

    @Test
    void rejectsLegacyConnectorNamesAsTargetsAndInputs() {
        for (String name : new String[]{"c1", "c2", "c3", "c4", "cu", "cd"}) {
            assertInvalid(name + " = 1");
            assertInvalid("cn = " + name);
        }
    }

    @Test
    void clearsUnassignedVerticalOutputsAndRejectsDuplicateVerticalAssignments() {
        outputs.put(Direction.UP, 4);
        outputs.put(Direction.DOWN, 5);
        new RedstoneProcessorProgram("cn = 1").evaluate(level, POS);
        assertEquals(0, outputs.get(Direction.UP));
        assertEquals(0, outputs.get(Direction.DOWN));
        assertInvalid("cx = 1; cx = 2");
        assertInvalid("co = 1; co = 2");
    }
}