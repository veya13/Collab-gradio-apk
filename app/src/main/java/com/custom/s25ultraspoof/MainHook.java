package com.custom.s25ultraspoof;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Environment;
import android.widget.ImageView;
import androidx.annotation.NonNull;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.annotations.AfterInvocation;
import io.github.libxposed.api.annotations.BeforeInvocation;
import io.github.libxposed.api.annotations.XposedHooker;

public class MainHook extends XposedModule {
    private static final String TARGET_PRODUCT_NAME = "Galaxy S25 Ultra";
    private static final String TARGET_MODEL_NAME = "SM-S938B/DS";
    private static final String TARGET_MODEL_CODE = "SM-S938B";
    private static final String TARGET_DEVICE_CODE = "pa3q";
    private static Bitmap cachedS25Bitmap = null;

    public MainHook(@NonNull XposedInterface base, @NonNull ModuleLoadedParam param) {
        super(base, param);
    }

    @Override
    public void onPackageLoaded(@NonNull PackageLoadedParam param) {
        super.onPackageLoaded(param);
        if (!"com.android.settings".equals(param.getPackageName()) || !param.isFirstPackage()) return;
        spoofBuildFields();
        hookSystemProperties(param.getClassLoader());
        hookOneUI9DeviceInfo(param.getClassLoader());
        hookDeviceImageResources();
    }

    private void spoofBuildFields() {
        setStaticField(Build.class, "MODEL", TARGET_MODEL_CODE);
        setStaticField(Build.class, "PRODUCT", TARGET_DEVICE_CODE);
        setStaticField(Build.class, "DEVICE", TARGET_DEVICE_CODE);
        setStaticField(Build.class, "MANUFACTURER", "samsung");
        setStaticField(Build.class, "BRAND", "samsung");
    }

    private void setStaticField(Class<?> clazz, String fieldName, Object value) {
        try {
            Field field = clazz.getDeclaredField(fieldName);
            field.setAccessible(true);
            field.set(null, value);
        } catch (Throwable ignored) {}
    }

    private void hookSystemProperties(ClassLoader cl) {
        try {
            Class<?> sysProps = cl.loadClass("android.os.SystemProperties");
            for (Method m : sysProps.getDeclaredMethods()) {
                if ("get".equals(m.getName())) hook(m, SystemPropsHooker.class);
            }
        } catch (Throwable ignored) {}
    }

    @XposedHooker
    public static class SystemPropsHooker implements Hooker {
        @AfterInvocation
        public static void after(@NonNull AfterHookCallback callback) {
            Object argsObj = callback.getArgs();
            if (argsObj == null || Array.getLength(argsObj) == 0) return;
            Object firstArg = Array.get(argsObj, 0);
            if (!(firstArg instanceof String)) return;
            switch ((String) firstArg) {
                case "ro.product.model": case "ro.product.vendor.model":
                case "ro.product.system.model": case "ro.product.odm.model":
                case "ro.product.system_ext.model": case "ro.boot.em.model":
                    callback.setResult(TARGET_MODEL_CODE); break;
                case "ro.product.marketname": case "ro.product.vendor.marketname":
                case "ro.product.system.marketname": case "ro.config.marketing_name":
                    callback.setResult(TARGET_PRODUCT_NAME); break;
                case "ro.product.name": case "ro.product.device": case "ro.product.vendor.device":
                    callback.setResult(TARGET_DEVICE_CODE); break;
                case "ril.product_code":
                    callback.setResult("SM-S938BZKDXID"); break;
            }
        }
    }

    private void hookOneUI9DeviceInfo(ClassLoader cl) {
        String[] classes = {
            "com.samsung.android.settings.deviceinfo.aboutphone.SecMyDeviceInfoFragment",
            "com.samsung.android.settings.deviceinfo.aboutphone.DeviceInfoHeaderPreferenceController",
            "com.samsung.android.settings.deviceinfo.aboutphone.ModelNamePreferenceController",
            "com.samsung.android.settings.deviceinfo.aboutphone.ProductNamePreferenceController",
            "com.samsung.android.settings.deviceinfo.DeviceInfoUtils"
        };
        for (String className : classes) {
            try {
                Class<?> clazz = cl.loadClass(className);
                for (Method m : clazz.getDeclaredMethods()) {
                    String name = m.getName().toLowerCase();
                    if (m.getReturnType() == String.class && (name.contains("model") || name.contains("product") || name.contains("market") || name.contains("devicename"))) {
                        hook(m, TextOverrideHooker.class);
                    }
                    if (name.contains("image") || name.contains("icon") || name.contains("photo") || name.contains("header")) {
                        hook(m, HeaderImageHooker.class);
                    }
                }
            } catch (Throwable ignored) {}
        }
    }
    @XposedHooker
    public static class TextOverrideHooker implements Hooker {
        @AfterInvocation
        public static void after(@NonNull AfterHookCallback callback) {
            Object res = callback.getResult();
            if (!(res instanceof String)) return;
            String val = (String) res;
            if (val.contains("SM-G998") || val.contains("SM-S94") || val.startsWith("SM-")) {
                callback.setResult(val.contains("/DS") ? TARGET_MODEL_NAME : TARGET_MODEL_CODE);
            } else if (val.contains("S21") || val.contains("S26") || val.contains("Galaxy")) {
                callback.setResult(TARGET_PRODUCT_NAME);
            }
        }
    }

    @XposedHooker
    public static class HeaderImageHooker implements Hooker {
        @BeforeInvocation
        public static void before(@NonNull BeforeHookCallback callback) {
            Object thiz = callback.getThisObject();
            if (thiz == null) return;
            try {
                Context ctx = (Context) thiz.getClass().getMethod("getContext").invoke(thiz);
                if (ctx != null) overwriteCachedDeviceImages(ctx);
            } catch (Throwable ignored) {}
        }
    }

