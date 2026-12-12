package de.hasait.mcmod.block;

import net.minecraft.DetectedVersion;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;

final class MinecraftTestBootstrap {

    private static boolean bootstrapped;

    private MinecraftTestBootstrap() {
    }

    static synchronized void bootstrap() {
        if (bootstrapped) {
            return;
        }

        SharedConstants.setVersion(DetectedVersion.tryDetectVersion());
        Bootstrap.bootStrap();
        bootstrapped = true;
    }
}