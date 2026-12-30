package de.legoshi.parkourcalc.forge.sim;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class ServerChunks {

    private static final long LOOK_MILLIS = 50L;
    private static final long REST_MILLIS = 20L;
    private static final long MOST_NANOS = 1_000_000_000L;
    private static final int MOST_AT_ONCE = 16;
    private static final LinkedBlockingQueue<FutureTask<?>> WAITING = new LinkedBlockingQueue<FutureTask<?>>();
    private static final Runnable SERVES = new Runnable() {
        @Override
        public void run() {
            serves();
        }
    };

    private static volatile boolean ready;

    private ServerChunks() {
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
        FutureTask<Object> loads = new FutureTask<Object>(new Runnable() {
            @Override
            public void run() {
                for (int[] c : missing) provide(world, c[0], c[1]);
            }
        }, null);
        MinecraftServer server = world.getMinecraftServer();
        if (server.isCallingFromMinecraftThread() || BlockOverridePlacer.PLACING.isHeldByCurrentThread()) {
            loads.run();
        } else {
            WAITING.add(loads);
            if (!ready) server.addScheduledTask(SERVES);
        }
        while (server.isServerRunning() && !server.isServerStopped() || loads.isDone()) {
            try {
                loads.get(LOOK_MILLIS, TimeUnit.MILLISECONDS);
                return;
            } catch (TimeoutException e) {
                continue;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (ExecutionException e) {
                throw new IllegalStateException("a chunk can not be loaded", e.getCause());
            }
        }
        WAITING.remove(loads);
    }

    private static void serves() {
        long until = System.nanoTime() + MOST_NANOS;
        ready = true;
        try {
            FutureTask<?> next = WAITING.poll();
            while (next != null) {
                next.run();
                next = System.nanoTime() < until ? WAITING.poll(REST_MILLIS, TimeUnit.MILLISECONDS) : null;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            ready = false;
        }
        for (FutureTask<?> last = WAITING.poll(); last != null; last = WAITING.poll()) last.run();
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
