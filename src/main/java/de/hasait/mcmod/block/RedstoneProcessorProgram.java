package de.hasait.mcmod.block;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.SignalGetter;
import org.slf4j.Logger;

import de.hasait.mcmod.McMod;

public class RedstoneProcessorProgram {

    private static final Logger LOGGER = McMod.LOGGER;

    private static final Map<String, Direction> CONNECTORS = Map.of("cn", Direction.NORTH, "ce", Direction.EAST, "cs", Direction.SOUTH, "cw", Direction.WEST, "cx", Direction.UP, "co", Direction.DOWN);
    public static final int MAX_PROGRAM_LENGTH = 2048;
    public static final RedstoneProcessorProgram DEFAULT_PROGRAM = new RedstoneProcessorProgram("cs = cn > 0 and ce > 0 ? 15 : 0\ncw = cn > 0 or ce > 0 ? 15 : 0");

    private final String source;
    private final transient boolean valid;
    private final transient String validationError;
    private final List<Statement> statements;
    private final boolean usesTime;
    private final Set<String> integerVariables;
    private final Set<String> booleanVariables;

    /**
     * <pre>
     *     program: assignment ((';' | newline) assignment)*
     *     connector: 'cn' | 'ce' | 'cs' | 'cw' | 'cx' | 'co'
     *     assignment: connector = int-expression | integer-variable = int-expression | boolean-variable = boolean-expression
     *     int-expression: additive-expression | boolean-expression ? int-expression : int-expression | boolean-expression ? boolean-expression : boolean-expression
     *     additive-expression: multiplicative-expression ((+|-) multiplicative-expression)*
     *     multiplicative-expression: primary ((*|/) primary)*
     *     primary: connector | integer-variable | 't' | integer-literal | '(' expression ')'
     *     integer-literal: '-'? digit+ (from -9999 through 9999)
     *     boolean-expression: true | false | boolean-variable | boolean-expression (and|or) boolean-expression | int-expression (>|<|>=|<=|==) int-expression
     *     integer-variable: 'i' alphanumeric (alphanumeric)* (up to 6 characters total)
     *     boolean-variable: 'b' alphanumeric (alphanumeric)* (up to 6 characters total)
     * </pre>
     * <pre>
     *     connector output calls setSignalForSide
     *     connector input calls getSignalFromSide
     * </pre>
     */
    public RedstoneProcessorProgram(String source) {
        this.source = Objects.requireNonNull(source, "source");
        List<Statement> parsedStatements = List.of();
        Set<String> parsedIntegers = Set.of();
        Set<String> parsedBooleans = Set.of();
        boolean parsedUsesTime = false;
        String error = null;
        try {
            if (source.length() > MAX_PROGRAM_LENGTH) {
                throw new IllegalArgumentException("Program source exceeds the maximum length of " + MAX_PROGRAM_LENGTH + " characters");
            }
            Parser parser = new Parser(source);
            parsedStatements = parser.parse();
            parsedUsesTime = parser.usesTime;
            parsedIntegers = Set.copyOf(parser.integerVariables);
            parsedBooleans = Set.copyOf(parser.booleanVariables);
        } catch (IllegalArgumentException exception) {
            error = exception.getMessage();
        }
        valid = error == null;
        validationError = error;
        statements = parsedStatements;
        usesTime = parsedUsesTime;
        integerVariables = parsedIntegers;
        booleanVariables = parsedBooleans;
    }

    public String getSource() {
        return source;
    }

    public boolean isValid() {
        return valid;
    }

    public String getValidationError() {
        return validationError;
    }

    boolean usesTime() {
        return usesTime;
    }

    Set<String> integerVariables() {
        return integerVariables;
    }

    Set<String> booleanVariables() {
        return booleanVariables;
    }

    public void evaluate(Level level, BlockPos pos) {
        evaluate(level, pos, new HashMap<>());
    }

    void evaluate(Level level, BlockPos pos, Map<String, Object> variables) {
        if (!valid) {
            return;
        }
        int tick = usesTime ? (int) level.getGameTime() : 0;
        EvaluationContext context = new EvaluationContext(level, pos, tick, variables);
        for (Statement statement : statements) {
            statement.evaluate(context);
        }
    }

    /**
     * Returns the current redstone input signal coming into this block from the given side face.
     *
     * @param world the signal getter (level)
     * @param pos   the position of this block
     * @param side  the side face to read input from
     * @return redstone signal strength from 0 to 15
     */
    private static int getSignalFromSide(SignalGetter world, BlockPos pos, Direction side) {
        BlockPos neighborPos = pos.relative(side);
        int signal = world.getSignal(neighborPos, side);
        LOGGER.info("Got signal {} for side {} at {}", signal, side, pos);
        return signal;
    }

