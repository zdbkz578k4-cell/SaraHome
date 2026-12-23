package com.example.duohome;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Handler;
import android.os.Looper;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 5.6.0-car: finds the port the box's own debugging service listens on: it changes each time wireless debugging is
 * turned on. Android announces it on the network (mDNS), and only this box's own announcement counts; where the
 * announcement is missing, the box's own ports are tried one by one ({@link #openPorts}).
 */
final class BoxFinder {
    static final String CONNECT = "_adb-tls-connect._tcp", PAIRING = "_adb-tls-pairing._tcp";

    interface Found {
        /** On the main thread: the port, or 0 when the service went away. */
        void port(int port);
    }

    private final NsdManager nsd;
    private final String type;
    private final Found found;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ArrayDeque<NsdServiceInfo> waiting = new ArrayDeque<>();
    private boolean resolving, stopped;
    private String current;

    BoxFinder(Context c, String type, Found found) {
        nsd = (NsdManager) c.getApplicationContext().getSystemService(Context.NSD_SERVICE);
        this.type = type;
        this.found = found;
    }

    void start() {
        try {
            nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener);
        } catch (Exception ignored) {
        }
    }

    void stop() {
        stopped = true;
        try {
            nsd.stopServiceDiscovery(listener);
        } catch (Exception ignored) {
        }
    }

    private final NsdManager.DiscoveryListener listener = new NsdManager.DiscoveryListener() {
        @Override public void onDiscoveryStarted(String t) { }
        @Override public void onDiscoveryStopped(String t) { }
        @Override public void onStartDiscoveryFailed(String t, int error) { }
        @Override public void onStopDiscoveryFailed(String t, int error) { }

        @Override
        public void onServiceFound(NsdServiceInfo s) {
            main.post(() -> {
                waiting.add(s);
                resolveNext();
            });
        }

        @Override
        public void onServiceLost(NsdServiceInfo s) {
            main.post(() -> {
                if (stopped || !s.getServiceName().equals(current)) return;
                current = null;
                found.port(0);
            });
        }
    };

    /** Android looks up one announcement at a time. */
    @SuppressWarnings("deprecation")
    private void resolveNext() {
        if (resolving || stopped || waiting.isEmpty()) return;
        resolving = true;
        try {
            nsd.resolveService(waiting.poll(), new NsdManager.ResolveListener() {
                @Override
                public void onResolveFailed(NsdServiceInfo s, int error) {
                    main.post(() -> next(null));
                }

                @Override
                public void onServiceResolved(NsdServiceInfo s) {
                    main.post(() -> next(s));
                }
            });
        } catch (Exception e) {
            resolving = false;
        }
    }

    private void next(NsdServiceInfo s) {
        resolving = false;
        if (stopped) return;
        if (s != null && mine(s.getHost())) {
            current = s.getServiceName();
            found.port(s.getPort());
        }
        resolveNext();
    }

    /** Another phone or box on the same Wi-Fi announces itself too: only an address of this box counts. */
    private static boolean mine(InetAddress a) {
        try {
            return a != null && NetworkInterface.getByInetAddress(a) != null;
        } catch (Exception e) {
            return false;
        }
    }

    // ---------------------------------------------------------------- for the link's own thread

    /** Waits up to {@code ms} for the box's announcement; 0 when there is none. Not on the main thread. */
    static int await(Context c, String type, long ms) {
        AtomicInteger port = new AtomicInteger();
        CountDownLatch done = new CountDownLatch(1);
        BoxFinder f = new BoxFinder(c, type, p -> {
            if (p <= 0) return;
            port.set(p);
            done.countDown();
        });
        f.main.post(f::start);
        try {
            done.await(ms, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {
        }
        f.main.post(f::stop);
        return port.get();
    }

    /** Whether something on this box listens on the port. */
    static boolean isOpen(int port) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", port), 250);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** The box's own open ports in the range Android picks from: a few seconds' work, only when mDNS says nothing. */
    static List<Integer> openPorts() {
        final int from = 30000, to = 61000, workers = 24;
        List<Integer> open = Collections.synchronizedList(new ArrayList<>());
        AtomicInteger next = new AtomicInteger(from);
        Thread[] all = new Thread[workers];
        for (int i = 0; i < workers; i++) {
            all[i] = new Thread(() -> {
                int p;
                while ((p = next.getAndIncrement()) < to) if (isOpen(p)) open.add(p);
            }, "BoxPorts");
            all[i].start();
        }
        for (Thread t : all) {
            try {
                t.join();
            } catch (InterruptedException ignored) {
            }
        }
        return open;
    }
}
