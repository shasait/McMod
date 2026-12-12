package de.hasait.mcmod.block;

import static org.junit.jupiter.api.Assertions.assertThrows;

import net.minecraft.core.BlockPos;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class RedstoneProcessorNetworkingTest {

    @BeforeAll
    static void bootstrapMinecraft() {
        MinecraftTestBootstrap.bootstrap();
    }

    @Test
    void rejectsOversizedProgramPayloads() {
        String source = "x".repeat(RedstoneProcessorProgram.MAX_PROGRAM_LENGTH + 1);

        assertThrows(IllegalArgumentException.class,
                () -> new RedstoneProcessorNetworking.EditorUpdatePayload(BlockPos.ZERO, source));
    }
}