    /**
     * Sets the redstone output signal emitted from the given side face.
     *
     * @param world  the world
     * @param pos    the position of this block
     * @param side   the side face to emit from
     * @param signal redstone signal strength from 0 to 15
     */
    private static void setSignalForSide(Level world, BlockPos pos, Direction side, int signal) {
        if (!(world.getBlockEntity(pos) instanceof RedstoneProcessorBlockEntity blockEntity)) {
            return;
        }

        int clampedSignal = Math.clamp(signal, 0, 15);
        if (blockEntity.getOutputSignal(side) == clampedSignal) {
            return;
        }

        LOGGER.info("Set signal {} for side {} at {}", clampedSignal, side, pos);
        blockEntity.setOutputSignal(side, clampedSignal);
        world.updateNeighborsAt(pos, blockEntity.getBlockState().getBlock());
        world.updateNeighborsAt(pos.relative(side), blockEntity.getBlockState().getBlock());
    }

    @FunctionalInterface
    private interface Statement {
        void evaluate(EvaluationContext context);
    }

    private record EvaluationContext(Level world, BlockPos pos, int tick, Map<String, Object> variables) {
    }

    private interface Expression {
    }

    @FunctionalInterface
    private interface IntExpression extends Expression {
        int evaluate(EvaluationContext context);
    }

    @FunctionalInterface
    private interface BooleanExpression extends Expression {
        boolean evaluate(EvaluationContext context);
    }

    private record Token(String text, int position) {
    }

    private static final class Parser {
        private final String source;
        private final List<Token> tokens;
        private final Set<String> integerVariables = new HashSet<>();
        private final Set<String> booleanVariables = new HashSet<>();
        private int index;
        private boolean usesTime;

        private Parser(String source) {
            this.source = source;
            tokens = tokenize(source);
        }

        private List<Statement> parse() {
            while (match("\n")) {
            }
            if (isAtEnd()) {
                throw error("Expected an assignment");
            }

            List<Statement> parsedStatements = new ArrayList<>();
            Set<Direction> assignedOutputs = new HashSet<>();
            do {
                Token target = advance();
                Direction output = CONNECTORS.get(target.text());
                if (output != null) {
                    expect("=", "Expected '=' after output connector");
                    if (!assignedOutputs.add(output)) {
                        throw errorAt(target, "Output connector " + output + " already assigned");
                    }
                    Expression expression = parseConditional();
                    IntExpression value = requireInt(expression, currentPosition(), "Output expression must be an integer");
                    parsedStatements.add(context -> setSignalForSide(context.world(), context.pos(), output, value.evaluate(context)));
                    continue;
                }

                if (isIntegerVariable(target.text())) {
                    integerVariables.add(target.text());
                    expect("=", "Expected '=' after integer variable");
                    Expression expression = parseConditional();
                    IntExpression value = requireInt(expression, currentPosition(), "Integer variables can only be assigned integer expressions");
                    String name = target.text();
                    parsedStatements.add(context -> context.variables().put(name, value.evaluate(context)));
                    continue;
                }

                if (isBooleanVariable(target.text())) {
                    booleanVariables.add(target.text());
                    expect("=", "Expected '=' after boolean variable");
                    Expression expression = parseConditional();
                    BooleanExpression value = requireBoolean(expression, target, "Boolean variables can only be assigned boolean expressions");
                    String name = target.text();
                    parsedStatements.add(context -> context.variables().put(name, value.evaluate(context)));
                    continue;
                }

                throw errorAt(target, "Expected output connector cn, ce, cs, cw, cx, co or a local variable");
            } while (matchSeparator());
            if (!isAtEnd()) {
                throw error("Expected ';' or newline between assignments");
            }
            for (Direction direction : CONNECTORS.values()) {
                if (!assignedOutputs.contains(direction)) {
                    parsedStatements.add(context -> setSignalForSide(context.world(), context.pos(), direction, 0));
                }
            }
            return List.copyOf(parsedStatements);
        }

        private boolean matchSeparator() {
            boolean semicolon = match(";");
            boolean newline = false;
            while (match("\n")) {
                newline = true;
            }
            return semicolon || (newline && !isAtEnd());
        }

