package dev.otectus.mcaactivities.core.scheduling;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Consumer;

/**
 * Bounded task queue protecting server tick budgets under high village/modpack load.
 */
public final class BoundedWorkQueue<T> {
    private final int maxCapacity;
    private final Deque<T> queue = new ArrayDeque<>();
    private long droppedCount;
    private long processedCount;

    public BoundedWorkQueue(int maxCapacity) {
        if (maxCapacity < 1) {
            throw new IllegalArgumentException("maxCapacity must be >= 1");
        }
        this.maxCapacity = maxCapacity;
    }

    public boolean offer(T item) {
        if (item == null) {
            return false;
        }
        if (queue.size() >= maxCapacity) {
            droppedCount++;
            return false;
        }
        queue.addLast(item);
        return true;
    }

    public int drainUpTo(int budget, Consumer<T> consumer) {
        int count = 0;
        while (count < budget && !queue.isEmpty()) {
            T next = queue.pollFirst();
            consumer.accept(next);
            processedCount++;
            count++;
        }
        return count;
    }

    public int size() {
        return queue.size();
    }

    public long getDroppedCount() {
        return droppedCount;
    }

    public long getProcessedCount() {
        return processedCount;
    }

    public void clear() {
        queue.clear();
    }
}
