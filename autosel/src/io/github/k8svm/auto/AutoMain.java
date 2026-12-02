package io.github.k8svm.auto;

import android.content.Context;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.SystemClock;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * NEMESIS service k8avs.auto (app_process, uid=system): after the driver presses the camera key in D,
 * press the stock "rear camera" (10) and "around view" (15) menu buttons, the same requests the stock
 * touch buttons send (com.hkmc.pgs.AvmManager.requestSelectMenu). No app injection, no window change.
 *
 * A camera session starts with 1 -> 3, 1 -> 21 (select 10 -> 23 -> select 15 -> 22) or 1 -> 23 (select 15 -> 22).
 * The start view does not tell the speed (a sensor or the key can open 21 while stopped), so the setting is always
 * picked from the measured BCM speed: below 10 km/h -> dlow, otherwise dhigh. Speed unknown or P -> nothing.
 * The setting is checked again before each selection. Unexpected views and the 6 s deadline cancel the session.
 * The two D settings inherit persist.sys.k8avs.on when unset. persist.sys.k8avs.dry=1 logs without pressing.
 */
public final class AutoMain {
    static final int OFF = 1, FRONT = 3, KEY = 21, TARGET = 22, REAR_WIDE = 23;
    static final String LOW_SPEED = "persist.sys.k8avs.dlow";
    static final String HIGH_SPEED = "persist.sys.k8avs.dhigh";

    static Context vehicleContext;
    static String sessionSetting;

    static Handler main;
    static Object avm;
    static Method selectMenu;
    static int view = -1;
    static long revision, lastMenuRevision, deadline;
    static int lastMenu;

    public static void main(String[] args) throws Exception {
        Looper.prepareMainLooper();
        main = new Handler();
        Context ctx = context();
        vehicleContext = ctx;
        log("start, context " + (ctx == null ? "null" : ctx.getClass().getName()));
        Class<?> am = Class.forName("com.hkmc.pgs.AvmManager");
        avm = am.getConstructor(Context.class).newInstance(ctx);
        selectMenu = am.getMethod("requestSelectMenu", int.class);
        Class<?> li = Class.forName("com.hkmc.pgs.AvmStatusListener");
        am.getMethod("addListener", li).invoke(avm, new com.hkmc.pgs.AvmStatusListener() {
            @Override
            public void onAvmStatus(final int v, final int display, int rearOpt, int frontOpt) {
                main.post(new Runnable() {
                    @Override public void run() { status(v, display); }
                });
            }
        });
        log("avm listener registered" + (dry() ? " (dry run)" : ""));
        Looper.loop();
    }

    static Context context() throws Exception {
        Class<?> at = Class.forName("android.app.ActivityThread");
        Object thread = at.getMethod("systemMain").invoke(null);
        return (Context) at.getMethod("getSystemContext").invoke(thread);
    }

    /** main thread */
    static void status(int v, int display) {
        if (v == view) return;
        int prev = view;
        view = v;
        revision++;
        log("view " + prev + " -> " + v + " display " + display);
        if (prev == -1) return;
        step(prev, v, revision);
    }

    static void step(int prev, int v, long rev) {
        if (prev == OFF) {
            lastMenu = 0;
            sessionSetting = startingSetting(v);
            if (sessionSetting == null || !enabled(sessionSetting)) return;
            deadline = SystemClock.uptimeMillis() + 6000;
            if (v == REAR_WIDE) {
                lastMenu = 10;
                select(15, REAR_WIDE, rev, 500);
            } else {
                select(10, v, rev, 800);
            }
            log("auto start from view " + v);
        } else if (sessionSetting != null && lastMenuRevision + 1 == rev
                && SystemClock.uptimeMillis() <= deadline) {
            if (lastMenu == 10 && v == REAR_WIDE) select(15, REAR_WIDE, rev, 500);
            if (lastMenu == 15 && v == TARGET) log("auto done (view 22)");
        }
    }

