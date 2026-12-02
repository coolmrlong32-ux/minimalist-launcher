package com.niagara.local;

import android.os.Handler;
import android.os.Looper;
import android.os.Process;

import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * 全局应用线程池单例 (v3.1.0 ColorOS 17 空闲自回收版)：
 * - diskIO 与 computation 均开启 allowCoreThreadTimeOut(true) 与 45s 空闲存活上限，
 *   桌面退后台静止后自动回收全部空闲工作线程及线程栈内存，实现零活跃后台工作线程；
 * - 使用 ColorOsBackgroundPolicy.clampThreadPriority 严格校验线程优先级范围 [-20, 19]（适配 Android 17）。
 */
public final class AppExecutors {

    private static volatile AppExecutors sInstance;

    private final ExecutorService diskIO;
    private final ExecutorService computation;
    private final ExecutorService networkIO;
    private final Executor mainThread;

    private AppExecutors() {
        this.diskIO = createReclaimablePool(1, "Niagara-DiskIO");
        int cores = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors()));
        this.computation = createReclaimablePool(cores, "Niagara-Compute");
        this.networkIO = createReclaimablePool(2, "Niagara-NetIO");
        this.mainThread = new MainThreadExecutor();
    }

    private static ThreadPoolExecutor createReclaimablePool(int maxThreads, String namePrefix) {
        ThreadPoolExecutor pool = new ThreadPoolExecutor(
                maxThreads, maxThreads,
                45L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<Runnable>(),
                new NamedThreadFactory(namePrefix));
        pool.allowCoreThreadTimeOut(true);
        return pool;
    }

    public static AppExecutors getInstance() {
        if (sInstance == null) {
            synchronized (AppExecutors.class) {
                if (sInstance == null) {
                    sInstance = new AppExecutors();
                }
            }
        }
        return sInstance;
    }

    public static void execute(Runnable r) {
        getInstance().computation().execute(r);
    }

    public ExecutorService diskIO() {
        return diskIO;
    }

    public ExecutorService computation() {
        return computation;
    }

    public ExecutorService networkIO() {
        return networkIO;
    }

    public Executor mainThread() {
        return mainThread;
    }

    private static class MainThreadExecutor implements Executor {
        private final Handler mainThreadHandler = new Handler(Looper.getMainLooper());

        @Override
        public void execute(Runnable command) {
            mainThreadHandler.post(command);
        }
    }

    private static class NamedThreadFactory implements ThreadFactory {
        private final String prefix;
        private int count = 1;

        NamedThreadFactory(String prefix) {
            this.prefix = prefix;
        }

        @Override
        public Thread newThread(final Runnable r) {
            Thread t = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        Process.setThreadPriority(
                                ColorOsBackgroundPolicy.clampThreadPriority(Process.THREAD_PRIORITY_BACKGROUND));
                    } catch (Throwable ignored) {}
                    r.run();
                }
            }, prefix + "-" + (count++));
            t.setDaemon(true);
            return t;
        }
    }
}
