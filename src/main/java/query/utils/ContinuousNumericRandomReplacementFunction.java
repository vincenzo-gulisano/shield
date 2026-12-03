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
public class ContinuousNumericRandomReplacementFunction implements MapFunction<Tuple, Tuple> {

    private final String field;
    private double min = Double.MAX_VALUE;
    private double max = Double.MIN_VALUE;
    private final Random random;

    public ContinuousNumericRandomReplacementFunction(String field, long seed) {
        this.field = field;
        this.random = new Random(seed);
    }

    // Applies the moving average transformation to a single event
    @Override
    public Tuple apply(Tuple in) {
        if (in == null) {
            return null;
        }

        // Extract the value of the target attribute from the current event
        double currentValue = requireFinite(field, in.lookup(field));

        // Update the min and max values
        if (currentValue < min) {
            min = currentValue;
        }
        if (currentValue > max) {
            max = currentValue;
        }

        // Create a copy of the event and set the calculated transformation on the
        // corresponding attribute
        Tuple out = new Tuple(in);
        if (max > min) {
            out.set(field, min + random.nextDouble() * (max - min));
        }
        return out;
    }

}
