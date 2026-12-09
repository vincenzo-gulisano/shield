package usecase.common.parallel;

import common.tuple.BaseRichTuple;
import component.StreamConsumer;
import component.StreamProducer;
import component.operator.Operator;
import component.operator.router.HashBasedRouterOperator;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import query.Query;

/**
 * Builds the replicas of a target-query operator and connects consecutive operators of any
 * parallelism degrees.
 *
 * <p>Between a producer with n replicas and a consumer with m replicas:
 * <ul>
 *   <li>1 -> 1: a single stream, exactly as in the sequential query;</li>
 *   <li>1 -> m: a hash router on the tuple key feeding the m replicas;</li>
 *   <li>n -> 1: a ScaleGate merging the n replicas by timestamp;</li>
 *   <li>n -> m: a hash router after each producer replica and, in front of each consumer
 *       replica, a ScaleGate merging the n routers by timestamp.</li>
 * </ul>
 * Routing every operator (stateless ones included) by key hash makes the tuples each replica
 * receives independent of thread scheduling. A producer with several outputs (e.g. a conditional
 * router) is connected one output at a time, in the order of its outputs.
 */
public final class ParallelWiring {

    private ParallelWiring() {
    }

    /**
     * Adds {@code degree} replicas, created by {@code factory} from their id. With degree 1 the
     * only replica has id {@code id}, as in the sequential query; otherwise ids are {@code id_i}.
     * The factory must add the operator to the query and create fresh state for every replica.
     */
    public static <IN, OUT> List<Operator<IN, OUT>> replicas(
            String id,
            int degree,
            Function<String, Operator<IN, OUT>> factory) {
        if (degree < 1) {
            throw new IllegalArgumentException("Parallelism degree must be at least 1");
        }
        List<Operator<IN, OUT>> replicas = new ArrayList<>(degree);
        if (degree == 1) {
            replicas.add(factory.apply(id));
        } else {
            for (int i = 0; i < degree; i++) {
                replicas.add(factory.apply(id + "_" + i));
            }
        }
        return replicas;
    }

    /** Connects every producer replica to the consumer replicas, as described in the class comment. */
    public static <T extends BaseRichTuple> void connect(
            Query query,
            List<? extends StreamProducer<T>> producers,
            List<? extends StreamConsumer<T>> consumers) {
        if (producers.isEmpty() || consumers.isEmpty()) {
            throw new IllegalArgumentException("Producers and consumers cannot be empty");
        }
        if (producers.size() == 1 && consumers.size() == 1) {
            query.connect(producers.get(0), consumers.get(0));
        } else if (producers.size() == 1) {
            query.connectKeyBy(producers.get(0), consumers);
        } else if (consumers.size() == 1) {
            query.connect(producers, consumers.get(0));
        } else {
            List<Operator<T, T>> routers = new ArrayList<>(producers.size());
            for (StreamProducer<T> producer : producers) {
                Operator<T, T> router = query.addOperator(
                        new HashBasedRouterOperator<T>(producer.getId() + "_router-" + consumers.get(0).getId()));
                query.connect(producer, router);
                routers.add(router);
            }
            // Each connect adds the consumer's ScaleGate as the next output of every router, so output j
            // of every router feeds consumer j. Routers send a tuple to output floorMod(key hash, m),
            // hence a key reaches the same consumer replica whichever producer replica it comes from.
            for (StreamConsumer<T> consumer : consumers) {
                query.connect(routers, consumer);
            }
        }
    }
}
