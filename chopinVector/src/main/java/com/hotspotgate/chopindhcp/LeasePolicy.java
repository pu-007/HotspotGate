package com.hotspotgate.chopindhcp;

import android.net.MacAddress;
import android.os.Bundle;
import android.os.SystemClock;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Reflection is resolved once, against the actual MIUI NetworkStack class loader. */
final class LeasePolicy {
    static final long DURATION = 30L * 86400 * 1000;
    static final long SNAPSHOT_TTL = 120_000L;
    final Method offer, request, rapid, commit, leases, release, matches;
    final Field hardware, address, clientId, hostname;
    private final Field reserved, declined, prefix, poolSize, duration, staticClient;
    private final Constructor<?> lease, invalid, exhausted;

    static Field field(Class<?> type, String name) throws ReflectiveOperationException {
        Field result = type.getDeclaredField(name);
        result.setAccessible(true);
        return result;
    }

    static Method method(Class<?> type, String name, Class<?>... args) throws ReflectiveOperationException {
        Method result = type.getDeclaredMethod(name, args);
        result.setAccessible(true);
        return result;
    }

    LeasePolicy(ClassLoader loader) throws ReflectiveOperationException {
        Class<?> repo = loader.loadClass("android.net.dhcp.DhcpLeaseRepository");
        Class<?> entry = loader.loadClass("android.net.dhcp.DhcpLease");
        Class<?> ip = Inet4Address.class;
        offer = method(repo, "getOffer", byte[].class, MacAddress.class, ip, ip, String.class);
        request = method(repo, "requestLease", byte[].class, MacAddress.class, ip, ip, ip, boolean.class, String.class);
        rapid = method(repo, "getCommittedLease", byte[].class, MacAddress.class, ip, String.class);
        commit = method(repo, "commitLease", entry);
        leases = method(repo, "getCommittedLeases");
        release = method(repo, "releaseLease", byte[].class, MacAddress.class, ip);
        matches = method(entry, "matchesClient", byte[].class, MacAddress.class);
        hardware = field(entry, "mHwAddr");
        address = field(entry, "mNetAddr");
        clientId = field(entry, "mClientId");
        hostname = field(entry, "mHostname");
        reserved = field(repo, "mReservedAddrs");
        declined = field(repo, "mDeclinedAddrs");
        prefix = field(repo, "mPrefix");
        poolSize = field(repo, "mNumAddresses");
        staticClient = field(repo, "mClientAddr");
        duration = field(repo, "mLeaseTimeMs");
        lease = entry.getDeclaredConstructor(byte[].class, MacAddress.class, ip, int.class, long.class, String.class);
        lease.setAccessible(true);
        invalid = exception(loader, repo, "InvalidAddressException");
        exhausted = exception(loader, repo, "OutOfAddressesException");
    }

    private static Constructor<?> exception(ClassLoader loader, Class<?> repo, String name)
            throws ReflectiveOperationException {
        Constructor<?> ctor = loader.loadClass(repo.getName() + "$" + name).getDeclaredConstructor(String.class);
        ctor.setAccessible(true);
        return ctor;
    }

    boolean eligible(Object repo) throws ReflectiveOperationException {
        return "192.168.104.0/24".equals(prefix.get(repo).toString()) && poolSize.getInt(repo) == 256
                && staticClient.get(repo) == null && ((Set<?>) reserved.get(repo)).contains(ip(95));
    }

    static Inet4Address ip(int host) {
        try {
            return (Inet4Address) InetAddress.getByAddress(new byte[]{(byte) 192, (byte) 168, 104, (byte) host});
        } catch (java.net.UnknownHostException impossible) {
            throw new AssertionError(impossible);
        }
    }

    static final class Table {
        final Map<String, Inet4Address> byMac = new HashMap<>();
        final Map<Inet4Address, String> owners = new HashMap<>();

        Table(List<Bundle> rows) {
            for (Bundle row : rows) {
                String value = row.getString("ip");
                if (!ReservationProvider.isUsableIp(value)) continue;
                Inet4Address target = ip(Integer.parseInt(value.substring(value.lastIndexOf('.') + 1)));
                String mac = row.getString("mac");
                byMac.put(mac, target);
                owners.put(target, mac);
            }
        }
    }

