package com.hotspotgate.chopindhcp;

import android.content.Context;
import android.net.MacAddress;
import android.os.Binder;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.HashSet;
import java.util.WeakHashMap;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/** Extends Android 13's native DHCP allocator in MIUI's in-process NetworkStack. */
public final class DhcpHook implements IXposedHookLoadPackage {
    private static final Binder TOKEN = new Binder();
    private static final String TAG = "ChopinDhcp";
    private static final String NETWORKSTACK_PACKAGE = "com.android.networkstack.inprocess";
    private static final String TETHERING_PACKAGE = "com.android.networkstack.tethering.inprocess";
    private static final String REPOSITORY = "android.net.dhcp.DhcpLeaseRepository";
    private static final long LEASE_SECONDS = 30L * 24 * 60 * 60;
    private static final Map<Object, Set<Inet4Address>> NATIVE_RESERVED = new WeakHashMap<>();

    @Override public void handleLoadPackage(XC_LoadPackage.LoadPackageParam packageParam) {
        if (TETHERING_PACKAGE.equals(packageParam.packageName)) {
            hookLeaseTime(packageParam.classLoader);
            return;
        }
        if (!NETWORKSTACK_PACKAGE.equals(packageParam.packageName)) return;
        try {
            Class<?> repository = packageParam.classLoader.loadClass(REPOSITORY);
            hookOffers(repository);
            hookRequests(repository);
            hookCommits(repository);
            hookParameterUpdates(repository);
            Bundle status = new Bundle();
            status.putBinder("token", TOKEN);
            systemContext().getContentResolver().call(ReservationProvider.URI, "hookStarted", null, status);
            log("Installed native DHCP reservation hooks in " + packageParam.packageName);
        } catch (Throwable error) {
            log("Hook installation failed safely: " + error);
        }
    }

    private static void hookOffers(Class<?> repository) {
        for (Method method : repository.getDeclaredMethods()) {
            if (!"getOffer".equals(method.getName()) || method.getParameterTypes().length != 5) continue;
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        protectReservedAddresses(repository, param.thisObject);
                    } catch (Throwable error) { log("Could not protect reserved addresses: " + error); }
                }