        private Expression parseConditional() {
            Expression condition = parseOrExpression();
            if (!match("?")) {
                return condition;
            }

            BooleanExpression booleanCondition = requireBoolean(condition, previous(), "Conditional condition must be boolean");
            Expression whenTrue = parseConditional();
            expect(":", "Expected ':' in conditional expression");
            Expression whenFalse = parseConditional();
            if (whenTrue instanceof IntExpression trueValue && whenFalse instanceof IntExpression falseValue) {
                return (IntExpression) context -> booleanCondition.evaluate(context) ? trueValue.evaluate(context) : falseValue.evaluate(context);
            }
            if (whenTrue instanceof BooleanExpression trueValue && whenFalse instanceof BooleanExpression falseValue) {
                return (BooleanExpression) context -> booleanCondition.evaluate(context) ? trueValue.evaluate(context) : falseValue.evaluate(context);
            }
            throw errorAt(currentPosition(), "Conditional branches must have the same type");
        }

        private Expression parseOrExpression() {
            Expression expression = parseAndExpression();
            while (match("or")) {
                Token operator = previous();
                BooleanExpression left = requireBoolean(expression, operator, "Operator 'or' requires boolean operands");
                BooleanExpression right = requireBoolean(parseAndExpression(), operator, "Operator 'or' requires boolean operands");
                expression = (BooleanExpression) context -> left.evaluate(context) || right.evaluate(context);
            }
            return expression;
        }

        private Expression parseAndExpression() {
            Expression expression = parseComparisonExpression();
            while (match("and")) {
                Token operator = previous();
                BooleanExpression left = requireBoolean(expression, operator, "Operator 'and' requires boolean operands");
                BooleanExpression right = requireBoolean(parseComparisonExpression(), operator, "Operator 'and' requires boolean operands");
                expression = (BooleanExpression) context -> left.evaluate(context) && right.evaluate(context);
            }
            return expression;
        }

        private Expression parseComparisonExpression() {
            Expression left = parseAdditiveExpression();
            if (!match(">", "<", ">=", "<=", "==")) {
                return left;
            }

            Token operator = previous();
            IntExpression leftValue = requireInt(left, operator.position(), "Comparison operators require integer operands");
            IntExpression rightValue = requireInt(parseAdditiveExpression(), operator.position(), "Comparison operators require integer operands");
            return (BooleanExpression) context -> {
                int leftResult = leftValue.evaluate(context);
                int rightResult = rightValue.evaluate(context);
                return switch (operator.text()) {
                    case ">" -> leftResult > rightResult;
                    case "<" -> leftResult < rightResult;
                    case ">=" -> leftResult >= rightResult;
                    case "<=" -> leftResult <= rightResult;
                    case "==" -> leftResult == rightResult;
                    default -> throw new IllegalStateException("Unknown comparison operator: " + operator.text());
                };
            };
        }

        private Expression parseAdditiveExpression() {
            Expression expression = parseMultiplicativeExpression();
            while (match("+", "-")) {
                Token operator = previous();
                IntExpression left = requireInt(expression, operator.position(), "Arithmetic operators require integer operands");
                IntExpression right = requireInt(parseMultiplicativeExpression(), operator.position(), "Arithmetic operators require integer operands");
                expression = (IntExpression) context -> switch (operator.text()) {
                    case "+" -> left.evaluate(context) + right.evaluate(context);
                    case "-" -> left.evaluate(context) - right.evaluate(context);
                    default -> throw new IllegalStateException("Unknown arithmetic operator: " + operator.text());
                };
            }
            return expression;
        }

        private Expression parseMultiplicativeExpression() {
            Expression expression = parseAtom();
            while (match("*", "/", "%")) {
                Token operator = previous();
                IntExpression left = requireInt(expression, operator.position(), "Arithmetic operators require integer operands");
                IntExpression right = requireInt(parseAtom(), operator.position(), "Arithmetic operators require integer operands");
                expression = (IntExpression) context -> {
                    int leftValue = left.evaluate(context);
                    int rightValue = right.evaluate(context);
                    return switch (operator.text()) {
                        case "*" -> leftValue * rightValue;
                        case "/" -> rightValue == 0 ? 0 : leftValue / rightValue;
                        case "%" -> leftValue % rightValue;
                        default -> throw new IllegalStateException("Unknown arithmetic operator: " + operator.text());
                    };
                };
            }
            return expression;
        }

