package de.legoshi.parkourcalc.core.route.model;

import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

public final class Once {

    private Once() {
    }

    public static <T> Comparator<T> by(ToDoubleFunction<? super T> worth) {
        Map<T, Double> known = new IdentityHashMap<T, Double>();
        return Comparator.comparingDouble(one -> known.computeIfAbsent(one, worth::applyAsDouble));
    }

    public static <T> Comparator<T> first(Predicate<? super T> wanted) {
        return by(one -> wanted.test(one) ? 0.0 : 1.0);
    }
}