                @Override protected void afterHookedMethod(MethodHookParam param) {
                    if (param.hasThrowable()) return;
                    try {
                        MacAddress mac = (MacAddress) param.args[1];
                        Reservation reservation = reservationFor(mac);
                        if (reservation == null) return;
                        Inet4Address target = parseAddress(reservation.ip);
                        Object owner = leaseAt(repository, param.thisObject, target);
                        if (owner != null && !mac.equals(hwAddr(owner))) {
                            param.setThrowable(newDhcpException(repository, "OutOfAddressesException",
                                    "Reserved address is leased to another client"));
                            return;
                        }
                        Object current = param.getResult();
                        if (target.equals(netAddr(current))) return;
                        long duration = ((Number) field(repository, "mLeaseTimeMs").get(param.thisObject)).longValue();
                        int prefixLength = field(repository, "mPrefixLength").getInt(param.thisObject);
                        Constructor<?> constructor = current.getClass().getConstructor(byte[].class,
                                MacAddress.class, Inet4Address.class, int.class, long.class, String.class);
                        param.setResult(constructor.newInstance(param.args[0], mac, target,
                                prefixLength, SystemClock.elapsedRealtime() + duration, param.args[4]));
                    } catch (Throwable error) { log("Reservation offer skipped safely: " + error); }
                }
            });
        }
    }

    private static void hookRequests(Class<?> repository) {
        for (Method method : repository.getDeclaredMethods()) {
            if (!"requestLease".equals(method.getName()) || method.getParameterTypes().length != 7) continue;
            XposedBridge.hookMethod(method, new XC_MethodHook() {

                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    try {
                        Reservation reservation = reservationFor((MacAddress) param.args[1]);
                        if (reservation == null) return;
                        Inet4Address target = parseAddress(reservation.ip);
                        Object owner = leaseAt(repository, param.thisObject, target);
                        if (owner != null && !((MacAddress) param.args[1]).equals(hwAddr(owner))) {
                            param.setThrowable(newDhcpException(repository, "InvalidAddressException",
                                    "Reserved address is leased to another client"));
                            return;
                        }
                        Set<Inet4Address> guarded = guardedAddresses(repository, param.thisObject);
                        Object currentLease = leaseForClient(repository, param.thisObject,
                                (byte[]) param.args[0], (MacAddress) param.args[1]);
                        if (currentLease != null && !target.equals(netAddr(currentLease))) {
                            Method release = repository.getMethod("releaseLease", byte[].class,
                                    MacAddress.class, Inet4Address.class);
                            Object released = release.invoke(param.thisObject, param.args[0],
                                    param.args[1], netAddr(currentLease));
                            if (Boolean.FALSE.equals(released)) {
                                throw new IllegalStateException("Could not move the existing lease to its reservation");
                            }
                        }
                        guarded.remove(target);
                        field(repository, "mReservedAddrs").set(param.thisObject, guarded);
                        param.setObjectExtra("chopin.target", target);
                        param.setObjectExtra("chopin.guarded", guarded);
                        param.args[4] = target;
                    } catch (Throwable error) { log("Reservation request skipped safely: " + error); }
                }

                @Override protected void afterHookedMethod(MethodHookParam param) {
                    Object guarded = param.getObjectExtra("chopin.guarded");
                    Object target = param.getObjectExtra("chopin.target");
                    if (guarded instanceof Set && target instanceof Inet4Address) {
                        try { ((Set<Inet4Address>) guarded).add((Inet4Address) target); }
                        catch (Throwable error) { log("Could not restore reservation guard: " + error); }
                    }
                }
            });
        }
    }

    private static void hookCommits(Class<?> repository) {
        for (Method method : repository.getDeclaredMethods()) {
            if (!"commitLease".equals(method.getName()) || method.getParameterTypes().length != 1) continue;
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        Object lease = param.args[0];
                        Bundle input = new Bundle();
                        input.putString(ReservationProvider.EXTRA_MAC, hwAddr(lease).toString());
                        input.putString(ReservationProvider.EXTRA_IP, netAddr(lease).getHostAddress());
                        String hostname = (String) lease.getClass().getMethod("getHostname").invoke(lease);
                        input.putString(ReservationProvider.EXTRA_HOSTNAME, hostname == null ? "" : hostname);
                        systemContext().getContentResolver()
                                .call(ReservationProvider.URI, "learn", null, input);
                    } catch (Throwable error) { log("Could not record committed DHCP lease: " + error); }
                }
            });
        }
    }

    private static void protectReservedAddresses(Class<?> repository, Object instance) throws Exception {
        field(repository, "mReservedAddrs").set(instance, guardedAddresses(repository, instance));
    }

    @SuppressWarnings("unchecked")
    private static void hookParameterUpdates(Class<?> repository) {
        for (Method method : repository.getDeclaredMethods()) {
            if (!"updateParams".equals(method.getName())) continue;
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        Set<Inet4Address> nativeReserved = new HashSet<>((Set<Inet4Address>)
                                field(repository, "mReservedAddrs").get(param.thisObject));
                        synchronized (NATIVE_RESERVED) {
                            NATIVE_RESERVED.put(param.thisObject, nativeReserved);
                        }
                    } catch (Throwable error) { log("Could not refresh native DHCP exclusions: " + error); }
                }
            });
        }
    }

    @SuppressWarnings("unchecked")
    private static Set<Inet4Address> guardedAddresses(Class<?> repository, Object instance) throws Exception {
        Set<Inet4Address> nativeReserved;
        synchronized (NATIVE_RESERVED) {
            nativeReserved = NATIVE_RESERVED.get(instance);
            if (nativeReserved == null) {
                nativeReserved = new HashSet<>((Set<Inet4Address>)
                        field(repository, "mReservedAddrs").get(instance));
                NATIVE_RESERVED.put(instance, nativeReserved);
            }
        }
        Set<Inet4Address> addresses = new HashSet<>(nativeReserved);
        Bundle result = systemContext().getContentResolver()
                .call(ReservationProvider.URI, "list", null, Bundle.EMPTY);
        if (result == null) return addresses;
        List<Bundle> rows = result.getParcelableArrayList(ReservationProvider.EXTRA_RESERVATIONS);
        if (rows != null) for (Bundle row : rows)
            addresses.add(parseAddress(row.getString(ReservationProvider.EXTRA_IP)));
        return addresses;
    }

    private static void hookLeaseTime(ClassLoader loader) {
        try {
            Class<?> ipServer = loader.loadClass("android.net.ip.IpServer");
            for (Method method : ipServer.getDeclaredMethods()) {
                if (!"makeServingParams".equals(method.getName())) continue;
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            if (field(ipServer, "mInterfaceType").getInt(param.thisObject) != 0
                                    || !"ap0".equals(field(ipServer, "mIfaceName").get(param.thisObject))) return;
                            Field leaseTime = field(param.getResult().getClass(), "dhcpLeaseTimeSecs");
                            leaseTime.setInt(param.getResult(), (int) LEASE_SECONDS);
                        } catch (Throwable error) { log("30-day lease setting unavailable: " + error); }
                    }
                });
            }
        } catch (Throwable error) { log("DHCP lease-time hook unavailable: " + error); }
    }

    private static Reservation reservationFor(MacAddress mac) {
        try {
            Bundle input = new Bundle();
            input.putString(ReservationProvider.EXTRA_MAC, mac.toString());
            Bundle result = systemContext().getContentResolver()
                    .call(ReservationProvider.URI, "lookup", null, input);
            if (result == null || !result.getBoolean("found")) return null;
            return new Reservation(result.getString(ReservationProvider.EXTRA_IP));
        } catch (Throwable error) { log("Reservation database unavailable: " + error); return null; }
    }

    private static Object leaseAt(Class<?> repository, Object instance, Inet4Address target) throws Exception {
        List<?> leases = (List<?>) repository.getMethod("getCommittedLeases").invoke(instance);
        for (Object lease : leases) if (target.equals(netAddr(lease))) return lease;
        return null;
    }

    private static Object leaseForClient(Class<?> repository, Object instance,
                                         byte[] clientId, MacAddress mac) throws Exception {
        List<?> leases = (List<?>) repository.getMethod("getCommittedLeases").invoke(instance);
        for (Object lease : leases) {
            if ((boolean) lease.getClass().getMethod("matchesClient", byte[].class, MacAddress.class)
                    .invoke(lease, clientId, mac)) return lease;
        }
        return null;
    }

    private static Inet4Address netAddr(Object lease) throws Exception {
        return (Inet4Address) lease.getClass().getMethod("getNetAddr").invoke(lease);
    }

    private static MacAddress hwAddr(Object lease) throws Exception {
        return (MacAddress) lease.getClass().getMethod("getHwAddr").invoke(lease);
    }

    private static Inet4Address parseAddress(String value) throws Exception {
        return (Inet4Address) InetAddress.getByName(value);
    }

    private static Exception newDhcpException(Class<?> repository, String simpleName, String message)
            throws Exception {
        for (Class<?> nested : repository.getDeclaredClasses()) {
            if (!simpleName.equals(nested.getSimpleName())) continue;
            Constructor<?> constructor = nested.getDeclaredConstructor(String.class);
            constructor.setAccessible(true);
            return (Exception) constructor.newInstance(message);
        }
        throw new ClassNotFoundException(simpleName);
    }

    private static Field field(Class<?> type, String name) throws Exception {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try { Field result = current.getDeclaredField(name); result.setAccessible(true); return result; }
            catch (NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException(name);
    }

    private static Context systemContext() throws Exception {
        Object app = Class.forName("android.app.AppGlobals")
                .getMethod("getInitialApplication").invoke(null);
        if (app instanceof Context) return (Context) app;
        Object thread = Class.forName("android.app.ActivityThread")
                .getMethod("currentActivityThread").invoke(null);
        return (Context) thread.getClass().getMethod("getSystemContext").invoke(thread);
    }

    private static void log(String message) {
        Log.i(TAG, message);
        XposedBridge.log(TAG + ": " + message);
    }

    private static final class Reservation {
        final String ip;
        Reservation(String ip) { this.ip = ip; }
    }
}
