package usecase.common.flow;

import common.util.backoff.Backoff;
import component.StreamConsumer;
import component.StreamProducer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import stream.MWMRStream;
import stream.Stream;
import stream.StreamFactory;

public final class InstrumentedStreamFactory implements StreamFactory {

    private final StreamFactory delegate;
    private final StreamFlowInstrumentation instrumentation;

    public InstrumentedStreamFactory(StreamFactory delegate, StreamFlowInstrumentation instrumentation) {
        this.delegate = delegate;
        this.instrumentation = instrumentation;
    }

    @Override
    public <T> Stream<T> newStream(
            StreamProducer<T> producer,
            StreamConsumer<T> consumer,
            int capacity,
            Backoff backoff) {
        Stream<T> stream = delegate.newStream(producer, consumer, capacity, backoff);
        int row = instrumentation.registerStream(streamName(producer, consumer, stream));
        return new InstrumentedStream<>(stream, instrumentation, row);
    }

    @Override
    public <T extends Comparable<? super T>> MWMRStream<T> newMWMRStream(
            List<? extends StreamProducer<T>> producers,
            List<? extends StreamConsumer<T>> consumers,
            int maxLevels,
            Backoff backoff) {
        MWMRStream<T> stream = delegate.newMWMRStream(producers, consumers, maxLevels, backoff);
        String consumerIds = consumers.stream().map(StreamConsumer::getId).collect(Collectors.joining(","));
        Map<Integer, Integer> rowsByProducerIndex = new LinkedHashMap<>();
        for (StreamProducer<T> producer : producers) {
            String name = stream.getId() + " (" + producer.getId() + " -> " + consumerIds + ")";
            rowsByProducerIndex.put(producer.getIndex(), instrumentation.registerStream(name));
        }
        return new InstrumentedMWMRStream<>(stream, instrumentation, rowsByProducerIndex);
    }

    private static String streamName(StreamProducer<?> producer, StreamConsumer<?> consumer, Stream<?> stream) {
        return stream.getId() + " (" + producer.getId() + " -> " + consumer.getId() + ")";
    }
}
