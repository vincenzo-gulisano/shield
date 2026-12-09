package usecase.common.flow;

import component.StreamConsumer;
import component.StreamProducer;
import java.util.List;
import java.util.Map;
import stream.MWMRStream;

/**
 * Instrumented many-writers stream (e.g. a ScaleGate merging operator replicas).
 *
 * <p>Each writer gets its own instrumentation row, so the profile records the flow from every
 * upstream replica separately, as for one-to-one streams.
 */
final class InstrumentedMWMRStream<T> implements MWMRStream<T> {

    private final MWMRStream<T> delegate;
    private final StreamFlowInstrumentation instrumentation;
    private final Map<Integer, Integer> rowsByProducerIndex;

    InstrumentedMWMRStream(
            MWMRStream<T> delegate,
            StreamFlowInstrumentation instrumentation,
            Map<Integer, Integer> rowsByProducerIndex) {
        this.delegate = delegate;
        this.instrumentation = instrumentation;
        this.rowsByProducerIndex = Map.copyOf(rowsByProducerIndex);
    }

    @Override
    public void registerProducer(StreamProducer<T> producer) {
        delegate.registerProducer(producer);
    }

    @Override
    public void registerConsumer(StreamConsumer<T> consumer) {
        delegate.registerConsumer(consumer);
    }

    @Override
    public void addTuple(T tuple, int producerIndex) {
        delegate.addTuple(tuple, producerIndex);
        instrumentation.record(row(producerIndex), tuple);
    }

    @Override
    public boolean offer(T tuple, int producerIndex) {
        boolean accepted = delegate.offer(tuple, producerIndex);
        if (accepted) {
            instrumentation.record(row(producerIndex), tuple);
        }
        return accepted;
    }

    private int row(int producerIndex) {
        Integer row = rowsByProducerIndex.get(producerIndex);
        if (row == null) {
            throw new IllegalStateException("Unknown producer index " + producerIndex + " for stream " + getId());
        }
        return row;
    }

    @Override
    public T getNextTuple(int consumerIndex) {
        return delegate.getNextTuple(consumerIndex);
    }

    @Override
    public T peek(int consumerIndex) {
        return delegate.peek(consumerIndex);
    }

    @Override
    public int remainingCapacity() {
        return delegate.remainingCapacity();
    }

    @Override
    public int size() {
        return delegate.size();
    }

    @Override
    public List<? extends StreamProducer<T>> producers() {
        return delegate.producers();
    }

    @Override
    public List<? extends StreamConsumer<T>> consumers() {
        return delegate.consumers();
    }

    @Override
    public void resetArrivalTime() {
        delegate.resetArrivalTime();
    }

    @Override
    public double averageArrivalTime() {
        return delegate.averageArrivalTime();
    }

    @Override
    public void flush() {
        delegate.flush();
    }

    @Override
    public void flush(int producerIndex) {
        delegate.flush(producerIndex);
    }

    @Override
    public void clear() {
        delegate.clear();
    }

    @Override
    public boolean isFlushed() {
        return delegate.isFlushed();
    }

    @Override
    public void enable() {
        delegate.enable();
    }

    @Override
    public boolean isEnabled() {
        return delegate.isEnabled();
    }

    @Override
    public void disable() {
        delegate.disable();
    }

    @Override
    public String getId() {
        return delegate.getId();
    }

    @Override
    public int getIndex() {
        return delegate.getIndex();
    }

    @Override
    public String toString() {
        return delegate.toString();
    }
}
