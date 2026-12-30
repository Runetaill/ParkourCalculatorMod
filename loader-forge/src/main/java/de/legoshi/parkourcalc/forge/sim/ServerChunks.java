package de.legoshi.parkourcalc.forge.sim;

import com.google.common.util.concurrent.ListenableFuture;
import de.legoshi.parkourcalc.forge.ReplayLockstep;
import de.legoshi.parkourcalc.forge.ServerTaskPump;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class ServerChunks {

    private static final long WANTED_NANOS = 1_000_000_000L;
    private static final long LOOK_MILLIS = 50L;
    private static final int MOST_AT_ONCE = 16;

    private static volatile long wantedAt = System.nanoTime() - WANTED_NANOS;

    private ServerChunks() {
    }

    public static boolean areWanted() {
        return System.nanoTime() - wantedAt < WANTED_NANOS;
    }

    public static void load(World world, int minX, int minZ, int maxX, int maxZ) {
        if (!(world instanceof WorldServer)) return;
        WorldServer server = (WorldServer) world;
        List<int[]> missing = Collections.emptyList();
        for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
                if (isLoaded(server, cx, cz)) continue;
                if (missing.isEmpty()) missing = new ArrayList<int[]>();
                missing.add(new int[]{cx, cz});
            }
        }
        for (int i = 0; i < missing.size(); i += MOST_AT_ONCE) {
            load(server, missing.subList(i, Math.min(missing.size(), i + MOST_AT_ONCE)));
        }
    }

    private static void load(final WorldServer world, final List<int[]> missing) {
        Runnable loads = new Runnable() {
            @Override
            public void run() {
                for (int[] c : missing) provide(world, c[0], c[1]);
            }
        };
        MinecraftServer server = world.getMinecraftServer();
        if (server.isCallingFromMinecraftThread() || BlockOverridePlacer.PLACING.isHeldByCurrentThread()) {
            loads.run();
            return;
        }
        wantedAt = System.nanoTime();
        ListenableFuture<Object> loaded = server.addScheduledTask(loads);
        while (server.isServerRunning() && !server.isServerStopped()) {
            wantedAt = System.nanoTime();
            ServerTaskPump.wakeServer();
            ReplayLockstep.wakeServer();
            try {
                loaded.get(LOOK_MILLIS, TimeUnit.MILLISECONDS);
                return;
            } catch (TimeoutException e) {
                continue;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (ExecutionException e) {
                throw new IllegalStateException("a chunk can not be loaded", e.getCause());
            }
        }
    }

    private static boolean isLoaded(WorldServer world, int cx, int cz) {
        //? if >=1.12 {
        return world.getChunkProvider().getLoadedChunk(cx, cz) != null;
        //?} else {
        /*return world.theChunkProviderServer.chunkExists(cx, cz);
        *///?}
    }

    private static void provide(WorldServer world, int cx, int cz) {
        //? if >=1.12 {
        world.getChunkProvider().provideChunk(cx, cz);
        //?} else {
        /*world.theChunkProviderServer.provideChunk(cx, cz);
        *///?}
    }
}
