package query.utils;

import component.operator.in1.map.MapFunction;
import usecase.common.Tuple;

import java.util.Random;

import static query.utils.OperatorUtils.requireFinite;

/**
 * A stateful MapFunction that replaces an attribute's value with a moving
 * average
 * The average is calculated over the last N finite values encountered
 * in the stream
 *
 * This class is stateful and maintains an internal buffer of recent values
 */
public class ContinuousNumericNoiseFunction implements MapFunction<Tuple, Tuple> {

    private final Random random;
    private final String field;
    private final double percentage;

    public ContinuousNumericNoiseFunction(String field, double percentage, long seed) {
        this.random = new Random(seed);
        this.field = field;
        this.percentage = percentage;
    }

    @Override
    public Tuple apply(Tuple in) {
        if (in == null)
            return null;
        double v = requireFinite(field, in.lookup(field));
        Tuple out = new Tuple(in);
        out.set(field, v + random.nextGaussian() * percentage * Math.abs(v));
        return out;
    }

}
