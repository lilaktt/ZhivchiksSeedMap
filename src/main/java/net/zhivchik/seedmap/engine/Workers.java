package net.zhivchik.seedmap.engine;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

public final class Workers {
    public static final double PRIORITY_SEARCH = -1.0e12;

    private static final AtomicLong SEQ = new AtomicLong();
    private static final AtomicInteger ACTIVE = new AtomicInteger();
    private static volatile ThreadPoolExecutor pool;

    private Workers() {}

    private static final class Task implements Runnable, Comparable<Task> {
        final double priority;
        final long seq = SEQ.incrementAndGet();
        final Runnable body;
        final CompletableFuture<?> future;

        Task(double priority, Runnable body, CompletableFuture<?> future) {
            this.priority = priority;
            this.body = body;
            this.future = future;
        }

        @Override
        public void run() {
            ACTIVE.incrementAndGet();
            try {
                body.run();
            } catch (Throwable t) {
                SeedMapLog.error("Background task failed", t);
            } finally {
                ACTIVE.decrementAndGet();
            }
        }

        @Override
        public int compareTo(Task o) {
            int c = Double.compare(priority, o.priority);
            return c != 0 ? c : Long.compare(seq, o.seq);
        }
    }

    private static ThreadPoolExecutor pool() {
        ThreadPoolExecutor p = pool;
        if (p == null || p.isShutdown()) {
            synchronized (Workers.class) {
                p = pool;
                if (p == null || p.isShutdown()) {
                    int threads = threadCount();
                    AtomicInteger n = new AtomicInteger();
                    p = new ThreadPoolExecutor(threads, threads, 30, TimeUnit.SECONDS, new PriorityBlockingQueue<>(), r -> {
                        Thread t = new Thread(r, "Zhivchik-SeedMap-" + n.incrementAndGet());
                        t.setDaemon(true);
                        t.setPriority(Thread.NORM_PRIORITY - 1);
                        return t;
                    });
                    p.allowCoreThreadTimeOut(true);
                    pool = p;
                }
            }
        }
        return p;
    }

    public static int threadCount() {
        int cores = Runtime.getRuntime().availableProcessors();
        return Math.max(1, Math.min(12, cores - 2));
    }

    public static void execute(double priority, Runnable r) {
        pool().execute(new Task(priority, r, null));
    }

    public static <T> CompletableFuture<T> submit(double priority, Supplier<T> s) {
        CompletableFuture<T> f = new CompletableFuture<>();
        pool().execute(new Task(priority, () -> {
            if (f.isDone()) return;
            try {
                f.complete(s.get());
            } catch (Throwable t) {
                f.completeExceptionally(t);
            }
        }, f));
        return f;
    }

    public static int pending() {
        ThreadPoolExecutor p = pool;
        return p == null ? 0 : p.getQueue().size() + ACTIVE.get();
    }

    public static void clearQueue() {
        ThreadPoolExecutor p = pool;
        if (p == null) return;
        java.util.List<Runnable> dropped = new java.util.ArrayList<>();
        p.getQueue().drainTo(dropped);

        for (Runnable r : dropped) {
            if (r instanceof Task t && t.future != null) t.future.cancel(false);
        }
    }
}
