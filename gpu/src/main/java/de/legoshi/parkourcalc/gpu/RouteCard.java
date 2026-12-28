package de.legoshi.parkourcalc.gpu;

import static org.jocl.CL.*;

import de.legoshi.parkourcalc.core.concurrent.RunGroup;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import org.jocl.CL;
import org.jocl.CLException;
import org.jocl.Pointer;
import org.jocl.Sizeof;
import org.jocl.cl_command_queue;
import org.jocl.cl_context;
import org.jocl.cl_context_properties;
import org.jocl.cl_device_id;
import org.jocl.cl_event;
import org.jocl.cl_kernel;
import org.jocl.cl_mem;
import org.jocl.cl_platform_id;
import org.jocl.cl_program;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

public final class RouteCard {

    public interface Work {
        void open(RouteCard card, double share);

        boolean round(RouteCard card);
    }

    static final class Full extends RuntimeException {
        Full(String message) {
            super(message);
        }
    }

    public static final class Kernel {
        private final cl_kernel kernel;
        private int next;
        private long slice = FIRST_SLICE;
        private double best;
        private int launches;
        private int slow;

        private Kernel(cl_kernel kernel) {
            this.kernel = kernel;
        }
    }

    private final class Build implements Runnable {
        private final String more;
        private final CountDownLatch done = new CountDownLatch(1);
        private cl_program program;
        private RuntimeException fault;
        private boolean unwanted;

        private Build(String more) {
            this.more = more;
        }

        @Override
        public void run() {
            cl_program made = null;
            try {
                made = build(more);
            } catch (RuntimeException e) {
                fault = e;
            } catch (LinkageError e) {
                fault = new IllegalStateException(e);
            }
            keeps(made);
            done.countDown();
        }

        private synchronized void keeps(cl_program made) {
            if (unwanted && made != null) quietly(() -> clReleaseProgram(made));
            else program = made;
        }

        private synchronized void drops() {
            unwanted = true;
            if (program != null) quietly(() -> clReleaseProgram(program));
            program = null;
        }

