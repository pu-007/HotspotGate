package com.hotspotgate.app.bridge;

import android.net.wifi.SoftApConfiguration;
import android.os.IBinder;
import org.json.JSONObject;

import java.lang.reflect.Method;

/**
 * 以 root 身份直接调用 telephony binder 的小工具。
 *
 * <p>为什么需要它：默认数据卡、per-SIM 数据开关这两件事，在现代 Android 上
 * <b>没有任何 shell 命令能做</b>（{@code cmd phone} 的子命令里没有，{@code svc data}
 * 只认默认数据卡）。而 {@code settings put global multi_sim_data_call} /
 * {@code mobile_data<subId>} 写的是系统持久化用的镜像值——写进去不会触发任何切换，
 * 系统内存里的 {@code defaultDataSubId} 纹丝不动。写完回读那个 settings 当然一致，
 * 于是调用方还会得到一个「成功」。这正是「点了没反应但提示成功」的由来。
 *
 * <p>唯一可靠的路子是调 {@code ISub} / {@code ITelephony} 的 binder 接口。App 进程是普通
 * uid，调用会被权限挡掉；而 root 进程在 {@code ActivityManager.checkComponentPermission}
 * 里被直接放行。所以把这个类单独编译成一个小 dex，用
 * {@code CLASSPATH=<dex> app_process / com.hotspotgate.app.bridge.SystemBridge} 跑起来。
 *
 * <p>这个类被单独编译，<b>不参与主 apk 的编译</b>（整包 apk 当 CLASSPATH 会让 app_process
 * 直接被杀——Compose 那套 dex 太大了）。所以这里只能用反射和 framework 自带的类，
 * 不能引用项目里的任何其它代码，也不能用 Kotlin。
 *
 * <p>输出协议：成功打印 {@code OK[ <值>]}，失败打印 {@code ERR <原因>} 并以 1 退出。
 */
public final class SystemBridge {

    private static final String ISUB = "com.android.internal.telephony.ISub";
    private static final String ITELEPHONY = "com.android.internal.telephony.ITelephony";

    /** {@code TelephonyManager.DATA_ENABLED_REASON_USER}——用户在设置里的那个总开关。 */
    private static final int REASON_USER = 0;

    public static void main(String[] args) {
        try {
            if (args.length == 0) {
                fail("缺少子命令");
                return;
            }
            String command = args[0];
            if ("wifi-read".equals(command) || "wifi-write".equals(command)) {
                ok(softAp(args));
            } else if ("get-default-data".equals(command)) {
                ok(String.valueOf(getDefaultDataSubId()));
            } else if ("set-default-data".equals(command)) {
                int subId = Integer.parseInt(args[1]);
                // 切数据卡会让当前链路断开重连，已经是目标卡就别白折腾一次
                if (getDefaultDataSubId() != subId) setDefaultDataSubId(subId);
                // 回读，让调用方拿到系统真正认下来的值而不是我们请求的值
                ok(String.valueOf(awaitDefaultData(subId)));
            } else if ("get-data-enabled".equals(command)) {
                ok(String.valueOf(isUserDataEnabled(Integer.parseInt(args[1]))));
            } else if ("set-data-enabled".equals(command)) {
                int subId = Integer.parseInt(args[1]);
                boolean enabled = Boolean.parseBoolean(args[2]);
                String callingPackage = args.length > 3 ? args[3] : "com.android.shell";
                if (isUserDataEnabled(subId) != enabled) {
                    setDataEnabled(subId, enabled, callingPackage);
                }
                ok(String.valueOf(awaitDataEnabled(subId, enabled)));
            } else {
                fail("未知子命令 " + command);
            }
        } catch (Throwable t) {
            fail(describe(t));
        }
    }

    /** Read or update the persistent MIUI SoftAP configuration through WifiService. */
    private static String softAp(String[] args) throws Exception {
        Object wifi = service("wifi", "android.net.wifi.IWifiManager");
        Method getter = wifi.getClass().getMethod("getSoftApConfiguration");
        SoftApConfiguration config = (SoftApConfiguration) getter.invoke(wifi);
        if ("wifi-write".equals(args[0])) {
            // Keep MIUI's client limits and blocked-device list while changing hotspot fields.
            JSONObject request = new JSONObject(args[1]);
            Class<SoftApConfiguration.Builder> type = SoftApConfiguration.Builder.class;
            SoftApConfiguration.Builder builder = type.getConstructor(SoftApConfiguration.class)
                    .newInstance(config);
            type.getMethod("setSsid", String.class).invoke(builder, request.getString("ssid"));
            int security = request.getInt("security");
            type.getMethod("setPassphrase", String.class, int.class).invoke(builder,
                    security == 0 ? null : request.getString("password"), security);
            type.getMethod("setBand", int.class).invoke(builder, request.getInt("band"));
            boolean saved = (Boolean) wifi.getClass()
                    .getMethod("setSoftApConfiguration", SoftApConfiguration.class, String.class)
                    .invoke(wifi, builder.build(), "com.android.shell");
            if (!saved) throw new IllegalStateException("系统拒绝保存热点设置");
            config = (SoftApConfiguration) getter.invoke(wifi);
            if (!request.getString("ssid").equals(config.getSsid())
                    || security != config.getSecurityType()
                    || !request.getString("password").equals(config.getPassphrase())
                    || (request.getInt("band") != 0
                    && config.getChannels().get(request.getInt("band"), Integer.MIN_VALUE)
                    != 0)) {
                throw new IllegalStateException("系统回读的热点设置与请求不一致");
            }
        }
        return new JSONObject().put("ssid", config.getSsid())
                .put("password", config.getPassphrase())
                .put("security", config.getSecurityType())
                .put("channels", config.getChannels().toString()).toString();
    }

