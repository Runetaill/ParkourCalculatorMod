package de.legoshi.parkourcalc.core.route.far;

import java.util.List;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

final class StepLaunches {

    private static final long REST_MICROS = 200L;

    static final class Job {
        private final StepLand.Node node;
        private final double bounce;
        private double there;
        private final AtomicBoolean taken = new AtomicBoolean();
        private Job before;
        private volatile boolean done;
        private volatile StepLand.Launch launch;

        private Job(StepLand.Node node, double bounce, double there) {
            this.node = node;
            this.bounce = bounce;
            this.there = there;
        }
    }

    private static final class Turn implements Comparable<Turn> {
        private final Job job;
        private final double rank;

        private Turn(Job job, double rank) {
            this.job = job;
            this.rank = rank;
        }

        @Override
        public int compareTo(Turn other) {
            return Double.compare(rank, other.rank);
        }
    }

    private final StepLand land;
    private final StepCrew crew;
    private final PriorityBlockingQueue<Turn> open = new PriorityBlockingQueue<Turn>();
    private final boolean alone;
    private List<Thread> helpers;
    private volatile double most = Double.POSITIVE_INFINITY;
    private volatile boolean over;

    StepLaunches(StepLand land, StepCrew crew) {
        this.land = land;
        this.crew = crew;
        this.alone = crew.hands() <= 1;
    }

    void upTo(double rank) {
        most = rank;
    }

    void soon(StepLand.Node node, double bounce, double there) {
        if (!alone && land.launches(node, bounce)) {
            job(node, bounce, there, true);
        }
    }

    private Job job(StepLand.Node node, double bounce, double there, boolean waits) {
        Job out;
        synchronized (node) {
            out = node.jobs;
            while (out != null && out.bounce != bounce) {
                out = out.before;
            }
            if (out != null && (there >= out.there || out.taken.get())) {
                return out;
            }
            if (out == null) {
                out = new Job(node, bounce, there);
                out.before = node.jobs;
                node.jobs = out;
            }
            out.there = there;
        }
        if (waits) {
            open.add(new Turn(out, there + land.onward(node)));
        }
        return out;
    }

    StepLand.Launch launch(StepLand.Node node, double there) {
        if (alone) {
            return land.launched(node, node.bounce, StepDoors.NONE);
        }
        if (helpers == null) {
            helpers = crew.helps(this::helps);
        }
        Job job = job(node, node.bounce, there, false);
        if (job.taken.compareAndSet(false, true)) {
            flies(job);
        }
        while (!job.done) {
            helps(open.poll());
        }
        StepLand.Launch out = job.launch;
        job.launch = null;
        return out == null ? land.launched(node, node.bounce, StepDoors.NONE) : out;
    }

    private void helps() {
        while (!over) {
            try {
                helps(open.poll(REST_MICROS, TimeUnit.MICROSECONDS));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private void helps(Turn turn) {
        if (turn == null) {
            Thread.yield();
        } else if (turn.rank <= most && turn.job.taken.compareAndSet(false, true)) {
            flies(turn.job);
        }
    }

    private void flies(Job job) {
        try {
            StepLand.Launch out = land.launched(job.node, job.bounce, StepDoors.NONE);
            double there;
            synchronized (job.node) {
                there = job.there;
            }
            job.launch = out;
            out.tells(this, there);
        } finally {
            job.done = true;
        }
    }

    void ends() {
        over = true;
        if (helpers != null) {
            crew.waits(helpers);
        }
    }
}