        private void ends() {
            boolean interrupted = false;
            while (!isDone()) {
                try {
                    done.await();
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
            if (interrupted) Thread.currentThread().interrupt();
        }

        private boolean isDone() {
            return done.getCount() == 0L;
        }

        private cl_program get() {
            try {
                while (!done.await(LOOK_MILLIS, TimeUnit.MILLISECONDS)) {
                    if (over) throw new IllegalStateException(status);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("closed");
            }
            if (fault != null) throw fault;
            return program;
        }
    }

    static class Setup {
        String device = System.getProperty(OpenClContext.DEVICE_PROPERTY, "");
        boolean anyDevice = Boolean.getBoolean("pkc.route.cardAny");
        long hangNanos = 5_000_000_000L;
        double sliceMillis = Integer.getInteger("pkc.route.cardSliceMs", 5);

        String text() {
            return resource("route_tick.cl");
        }
    }

    static final String NO_OPENCL = "no graphics card with OpenCL";
    private static final int NO_PLATFORM = -1001;
    private static final String ON = "pkc.route.card";
    private static final String EXACT = " -cl-fp32-correctly-rounded-divide-sqrt";
    private static final String[] VARIANTS = {" -DLEAN -DNATIVE_F32", " -DLEAN"};
    private static final long FIRST_SLICE = 1024;
    private static final double TOO_LONG_MILLIS = 250.0;
    private static final int COLD_LAUNCHES = 2;
    private static final long GROWS = 4L;
    private static final int MOST_SLOW = 3;
    private static final double SLOWER = 4.0;
    private static final long MOST_REST_MILLIS = 50L;
    private static final int GLOBAL_PART = 4;
    private static final int TRIES = 3;
    private static final long IDLE_SECONDS = 30L;
    private static final long LOOK_MILLIS = 100L;

    private final MovementRules rules;
    private final Setup setup;
    private final LinkedBlockingQueue<Work> works = new LinkedBlockingQueue<>();
    private final Map<cl_mem, Long> buffers = new IdentityHashMap<>();
    private final Map<cl_kernel, Boolean> kernels = new IdentityHashMap<>();

    private final Map<String, Build> programs = new HashMap<>();
    private final List<Build> begun = new ArrayList<>();
    private final String[] soon;
    private final long began = System.nanoTime();

    private double longest;
    private double longestWait;
    private volatile String status = "starts";
    private volatile boolean ready;
    private volatile boolean over;
    private volatile long callSince;

    private cl_device_id device;
    private cl_context context;
    private cl_command_queue queue;
    private String options;
    private long mostBuffer;
    private long mostBytes;
    private long bytes;

    RouteCard(MovementRules rules, Setup setup, String... soon) {
        this.rules = rules;
        this.setup = setup;
        this.soon = soon;
    }

    public static RouteCard start(MovementRules rules, String... soon) {
        return start(rules, new Setup(), soon);
    }

    static RouteCard start(MovementRules rules, Setup setup, String... soon) {
        RouteCard card = new RouteCard(rules, setup, soon);
        if ("false".equals(System.getProperty(ON))) card.end("off");
        else {
            RunGroup.apart("pkc-route-card", card::lives).start();
        }
        return card;
    }

    static String flags(MovementRules rules) {
        if (rules == MovementRules.V1_8_9) return "";
        if (rules == MovementRules.V1_12_2) return " -DLATER";
        if (rules == MovementRules.V1_20_4) return " -DLATER -DCROUCH -DV1213 -DV1204";
        return " -DLATER -DCROUCH" + (rules == MovementRules.V1_21_3 ? " -DV1213" : " -DV263");
    }

    public boolean isReady() {
        if (over) return false;
        long since = callSince;
        if (since != 0L && ready && System.nanoTime() - since > setup.hangNanos) end("off, the card does not answer");
        return ready && !over;
    }

    public boolean isOver() {
        isReady();
        return over;
    }

    public String status() {
        isReady();
        return status;
    }

    public boolean offer(Work work) {
        return !isOver() && works.offer(work);
    }

    public void close() {
        end("closed");
    }

    private synchronized void end(String why) {
        if (over) return;
        over = true;
        status = why;
        System.out.println("[PKC-ROUTE] graphics card: " + why);
    }

    private void lives() {
        try {
            opens();
            while (!over) {
                Work work = works.poll(IDLE_SECONDS, TimeUnit.SECONDS);
                if (work != null) plays(work);
            }
        } catch (InterruptedException e) {
            end("closed");
        } catch (LinkageError e) {
            end("off, " + NO_OPENCL);
        } catch (RuntimeException e) {
            end("off, " + (isMissing(e) ? NO_OPENCL : reason(e)));
        } finally {
            end("closed");
            works.clear();
            leaves();
        }
    }

    private void opens() {
        CL.setExceptionsEnabled(true);
        device = pick();
        cl_platform_id platform = new cl_platform_id();
        clGetDeviceInfo(device, CL_DEVICE_PLATFORM, Sizeof.cl_platform_id, Pointer.to(platform), null);
        cl_context_properties properties = new cl_context_properties();
        properties.addProperty(CL_CONTEXT_PLATFORM, platform);
        context = clCreateContext(properties, 1, new cl_device_id[]{device}, null, null, null);
        queue = clCreateCommandQueue(context, device, CL_QUEUE_PROFILING_ENABLE, null);
        mostBuffer = OpenClContext.deviceLong(device, CL_DEVICE_MAX_MEM_ALLOC_SIZE);
        mostBytes = OpenClContext.deviceLong(device, CL_DEVICE_GLOBAL_MEM_SIZE) / GLOBAL_PART;
        boolean rounds = (OpenClContext.deviceLong(device, CL_DEVICE_SINGLE_FP_CONFIG) & CL_FP_CORRECTLY_ROUNDED_DIVIDE_SQRT) != 0;
        int wrong = 0;
        for (int i = rounds ? 0 : 1; i < VARIANTS.length && !over; i++) {
            options = "-cl-std=CL1.2" + (rounds ? EXACT : "") + VARIANTS[i] + flags(rules);
            for (String more : soon) builds(more);
            wrong = CardCheck.wrong(this, rules);
            clears();
            if (wrong == 0) {
                status = OpenClContext.deviceString(device, CL_DEVICE_NAME);
                ready = true;
                System.out.println("[PKC-ROUTE] graphics card: " + status + " ready after " + (System.nanoTime() - began) / 1_000_000L + " ms");
                return;
            }
            forgets();
        }
        if (!over) end("off, " + wrong + " of " + CardCheck.TICKS + " ticks differ from the game's");
    }

    private void plays(Work work) throws InterruptedException {
        double share = 1.0;
        for (int i = 1; !over; i++) {
            try {
                work.open(this, share);
                while (!over && work.round(this)) {
                    if (Thread.interrupted()) throw new InterruptedException();
                }
                return;
            } catch (CardWorld.Unfit e) {
                System.out.println("[PKC-ROUTE] graphics card: left out, " + e.getMessage());
                return;
            } catch (RuntimeException e) {
                if (!isFull(e) || i == TRIES) throw e;
                share /= 2.0;
            } finally {
                clears();
            }
        }
    }

    static boolean isFull(RuntimeException e) {
        if (e instanceof Full) return true;
        int code = e instanceof CLException ? ((CLException) e).getStatus() : CL_SUCCESS;
        return code == CL_MEM_OBJECT_ALLOCATION_FAILURE || code == CL_OUT_OF_RESOURCES || code == CL_OUT_OF_HOST_MEMORY
                || code == CL_INVALID_BUFFER_SIZE;
    }

    private static boolean isMissing(RuntimeException e) {
        return e instanceof CLException && ((CLException) e).getStatus() == NO_PLATFORM || e instanceof UnsupportedOperationException;
    }

    private static String reason(Throwable e) {
        String text = String.valueOf(e.getMessage()).trim();
        int line = text.indexOf('\n');
        return line < 0 ? text : text.substring(0, line);
    }

    private cl_device_id pick() {
        String why = NO_OPENCL;
        for (cl_platform_id p : OpenClContext.platforms()) {
            for (cl_device_id d : OpenClContext.devices(p)) {
                String name = OpenClContext.deviceString(d, CL_DEVICE_NAME);
                if (!name.toLowerCase(Locale.ROOT).contains(setup.device.toLowerCase(Locale.ROOT))) continue;
                if (!setup.anyDevice && (OpenClContext.deviceLong(d, CL_DEVICE_TYPE) & CL_DEVICE_TYPE_GPU) == 0) continue;
                if (OpenClContext.deviceLong(d, CL_DEVICE_DOUBLE_FP_CONFIG) == 0L) why = name + " has no 64 bit numbers";
                else return d;
            }
        }
        throw new IllegalStateException(why);
    }

    static String resource(String name) {
        try (InputStream in = RouteCard.class.getResourceAsStream(name)) {
            if (in == null) throw new IllegalStateException(name + " is missing");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] part = new byte[8192];
            for (int n = in.read(part); n >= 0; n = in.read(part)) out.write(part, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public Kernel kernel(String more, String name) {
        cl_kernel k = clCreateKernel(builds(more).get(), name, null);
        kernels.put(k, true);
        return new Kernel(k);
    }

    public boolean isBuilt(String more) {
        Build build = builds(more);
        return build.isDone() && build.fault == null;
    }

    public String fault(String more) {
        Build build = builds(more);
        return build.isDone() && build.fault != null ? reason(build.fault) : null;
    }

    private Build builds(String more) {
        Build build = programs.get(more);
        if (build != null) return build;
        build = new Build(more);
        programs.put(more, build);
        begun.add(build);
        Thread t = new Thread(build, "pkc-route-card-build");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
        return build;
    }

    private cl_program build(String more) {
        cl_program p = clCreateProgramWithSource(context, 1, new String[]{setup.text() + "\n" + more}, null, null);
        try {
            clBuildProgram(p, 1, new cl_device_id[]{device}, options, null, null);
        } catch (CLException e) {
            String log = OpenClContext.buildLog(p, device);
            clReleaseProgram(p);
            throw new IllegalStateException("the kernel does not build: " + log.replace('\n', ' '), e);
        }
        return p;
    }

    public Kernel arg(Kernel k, cl_mem... all) {
        for (cl_mem m : all) clSetKernelArg(k.kernel, k.next++, Sizeof.cl_mem, Pointer.to(m));
        return k;
    }

    public Kernel arg(Kernel k, int value) {
        clSetKernelArg(k.kernel, k.next++, Sizeof.cl_int, Pointer.to(new int[]{value}));
        return k;
    }

    public Kernel arg(Kernel k, long value) {
        clSetKernelArg(k.kernel, k.next++, Sizeof.cl_long, Pointer.to(new long[]{value}));
        return k;
    }

    public Kernel arg(Kernel k, float value) {
        clSetKernelArg(k.kernel, k.next++, Sizeof.cl_float, Pointer.to(new float[]{value}));
        return k;
    }

    public Kernel again(Kernel k) {
        k.next = 0;
        return k;
    }

    public cl_mem buffer(long size, Pointer data) {
        if (size > mostBuffer || bytes + size > mostBytes) {
            throw new Full((bytes + size >> 20) + " MB are too much for the card");
        }
        cl_mem m = clCreateBuffer(context, CL_MEM_READ_WRITE | (data == null ? 0L : CL_MEM_COPY_HOST_PTR), size, data, null);
        buffers.put(m, size);
        bytes += size;
        return m;
    }

    public void release(cl_mem m) {
        Long size = buffers.remove(m);
        if (size == null) return;
        bytes -= size;
        clReleaseMemObject(m);
    }

    public void read(cl_mem from, long size, Pointer to) {
        calls(() -> clEnqueueReadBuffer(queue, from, true, 0, size, to, 0, null, null));
    }

    public void write(cl_mem to, long size, Pointer from) {
        write(to, 0L, size, from);
    }

    public void write(cl_mem to, long at, long size, Pointer from) {
        calls(() -> clEnqueueWriteBuffer(queue, to, true, at, size, from, 0, null, null));
    }

    public void fill(cl_mem to, int value, long size) {
        calls(() -> clEnqueueFillBuffer(queue, to, Pointer.to(new int[]{value}), 4L, 0L, size, 0, null, null));
    }

    public void launch(Kernel k, long items, int local) {
        long at = 0;
        while (at < items && !over) {
            long left = (items - at + local - 1) / local * local;
            long n = Math.min(left, Math.max(local, k.slice / local * local));
            slices(k, n, local, plays(k, at, n, local));
            at += n;
        }
    }

    private double plays(Kernel k, long at, long n, int local) {
        long[] from = {at}, size = {n}, group = {local};
        long asked = System.nanoTime();
        double[] millis = new double[1];
        calls(() -> {
            cl_event done = new cl_event();
            clEnqueueNDRangeKernel(queue, k.kernel, 1, from, size, group, 0, null, done);
            clFinish(queue);
            millis[0] = Math.max(0.01, (time(done, CL_PROFILING_COMMAND_END) - time(done, CL_PROFILING_COMMAND_START)) / 1e6);
            clReleaseEvent(done);
        });
        longest = Math.max(longest, millis[0]);
        longestWait = Math.max(longestWait, (System.nanoTime() - asked) / 1e6 - millis[0]);
        return millis[0];
    }

    private static long time(cl_event done, int which) {
        long[] nanos = new long[1];
        clGetEventProfilingInfo(done, which, Sizeof.cl_ulong, Pointer.to(nanos), null);
        return nanos[0];
    }

    String longest() {
        return String.format(Locale.ROOT, "longest launch %.1f ms on the card, longest wait for one %.0f ms", longest, longestWait);
    }

    private void slices(Kernel k, long n, int local, double millis) {
        if (isCold(k)) return;
        judges(k, millis, n <= local);
        double rate = n / millis;
        long wanted = (long) (rate * setup.sliceMillis);
        if (wanted < k.slice) k.slice = Math.max(local, wanted);
        else if (n >= k.slice / local * local) k.slice = Math.min(wanted, GROWS * k.slice);
        rests(k, rate, millis, n >= FIRST_SLICE);
    }

    private static boolean isCold(Kernel k) {
        return ++k.launches <= COLD_LAUNCHES;
    }

    private static void judges(Kernel k, double millis, boolean smallest) {
        k.slow = millis > TOO_LONG_MILLIS && smallest ? k.slow + 1 : 0;
        if (k.slow >= MOST_SLOW) throw new IllegalStateException("one step takes " + Math.round(millis) + " ms");
    }

    private void rests(Kernel k, double rate, double millis, boolean counts) {
        if (counts) k.best = Math.max(rate, k.best);
        if (rate * SLOWER < k.best) rests(Math.min(MOST_REST_MILLIS, (long) millis + 1L));
    }

    private void rests(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    void calls(Runnable call) {
        callSince = System.nanoTime() | 1L;
        try {
            call.run();
        } finally {
            callSince = 0L;
        }
    }

    private void clears() {
        for (cl_mem m : buffers.keySet()) quietly(() -> clReleaseMemObject(m));
        for (cl_kernel k : kernels.keySet()) quietly(() -> clReleaseKernel(k));
        buffers.clear();
        kernels.clear();
        bytes = 0L;
    }

    private void forgets() {
        for (Build build : programs.values()) build.drops();
        programs.clear();
    }

    private void leaves() {
        clears();
        forgets();
        for (Build build : begun) build.ends();
        if (queue != null) quietly(() -> clReleaseCommandQueue(queue));
        if (context != null) quietly(() -> clReleaseContext(context));
    }

    private static void quietly(Runnable release) {
        try {
            release.run();
        } catch (RuntimeException | LinkageError ignored) {
        }
    }
}
