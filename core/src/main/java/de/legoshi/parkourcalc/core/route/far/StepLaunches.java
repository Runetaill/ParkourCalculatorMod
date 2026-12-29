package de.legoshi.parkourcalc.core.route.far;

import java.util.List;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

final class StepLaunches {

    private static final long REST_MICROS = 200L;

    static final class Job implements Comparable<Job> {
        private final StepLand.Node node;
        private final double bounce;
        private final double there;
        private final double rank;
        private final AtomicBoolean taken = new AtomicBoolean();
        private Job before;
        private volatile boolean done;
        private volatile StepLand.Launch launch;

        private Job(StepLand.Node node, double bounce, double there, double rank) {
            this.node = node;
            this.bounce = bounce;
            this.there = there;
            this.rank = rank;
        }

        @Override
        public int compareTo(Job other) {
            return Double.compare(rank, other.rank);
        }
    }

    private final StepLand land;
    private final StepCrew crew;
    private final PriorityBlockingQueue<Job> open = new PriorityBlockingQueue<Job>();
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
            for (Job known = node.jobs; known != null; known = known.before) {
                if (known.bounce == bounce) {
                    return known;
                }
            }
            out = new Job(node, bounce, there, there + land.onward(node));
            out.before = node.jobs;
            node.jobs = out;
        }
        if (waits) {
            open.add(out);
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

    private void helps(Job job) {
        if (job == null) {
            Thread.yield();
        } else if (job.rank <= most && job.taken.compareAndSet(false, true)) {
            flies(job);
        }
    }

    private void flies(Job job) {
        try {
            StepLand.Launch out = land.launched(job.node, job.bounce, StepDoors.NONE);
            job.launch = out;
            out.tells(this, job.there);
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