    Bundle active(Object repo) throws ReflectiveOperationException {
        Bundle result = new Bundle();
        for (Object entry : (List<?>) leases.invoke(repo)) {
            result.putString(((Inet4Address) address.get(entry)).getHostAddress(), hardware.get(entry).toString());
        }
        return result;
    }

    // All access to a repository runs on its DHCP handler. Restore both fields even on NAK.
    final class Exchange implements AutoCloseable {
        private final Object repo;
        private final Object original;
        private final long originalDuration;
        private final Object[] args;
        private final boolean requesting;

        private Inet4Address target;
        private Object nativeId;
        private final String mac;

        private final Set<Inet4Address> exclusions = new HashSet<>();
        Exception rejection;

        Exchange(Object repo, Method operation, Object[] args, Table table, boolean rapidCommit) throws ReflectiveOperationException {
            this.repo = repo;

            this.args = args;
            original = reserved.get(repo);
            originalDuration = duration.getLong(repo);
            requesting = operation.equals(request);

            mac = args[1].toString();
            target = table.byMac.get(mac);
            for (Object item : (Set<?>) original) exclusions.add((Inet4Address) item);
            Bundle live = new Bundle();
            Inet4Address old = null;
            nativeId = args[0];
            for (Object entry : (List<?>) leases.invoke(repo)) {
                Inet4Address addr = (Inet4Address) address.get(entry);
                Object owner = hardware.get(entry);
                live.putString(addr.getHostAddress(), owner.toString());
                if (owner.equals(args[1])) {
                    // Keep the existing native identity even if option 61 changed on reconnect.
                    old = addr;
                    nativeId = clientId.get(entry);
                } else if ((boolean) matches.invoke(entry, args[0], args[1])) {
                    rejection = conflict();
                    return;
                }
            }
            Map<?, ?> blocked = (Map<?, ?>) declined.get(repo);
            if (target != null && (exclusions.contains(target) || blocked.containsKey(target)
                    || occupied(live, target))) {
                // A declined or occupied target must not strand the client. Allow a temporary lease.
                target = null;
            }
            exclusions.addAll(table.owners.keySet());
            if (target != null) exclusions.remove(target);
            for (Object item : blocked.keySet()) exclusions.add((Inet4Address) item);
            if (rapidCommit && old != null) target = old;
            if (requesting) {
                Inet4Address asked = (Inet4Address) (args[4] == null ? args[2] : args[4]);
                boolean renewing = asked.equals(old) && args[4] == null;
                if (!renewing && (!ReservationProvider.isUsableIp(asked.getHostAddress())
                        || exclusions.contains(asked) || occupied(live, asked)
                        || (target != null && !asked.equals(target)))) {
                    rejection = (Exception) invalid.newInstance("Address reserved or occupied");
                }
            } else if (target == null && old == null) {
                int start = Math.floorMod(mac.hashCode(), 93);
                for (int offset = 0; offset < 93; offset++) {
                    Inet4Address candidate = ip(128 + (start + offset) % 93);
                    if (!exclusions.contains(candidate) && !live.containsKey(candidate.getHostAddress())) {
                        target = candidate;
                        break;
                    }
                }
            }
        }

        private boolean occupied(Bundle live, Inet4Address ip) {
            String owner = live.getString(ip.getHostAddress());
            return owner != null && !owner.equals(mac);
        }

        void begin() throws ReflectiveOperationException {
            duration.setLong(repo, DURATION);
            reserved.set(repo, exclusions);
            args[0] = nativeId;
            if (!requesting) args[3] = target;
        }

        Object finish(Object result) throws ReflectiveOperationException {
            if (!mac.equals(hardware.get(result).toString())) {
                throw new IllegalStateException("Lease belongs to another MAC");
            }
            if (!requesting && target != null && !target.equals(address.get(result))) {
                // Native DISCOVER prefers an existing lease. Only change the offer, never release
                // the active address. Android replaces it during a successful SELECTING request.
                return lease.newInstance(args[0], args[1], target, 24,
                        SystemClock.elapsedRealtime() + DURATION, args[4]);
            }
            return result;
        }

        Exception conflict() throws ReflectiveOperationException {
            return (Exception) (requesting ? invalid : exhausted).newInstance("Conflicting DHCP identity");
        }

        @Override public void close() throws IllegalAccessException {
            try {
                reserved.set(repo, original);
            } finally {
                duration.setLong(repo, originalDuration);
            }
        }
    }
}
