package de.legoshi.parkourcalc.core.route.far;

enum StepPrices {

    LEARNED {
        @Override
        double cost(StepMap.Step step, double speed) {
            return step.cost(speed);
        }

        @Override
        double weakest(StepMap.Step step) {
            return step.weakest();
        }

        @Override
        double unfailed(StepMap.Step step) {
            return step.unfailed();
        }

        @Override
        double cheaper(StepMap.Step step, double speed) {
            return step.landed() ? Double.POSITIVE_INFINITY : step.weighed.cheaper(speed);
        }

        @Override
        boolean carried(StepMap.Step step, double speed) {
            return step.carried(speed);
        }

        @Override
        double springs(StepMap.Step step) {
            return step.springs();
        }

        @Override
        double stronger(StepMap.Step step) {
            return step.stronger();
        }

        @Override
        double after(StepMap.Step step) {
            return step.after();
        }
    },

    UNTRIED {
        @Override
        double cost(StepMap.Step step, double speed) {
            return step.untriedCost();
        }

        @Override
        double weakest(StepMap.Step step) {
            return step.needs();
        }

        @Override
        double unfailed(StepMap.Step step) {
            return 0.0;
        }

        @Override
        double cheaper(StepMap.Step step, double speed) {
            return Double.POSITIVE_INFINITY;
        }

        @Override
        boolean carried(StepMap.Step step, double speed) {
            return step.carriedUp(speed);
        }

        @Override
        double springs(StepMap.Step step) {
            return step.bounce;
        }

        @Override
        double stronger(StepMap.Step step) {
            return 0.0;
        }

        @Override
        double after(StepMap.Step step) {
            return 0.0;
        }
    };

    abstract double cost(StepMap.Step step, double speed);

    abstract double weakest(StepMap.Step step);

    abstract double unfailed(StepMap.Step step);

    abstract double cheaper(StepMap.Step step, double speed);

    abstract boolean carried(StepMap.Step step, double speed);

    abstract double springs(StepMap.Step step);

    abstract double stronger(StepMap.Step step);

    abstract double after(StepMap.Step step);

    final double bouncing(StepMap.Step step, double least) {
        return Math.max(weakest(step), step.bounced(least));
    }
}
