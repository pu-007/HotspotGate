package com.hotspotgate.chopindhcp;

import android.content.Context;
import android.net.IpPrefix;
import android.net.LinkAddress;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Log;
import android.util.SparseArray;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.Inet4Address;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/** Hooks are inert until an ap0 server with the expected gateway and pool has been seen. */
public final class DhcpHook implements IXposedHookLoadPackage {
    private static final String STACK = "com.android.networkstack.inprocess";
    private static final String TETHER = "com.android.networkstack.tethering.inprocess";
    private static final Set<Class<?>> installed = Collections.newSetFromMap(new WeakHashMap<>());
    private static boolean loadedApkHookInstalled;

    @Override public void handleLoadPackage(XC_LoadPackage.LoadPackageParam pkg) {
        Log.i("ChopinDhcp", "Module entry package=" + pkg.packageName
                + " process=" + pkg.processName + " device=" + Build.DEVICE
                + " sdk=" + Build.VERSION.SDK_INT);
        if (!"chopin".equals(Build.DEVICE) || Build.VERSION.SDK_INT != 33) {
            Log.i("ChopinDhcp", "Skipping unsupported device or Android version");
            return;
        }
        try {
            if (STACK.equals(pkg.packageName) || TETHER.equals(pkg.packageName)) {
                install(pkg.packageName, pkg.classLoader);
            }
            if ("system_server".equals(pkg.processName)) {
                // MIUI starts both APKs inside system_server. The framework loader itself
                // cannot see their classes. Wait for the package's real class loader.
                synchronized (DhcpHook.class) {
                    if (!loadedApkHookInstalled) {
                        Log.i("ChopinDhcp", "Watching LoadedApk from system_server package " + pkg.packageName);
                        Class<?> apk = pkg.classLoader.loadClass("android.app.LoadedApk");
                        Field name = LeasePolicy.field(apk, "mPackageName");
                        XposedBridge.hookMethod(LeasePolicy.method(apk, "getClassLoader"), new XC_MethodHook() {
                            @Override protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                                if (param.getResult() instanceof ClassLoader) {
                                    String packageName = (String) name.get(param.thisObject);
                                    if (STACK.equals(packageName) || TETHER.equals(packageName)) {
                                        Log.i("ChopinDhcp", "NetworkStack class loader created for " + packageName);
                                        install(packageName, (ClassLoader) param.getResult());
                                    }
                                }
                            }
                        });
                        loadedApkHookInstalled = true;
                    }
                }
            }
        } catch (Throwable failure) {
            Log.w("ChopinDhcp", "Cannot identify package loader", failure);
        }
    }

    private static synchronized void install(String name, ClassLoader loader) {
        if (!STACK.equals(name) && !TETHER.equals(name)) return;
        try {
            boolean stack = STACK.equals(name);
            Class<?> type = loader.loadClass(stack ? "android.net.dhcp.DhcpServer"
                    : "com.android.networkstack.tethering.PrivateAddressCoordinator");
            if (!installed.add(type)) return;
            if (stack) new ServerHooks(new LeasePolicy(loader)).install(type);
            else hookGateway(loader, type);
            Log.i("ChopinDhcp", "Installed hooks for " + name);
        } catch (Throwable failure) {
            Log.w("ChopinDhcp", "Unsupported network stack", failure);
        }
    }

    private static void hookGateway(ClassLoader loader, Class<?> coordinator) throws Exception {
        Class<?> ipServer = loader.loadClass("android.net.ip.IpServer");
        Field iface = LeasePolicy.field(ipServer, "mIfaceName");
        Field type = LeasePolicy.field(ipServer, "mInterfaceType");
        Field cached = LeasePolicy.field(coordinator, "mCachedAddresses");
        Method conflict = LeasePolicy.method(coordinator, "getConflictPrefix", IpPrefix.class);
        Method allocate = LeasePolicy.method(coordinator, "requestDownstreamAddress", ipServer, boolean.class);
        LinkAddress gateway = LinkAddress.class.getConstructor(String.class).newInstance("192.168.77.1/24");
        IpPrefix prefix = new IpPrefix(LeasePolicy.ip(0), 24);
        XposedBridge.hookMethod(allocate, new XC_MethodHook() {
            @Override @SuppressWarnings("unchecked")
            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                Object server = param.args[0];
                // false means Android is explicitly recovering from a conflict.
                if (!Boolean.TRUE.equals(param.args[1]) || type.getInt(server) != 0
                        || !"ap0".equals(iface.get(server))) return;
                if (conflict.invoke(param.thisObject, prefix) == null) {
                    SparseArray<LinkAddress> cache = (SparseArray<LinkAddress>) cached.get(param.thisObject);
                    cache.put(0, gateway);
                } else {
                    param.args[1] = false;
                }
            }
        });
    }

    private static final class ServerHooks {
        final LeasePolicy policy;
        final ThreadLocal<Boolean> rapid = new ThreadLocal<>();
        volatile Session session;
        Handler io;

        ServerHooks(LeasePolicy policy) { this.policy = policy; }

        void install(Class<?> server) throws Exception {
            Field iface = LeasePolicy.field(server, "mIfName");
            Field repository = LeasePolicy.field(server, "mLeaseRepo");
            Field context = LeasePolicy.field(server, "mContext");
            Field params = LeasePolicy.field(server, "mServingParams");
            Field gateway = LeasePolicy.field(params.getType(), "serverAddr");
            Method stop = LeasePolicy.method(server, "stop", server.getClassLoader()
                    .loadClass("android.net.INetworkStackStatusCallback"));
            XposedBridge.hookMethod(policy.rapid, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) { rapid.set(true); }
                @Override protected void afterHookedMethod(MethodHookParam p) { rapid.remove(); }
            });
            XC_MethodHook exchange = new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) throws Throwable {
                    Session current = session;
                    if (current == null || current.repo != p.thisObject || !policy.eligible(p.thisObject)) return;
                    LeasePolicy.Table table = current.table;
                    if (table == null || SystemClock.elapsedRealtime() - current.updated >= LeasePolicy.SNAPSHOT_TTL) return;
                    LeasePolicy.Exchange call = policy.new Exchange(p.thisObject, (Method) p.method,
                            p.args, table, Boolean.TRUE.equals(rapid.get()));
                    if (call.rejection != null) {
                        p.setThrowable(call.rejection);
                        return;
                    }
                    try {
                        call.begin();
                        p.setObjectExtra("exchange", call);
                    } catch (ReflectiveOperationException failure) {
                        call.close();
                        p.setThrowable(call.conflict());
                    }
                }

                @Override protected void afterHookedMethod(MethodHookParam p) throws Throwable {
                    LeasePolicy.Exchange call = (LeasePolicy.Exchange) p.getObjectExtra("exchange");
                    if (call == null) return;
                    try {
                        if (!p.hasThrowable()) p.setResult(call.finish(p.getResult()));
                    } catch (ReflectiveOperationException | IllegalStateException failure) {
                        p.setThrowable(call.conflict());
                    } finally {
                        call.close();
                    }
                }
            };
            XposedBridge.hookMethod(policy.offer, exchange);
            XposedBridge.hookMethod(policy.request, exchange);
            XC_MethodHook change = new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) throws Throwable {
                    Session current = session;
                    if (current == null || current.repo != p.thisObject || p.hasThrowable()
                            || !policy.eligible(current.repo)) return;
                    current.active = policy.active(current.repo);
                    if (p.method.equals(policy.commit)) {
                        Object lease = p.args[0];
                        Bundle data = new Bundle();
                        data.putString("mac", policy.hardware.get(lease).toString());
                        data.putString("ip", ((Inet4Address) policy.address.get(lease)).getHostAddress());
                        data.putString("hostname", (String) policy.hostname.get(lease));
                        io.post(() -> current.call("learn", data));
                    }
                    io.post(current);
                }
            };
            XposedBridge.hookMethod(policy.commit, change);
            XposedBridge.hookMethod(policy.release, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) throws Throwable {
                    Session current = session;
                    if (current == null || current.repo != p.thisObject || !policy.eligible(current.repo)
                            || current.table == null || SystemClock.elapsedRealtime() - current.updated >= LeasePolicy.SNAPSHOT_TTL) return;
                    for (Object lease : (java.util.List<?>) policy.leases.invoke(current.repo)) {
                        if (!policy.address.get(lease).equals(p.args[2])) continue;
                        if (policy.hardware.get(lease).equals(p.args[1])) p.args[0] = policy.clientId.get(lease);
                        else p.setResult(false);
                        break;
                    }
                }
            });
            XposedBridge.hookMethod(policy.release, change);
            XposedBridge.hookMethod(stop, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) throws Throwable {
                    Session current = session;
                    if (current != null && current.repo == repository.get(p.thisObject)) {
                        session = null;
                        io.post(() -> current.call("detach", current.token()));
                    }
                }
            });
            XposedBridge.hookAllConstructors(server, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) throws Throwable {
                    if (p.hasThrowable() || !"ap0".equals(iface.get(p.thisObject))) return;
                    Object repo = repository.get(p.thisObject);
                    LinkAddress link = (LinkAddress) gateway.get(params.get(p.thisObject));
                    if (link.getPrefixLength() != 24 || !LeasePolicy.ip(1).equals(link.getAddress())
                            || !policy.eligible(repo)) return;
                    synchronized (ServerHooks.this) {
                        if (session != null && session.repo == repo) return;
                        if (io == null) {
                            HandlerThread worker = new HandlerThread("ChopinDhcp");
                            worker.start();
                            io = new Handler(worker.getLooper());
                        }
                        session = new Session(repo, (Context) context.get(p.thisObject));
                        io.post(session);
                    }
                }
            });
        }

        private final class Session implements Runnable {
            final Object repo;
            final Context context;
            final Binder lifetime = new Binder();
            volatile Bundle active = Bundle.EMPTY;
            volatile LeasePolicy.Table table;
            volatile long updated;

            Session(Object repo, Context context) {
                this.repo = repo;
                this.context = context;
            }

            Bundle token() {
                Bundle data = new Bundle();
                data.putBinder("token", lifetime);
                return data;
            }

            Bundle call(String operation, Bundle data) {
                try {
                    return context.getContentResolver().call(ReservationProvider.URI, operation, null, data);
                } catch (RuntimeException error) {
                    Log.w("ChopinDhcp", "Provider unavailable", error);
                    return null;
                }
            }

            @Override public void run() {
                io.removeCallbacks(this);
                if (session != this) return;
                Bundle data = token();
                data.putBundle("active", active);
                Bundle result = call("snapshot", data);
                ArrayList<Bundle> rows = result == null ? null : result.getParcelableArrayList("reservations");
                if (rows != null && result.getBoolean("ok")) {
                    table = new LeasePolicy.Table(rows);
                    updated = SystemClock.elapsedRealtime();
                }
                if (session == this) io.postDelayed(this, 60_000);
            }
        }
    }
}