    private void hookDeviceImageResources() {
        try {
            for (Method m : Resources.class.getDeclaredMethods()) {
                if ("getDrawable".equals(m.getName()) || "getDrawableForDensity".equals(m.getName())) hook(m, ResourceDrawableHooker.class);
            }
            for (Method m : ImageView.class.getDeclaredMethods()) {
                if ("setImageDrawable".equals(m.getName()) || "setImageBitmap".equals(m.getName())) hook(m, ImageViewHooker.class);
            }
        } catch (Throwable ignored) {}
    }

    @XposedHooker
    public static class ResourceDrawableHooker implements Hooker {
        @AfterInvocation
        public static void after(@NonNull AfterHookCallback callback) {
            Object argsObj = callback.getArgs();
            if (argsObj == null || Array.getLength(argsObj) == 0) return;
            Object firstArg = Array.get(argsObj, 0);
            if (!(firstArg instanceof Integer)) return;
            Resources res = (Resources) callback.getThisObject();
            if (res == null) return;
            try {
                String entry = res.getResourceEntryName((Integer) firstArg).toLowerCase();
                if (entry.contains("device_image") || entry.contains("about_phone_device") || entry.contains("sec_device_info") || entry.contains("my_device_image")) {
                    Bitmap bmp = getS25UltraBitmap(res);
                    if (bmp != null) callback.setResult(new BitmapDrawable(res, bmp));
                }
            } catch (Throwable ignored) {}
        }
    }

    @XposedHooker
    public static class ImageViewHooker implements Hooker {
        @BeforeInvocation
        public static void before(@NonNull BeforeHookCallback callback) {
            Object thiz = callback.getThisObject();
            if (!(thiz instanceof ImageView)) return;
            ImageView iv = (ImageView) thiz;
            if (iv.getId() <= 0) return;
            try {
                String idName = iv.getResources().getResourceEntryName(iv.getId()).toLowerCase();
                if (idName.contains("device_image") || idName.contains("phone_image") || idName.contains("device_img")) {
                    Bitmap bmp = getS25UltraBitmap(iv.getResources());
                    Object argsObj = callback.getArgs();
                    if (bmp != null && argsObj != null && Array.getLength(argsObj) > 0) {
                        Object firstArg = Array.get(argsObj, 0);
                        if (firstArg instanceof Drawable) Array.set(argsObj, 0, new BitmapDrawable(iv.getResources(), bmp));
                        else if (firstArg instanceof Bitmap) Array.set(argsObj, 0, bmp);
                    }
                }
            } catch (Throwable ignored) {}
        }
    }

    private static void overwriteCachedDeviceImages(Context ctx) {
        Bitmap bmp = getS25UltraBitmap(ctx.getResources());
        if (bmp == null) return;
        File[] dirs = {ctx.getFilesDir(), ctx.getCacheDir()};
        String[] names = {"DeviceImage.png", "device_image.png", "about_device_image.png"};
        for (File dir : dirs) {
            if (dir == null || !dir.exists()) continue;
            for (String name : names) {
                try (FileOutputStream fos = new FileOutputStream(new File(dir, name))) {
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
                } catch (Throwable ignored) {}
            }
        }
    }

    private static Bitmap getS25UltraBitmap(Resources res) {
        if (cachedS25Bitmap != null && !cachedS25Bitmap.isRecycled()) return cachedS25Bitmap;
        try {
            File sd = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "s25_ultra.png");
            if (sd.exists() && sd.canRead()) {
                Bitmap b = BitmapFactory.decodeFile(sd.getAbsolutePath());
                if (b != null) return cachedS25Bitmap = b;
            }
        } catch (Throwable ignored) {}
        try (InputStream is = res.getAssets().open("s25_ultra_device.png")) {
            Bitmap b = BitmapFactory.decodeStream(is);
            if (b != null) return cachedS25Bitmap = b;
        } catch (Throwable ignored) {}
        return cachedS25Bitmap = renderS25UltraFallback();
    }

    private static Bitmap renderS25UltraFallback() {
        Bitmap bmp = Bitmap.createBitmap(420, 680, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.parseColor("#8A99AD"));
        c.drawRoundRect(new RectF(30, 20, 390, 660), 46, 46, p);
        p.setShader(new LinearGradient(38, 28, 382, 652, Color.parseColor("#3B4859"), Color.parseColor("#1D242E"), Shader.TileMode.CLAMP));
        c.drawRoundRect(new RectF(38, 28, 382, 652), 40, 40, p);
        p.setShader(null);
        int[] cy = {115, 215, 315};
        for (int y : cy) {
            p.setColor(Color.parseColor("#0D1015")); c.drawCircle(115, y, 36, p);
            p.setColor(Color.parseColor("#2A3442")); c.drawCircle(115, y, 25, p);
            p.setColor(Color.parseColor("#111722")); c.drawCircle(115, y, 16, p);
            p.setColor(Color.parseColor("#4F86C6")); c.drawCircle(109, y - 6, 5, p);
        }
        p.setColor(Color.parseColor("#0D1015")); c.drawCircle(195, 115, 22, p);
        p.setColor(Color.parseColor("#252E3A")); c.drawCircle(195, 115, 13, p);
        p.setColor(Color.parseColor("#FFF4D2")); c.drawCircle(195, 175, 11, p);
        p.setColor(Color.parseColor("#0D1015")); c.drawCircle(195, 235, 24, p);
        p.setColor(Color.parseColor("#252E3A")); c.drawCircle(195, 235, 14, p);
        return bmp;
    }
}