    // ---- ISub ----

    private static int getDefaultDataSubId() throws Exception {
        Object sub = service("isub", ISUB);
        return (Integer) sub.getClass().getMethod("getDefaultDataSubId").invoke(sub);
    }

    private static void setDefaultDataSubId(int subId) throws Exception {
        Object sub = service("isub", ISUB);
        sub.getClass().getMethod("setDefaultDataSubId", int.class).invoke(sub, subId);
    }

    // ---- ITelephony ----

    private static boolean isUserDataEnabled(int subId) throws Exception {
        Object telephony = service("phone", ITELEPHONY);
        return (Boolean) telephony.getClass()
                .getMethod("isUserDataEnabled", int.class)
                .invoke(telephony, subId);
    }

    /**
     * 开关某张卡的移动数据。
     *
     * <p>走 USER 这个 reason，跟用户自己在系统设置里拨那个开关是同一条路径：
     * 状态看得见、用户随时能自己扳回来，也不会跟运营商策略、热管理那些 reason 打架。
     */
    private static void setDataEnabled(int subId, boolean enabled, String callingPackage)
            throws Exception {
        Object telephony = service("phone", ITELEPHONY);
        telephony.getClass()
                .getMethod("setDataEnabledForReason", int.class, int.class, boolean.class,
                        String.class)
                .invoke(telephony, subId, REASON_USER, enabled, callingPackage);
    }

    // ---- 回读 ----
    //
    // 这两个 setter 返回之后状态并不立刻可见：telephony 那边还要过一遍
    // MultiSimSettingController 的联动（副卡开数据会把默认数据卡也带过去），实测要几秒。
    // 立刻回读只会读到中间态，把「已经生效」误判成「系统拒绝了」。所以轮询到落定为止。

    private static final long SETTLE_TIMEOUT_MS = 8000;
    private static final long SETTLE_POLL_MS = 200;

    private static boolean awaitDataEnabled(int subId, boolean expected) throws Exception {
        long deadline = System.currentTimeMillis() + SETTLE_TIMEOUT_MS;
        boolean actual = isUserDataEnabled(subId);
        while (actual != expected && System.currentTimeMillis() < deadline) {
            Thread.sleep(SETTLE_POLL_MS);
            actual = isUserDataEnabled(subId);
        }
        return actual;
    }

    private static int awaitDefaultData(int expected) throws Exception {
        long deadline = System.currentTimeMillis() + SETTLE_TIMEOUT_MS;
        int actual = getDefaultDataSubId();
        while (actual != expected && System.currentTimeMillis() < deadline) {
            Thread.sleep(SETTLE_POLL_MS);
            actual = getDefaultDataSubId();
        }
        return actual;
    }

    // ---- 基础设施 ----

    private static Object service(String name, String iface) throws Exception {
        Class<?> serviceManager = Class.forName("android.os.ServiceManager");
        IBinder binder = (IBinder) serviceManager
                .getMethod("getService", String.class)
                .invoke(null, name);
        if (binder == null) throw new IllegalStateException("系统服务 " + name + " 不存在");
        Class<?> stub = Class.forName(iface + "$Stub");
        return stub.getMethod("asInterface", IBinder.class).invoke(null, binder);
    }

    /** 反射调用的真实异常裹在 InvocationTargetException 里，剥出来才有诊断价值。 */
    private static String describe(Throwable t) {
        Throwable cause = t;
        while (cause.getCause() != null) cause = cause.getCause();
        String message = cause.getMessage();
        return cause.getClass().getSimpleName() + (message == null ? "" : ": " + message);
    }

    private static void ok(String value) {
        System.out.println(value == null ? "OK" : "OK " + value);
    }

    private static void fail(String reason) {
        System.out.println("ERR " + reason);
        System.exit(1);
    }

    private SystemBridge() {
    }
}
