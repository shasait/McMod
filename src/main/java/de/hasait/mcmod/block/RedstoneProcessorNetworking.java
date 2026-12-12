package de.hasait.mcmod.block;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import de.hasait.mcmod.McMod;

/** Handles opening and updating per-block redstone processor programs. */
public final class RedstoneProcessorNetworking {

    public record EditorOpenPayload(BlockPos pos, String program) implements CustomPacketPayload {
        public static final Type<EditorOpenPayload> TYPE = new Type<>(McMod.id("redstone_processor_open"));
        public static final StreamCodec<RegistryFriendlyByteBuf, EditorOpenPayload> CODEC = StreamCodec.of(
                (buf, payload) -> {
                    buf.writeBlockPos(payload.pos());
                    buf.writeUtf(payload.program(), RedstoneProcessorProgram.MAX_PROGRAM_LENGTH);
                },
                buf -> new EditorOpenPayload(buf.readBlockPos(), buf.readUtf(RedstoneProcessorProgram.MAX_PROGRAM_LENGTH))
        );

        public EditorOpenPayload {
            validateSource(program);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record EditorUpdatePayload(BlockPos pos, String program) implements CustomPacketPayload {
        public static final Type<EditorUpdatePayload> TYPE = new Type<>(McMod.id("redstone_processor_update"));
        public static final StreamCodec<RegistryFriendlyByteBuf, EditorUpdatePayload> CODEC = StreamCodec.of(
                (buf, payload) -> {
                    buf.writeBlockPos(payload.pos());
                    buf.writeUtf(payload.program(), RedstoneProcessorProgram.MAX_PROGRAM_LENGTH);
                },
                buf -> new EditorUpdatePayload(buf.readBlockPos(), buf.readUtf(RedstoneProcessorProgram.MAX_PROGRAM_LENGTH))
        );

        public EditorUpdatePayload {
            validateSource(program);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record EditorResultPayload(BlockPos pos, String program, boolean accepted, String message) implements CustomPacketPayload {
        public static final Type<EditorResultPayload> TYPE = new Type<>(McMod.id("redstone_processor_result"));
        private static final int MAX_MESSAGE_LENGTH = 256;
        public static final StreamCodec<RegistryFriendlyByteBuf, EditorResultPayload> CODEC = StreamCodec.of(
                (buf, payload) -> {
                    buf.writeBlockPos(payload.pos());
                    buf.writeUtf(payload.program(), RedstoneProcessorProgram.MAX_PROGRAM_LENGTH);
                    buf.writeBoolean(payload.accepted());
                    buf.writeUtf(payload.message(), MAX_MESSAGE_LENGTH);
                },
                buf -> new EditorResultPayload(
                        buf.readBlockPos(),
                        buf.readUtf(RedstoneProcessorProgram.MAX_PROGRAM_LENGTH),
                        buf.readBoolean(),
                        buf.readUtf(MAX_MESSAGE_LENGTH)
                )
        );

        public EditorResultPayload {
            validateSource(program);
            if (message == null || message.length() > MAX_MESSAGE_LENGTH) {
                throw new IllegalArgumentException("Editor result message is too long");
            }
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private RedstoneProcessorNetworking() {
    }

    public static void registerPayloads() {
        PayloadTypeRegistry.clientboundPlay().register(EditorOpenPayload.TYPE, EditorOpenPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(EditorUpdatePayload.TYPE, EditorUpdatePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(EditorResultPayload.TYPE, EditorResultPayload.CODEC);
    }

    public static void registerServerHandlers() {
        ServerPlayNetworking.registerGlobalReceiver(EditorUpdatePayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            context.server().execute(() -> handleUpdate(player, payload));
        });
    }

    public static void openEditor(ServerPlayer player, BlockPos pos, String source) {
        if (ServerPlayNetworking.canSend(player, EditorOpenPayload.TYPE)) {
            ServerPlayNetworking.send(player, new EditorOpenPayload(pos, source));
        }
    }

    static void handleUpdate(ServerPlayer player, EditorUpdatePayload payload) {
        BlockPos pos = payload.pos();
        Level level = player.level();
        if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 64.0
                || !level.hasChunkAt(pos)
                || !level.getBlockState(pos).is(ModBlocks.REDSTONE_PROCESSOR)
                || !(level.getBlockEntity(pos) instanceof RedstoneProcessorBlockEntity blockEntity)) {
            sendResult(player, pos, "", false, "Processor is unavailable or out of reach");
            return;
        }

        try {
            blockEntity.setProgram(payload.program());
            sendResult(player, pos, blockEntity.getProgram(), true, "Program saved");
        } catch (IllegalArgumentException exception) {
            sendResult(player, pos, blockEntity.getProgram(), false, exception.getMessage());
        }
    }

    private static void sendResult(ServerPlayer player, BlockPos pos, String source, boolean accepted, String message) {
        if (ServerPlayNetworking.canSend(player, EditorResultPayload.TYPE)) {
            String safeMessage = message == null ? "Program update failed" : message;
            if (safeMessage.length() > EditorResultPayload.MAX_MESSAGE_LENGTH) {
                safeMessage = safeMessage.substring(0, EditorResultPayload.MAX_MESSAGE_LENGTH);
            }
            ServerPlayNetworking.send(player, new EditorResultPayload(pos, source, accepted, safeMessage));
        }
    }

    private static void validateSource(String source) {
        if (source == null) {
            throw new IllegalArgumentException("Program must not be null");
        }
        if (source.length() > RedstoneProcessorProgram.MAX_PROGRAM_LENGTH) {
            throw new IllegalArgumentException("Program exceeds the maximum length of " + RedstoneProcessorProgram.MAX_PROGRAM_LENGTH + " characters");
        }
    }
}