        private Expression parseAtom() {
            if (match("(")) {
                Expression expression = parseConditional();
                expect(")", "Expected ')' after expression");
                return expression;
            }

            if (match("-")) {
                Token sign = previous();
                if (isAtEnd()) {
                    throw errorAt(sign, "Expected an integer literal after '-'");
                }
                Token token = advance();
                if (!token.text().chars().allMatch(Character::isDigit)) {
                    throw errorAt(token, "Expected an integer literal after '-'");
                }
                return parseIntegerLiteral(token, true, sign.position());
            }

            Token token = advance();
            if (token.text().equals("true")) {
                return (BooleanExpression) context -> true;
            }
            if (token.text().equals("false")) {
                return (BooleanExpression) context -> false;
            }

            if (token.text().equals("t")) {
                usesTime = true;
                return (IntExpression) context -> context.tick();
            }

            Direction connector = CONNECTORS.get(token.text());
            if (connector != null) {
                return (IntExpression) context -> getSignalFromSide(context.world(), context.pos(), connector);
            }

            if (isIntegerVariable(token.text())) {
                integerVariables.add(token.text());
                String name = token.text();
                return (IntExpression) context -> (Integer) context.variables().getOrDefault(name, 0);
            }

            if (isBooleanVariable(token.text())) {
                booleanVariables.add(token.text());
                String name = token.text();
                return (BooleanExpression) context -> (Boolean) context.variables().getOrDefault(name, false);
            }

            if (token.text().chars().allMatch(Character::isDigit)) {
                return parseIntegerLiteral(token, false, token.position());
            }

            throw errorAt(token, "Expected an integer or boolean expression");
        }

        private static boolean isIntegerVariable(String name) {
            return isLocalVariable(name, 'i');
        }

        private static boolean isBooleanVariable(String name) {
            return isLocalVariable(name, 'b');
        }

        private static boolean isLocalVariable(String name, char prefix) {
            return name.length() >= 2 && name.length() <= 6 && name.charAt(0) == prefix
                    && name.substring(1).chars().allMatch(Character::isLetterOrDigit);
        }

        private IntExpression parseIntegerLiteral(Token token, boolean negative, int position) {
            try {
                int literal = Integer.parseInt(token.text());
                if (negative) {
                    literal = -literal;
                }
                if (literal >= -9999 && literal <= 9999) {
                    int value = literal;
                    return context -> value;
                }
            } catch (NumberFormatException ignored) {
                // Report oversized literals through the same range error as other invalid values.
            }
            throw errorAt(position, "Integer literal must be between -9999 and 9999");
        }

        private IntExpression requireInt(Expression expression, int position, String message) {
            if (expression instanceof IntExpression intExpression) {
                return intExpression;
            }
            throw errorAt(position, message);
        }

        private BooleanExpression requireBoolean(Expression expression, Token token, String message) {
            if (expression instanceof BooleanExpression booleanExpression) {
                return booleanExpression;
            }
            throw errorAt(token, message);
        }

        private boolean expect(String text, String message) {
            if (match(text)) {
                return true;
            }
            throw error(message);
        }

        private boolean match(String... candidates) {
            if (isAtEnd()) {
                return false;
            }
            for (String candidate : candidates) {
                if (peek().text().equals(candidate)) {
                    index++;
                    return true;
                }
            }
            return false;
        }

        private Token advance() {
            if (isAtEnd()) {
                throw error("Unexpected end of program");
            }
            return tokens.get(index++);
        }

        private Token peek() {
            return tokens.get(index);
        }

        private Token previous() {
            return tokens.get(index - 1);
        }

        private int currentPosition() {
            return isAtEnd() ? source.length() : peek().position();
        }

        private boolean isAtEnd() {
            return index >= tokens.size();
        }

        private IllegalArgumentException error(String message) {
            return errorAt(currentPosition(), message);
        }

        private IllegalArgumentException errorAt(Token token, String message) {
            return errorAt(token.position(), message);
        }

        private IllegalArgumentException errorAt(int position, String message) {
            return new IllegalArgumentException(message + " at position " + position);
        }

        private static List<Token> tokenize(String source) {
            List<Token> tokens = new ArrayList<>();
            for (int position = 0; position < source.length(); ) {
                char character = source.charAt(position);
                if (character == '\r' || character == '\n') {
                    tokens.add(new Token("\n", position++));
                    if (character == '\r' && position < source.length() && source.charAt(position) == '\n') {
                        position++;
                    }
                    continue;
                }
                if (Character.isWhitespace(character)) {
                    position++;
                    continue;
                }

                int start = position;
                if (Character.isLetterOrDigit(character)) {
                    while (position < source.length() && Character.isLetterOrDigit(source.charAt(position))) {
                        position++;
                    }
                    tokens.add(new Token(source.substring(start, position), start));
                    continue;
                }

                if (position + 1 < source.length()) {
                    String pair = source.substring(position, position + 2);
                    if (pair.equals(">=") || pair.equals("<=") || pair.equals("==")) {
                        tokens.add(new Token(pair, position));
                        position += 2;
                        continue;
                    }
                }

                if ("=><();?:+-*/%".indexOf(character) >= 0) {
                    tokens.add(new Token(String.valueOf(character), position));
                    position++;
                    continue;
                }

                throw new IllegalArgumentException("Unexpected character '" + character + "' at position " + position);
            }
            return tokens;
        }
    }

}