    static void select(final int menu, final int expected, final long rev, long delayMs) {
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (revision != rev || view != expected || SystemClock.uptimeMillis() > deadline
                        || (menu == 15 && lastMenu != 10) || !enabled(sessionSetting)) {
                    log("auto skip " + menu + " (view " + view + ")");
                    return;
                }
                lastMenu = menu;
                lastMenuRevision = rev;
                if (dry()) { log("dry run: would requestSelectMenu(" + menu + ")"); return; }
                try {
                    Object r = selectMenu.invoke(avm, menu);
                    if (r instanceof Integer && (Integer) r < 0) lastMenu = 0;
                    log("requestSelectMenu(" + menu + ") -> " + r + " (view " + expected + ")");
                } catch (Throwable t) {
                    lastMenu = 0;
                    log("requestSelectMenu(" + menu + ") failed: " + t);
                }
            }
        }, delayMs);
    }

    static String prop(String key) {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            return (String) sp.getMethod("get", String.class, String.class).invoke(null, key, "");
        } catch (Throwable t) {
            return "";
        }
    }

    static String startingSetting(int view) {
        if (view != FRONT && view != KEY && view != REAR_WIDE) return null;
        float speed;
        try {
            speed = speedKmh();
        } catch (Exception e) {
            log("auto skip view " + view + ": speed unavailable: " + e);
            return null;
        }
        if (Float.isInfinite(speed) || Float.isNaN(speed) || speed < 0) {
            log("auto skip view " + view + ": speed unavailable (" + speed + ")");
            return null;
        }
        Boolean park = gearP();
        // 23 can also open in P or R, so it needs a confirmed non-P gear; 3 and 21 only open in D.
        if (Boolean.TRUE.equals(park) || (view == REAR_WIDE && park == null)) {
            log("auto skip view " + view + ": gear P or unknown");
            return null;
        }
        String setting = speed < 10 ? LOW_SPEED : HIGH_SPEED;
        log("view " + view + " speed " + speed + " -> " + setting + "=" + prop(setting).trim()
                + (enabled(setting) ? " (on)" : " (off)"));
        return setting;
    }

    /** TRUE in P, FALSE out of P, null when the gear cannot be read. */
    static Boolean gearP() {
        try {
            Class<?> pm = Class.forName("com.hkmc.pgs.PgsManager");
            Object pgs = pm.getConstructor(Context.class).newInstance(vehicleContext);
            Object r = pm.getMethod("getGearPStatus").invoke(pgs);
            return r instanceof Boolean ? (Boolean) r : null;
        } catch (Throwable t) {
            log("gear unavailable: " + t);
            return null;
        }
    }

    /** Same read-only BCM speed query as the easy access engine. */
    static float speedKmh() throws Exception {
        Class<?> sm = Class.forName("android.os.ServiceManager");
        IBinder bcm = (IBinder) sm.getMethod("getService", String.class).invoke(null, "com.hkmc.micom.bcm");
        if (bcm == null) return Float.NaN;
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken("com.hkmc.bcm.IBCMService");
            if (!bcm.transact(0x2f, data, reply, 0)) return Float.NaN;
            reply.readException();
            return reply.readFloat();
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    static boolean enabled(String setting) {
        String value = prop(setting).trim();
        if ("1".equals(value) || "on".equals(value) || "true".equals(value)) return true;
        if (isOff(value)) return false;
        return !isOff(prop("persist.sys.k8avs.on").trim());
    }

    private static boolean isOff(String value) {
        return "0".equals(value) || "off".equals(value) || "false".equals(value);
    }

    static boolean dry() {
        return "1".equals(prop("persist.sys.k8avs.dry"));
    }

    static void log(String s) {
        System.out.println(new SimpleDateFormat("MM-dd HH:mm:ss.SSS").format(new Date()) + " " + s);
        System.out.flush();
    }
}
