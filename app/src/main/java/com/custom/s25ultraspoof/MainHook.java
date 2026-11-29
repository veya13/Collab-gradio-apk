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

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

public class MainHook extends XposedModule {
    private static final String TARGET_PRODUCT_NAME = "Galaxy S25 Ultra";
    private static final String TARGET_MODEL_NAME = "SM-S938B/DS";
    private static final String TARGET_MODEL_CODE = "SM-S938B";
    private static final String TARGET_DEVICE_CODE = "pa3q";
    private static Bitmap cachedS25Bitmap = null;

    public MainHook(XposedInterface base, ModuleLoadedParam param) {
        super(base, param);
    }

    @Override
    public void onPackageLoaded(PackageLoadedParam param) {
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
                if ("get".equals(m.getName())) {
                    hook(m).intercept(chain -> {
                        List<Object> args = chain.getArgs();
                        if (args != null && !args.isEmpty() && args.get(0) instanceof String) {
                            switch ((String) args.get(0)) {
                                case "ro.product.model": case "ro.product.vendor.model":
                                case "ro.product.system.model": case "ro.product.odm.model":
                                case "ro.product.system_ext.model": case "ro.boot.em.model":
                                    return TARGET_MODEL_CODE;
                                case "ro.product.marketname": case "ro.product.vendor.marketname":
                                case "ro.product.system.marketname": case "ro.config.marketing_name":
                                    return TARGET_PRODUCT_NAME;
                                case "ro.product.name": case "ro.product.device": case "ro.product.vendor.device":
                                    return TARGET_DEVICE_CODE;
                                case "ril.product_code":
                                    return "SM-S938BZKDXID";
                            }
                        }
                        return chain.proceed();
                    });
                }
            }
        } catch (Throwable ignored) {}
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
                        hook(m).intercept(chain -> {
                            Object res = chain.proceed();
                            if (res instanceof String) {
                                String val = (String) res;
                                if (val.contains("SM-G998") || val.contains("SM-S94") || val.startsWith("SM-")) {
                                    return val.contains("/DS") ? TARGET_MODEL_NAME : TARGET_MODEL_CODE;
                                } else if (val.contains("S21") || val.contains("S26") || val.contains("Galaxy")) {
                                    return TARGET_PRODUCT_NAME;
                                }
                            }
                            return res;
                        });
                    }
                    if (name.contains("image") || name.contains("icon") || name.contains("photo") || name.contains("header")) {
                        hook(m).intercept(chain -> {
                            Object thiz = chain.getThisObject();
                            if (thiz != null) {
                                try {
                                    Context ctx = (Context) thiz.getClass().getMethod("getContext").invoke(thiz);
                                    if (ctx != null) overwriteCachedDeviceImages(ctx);
                                } catch (Throwable ignored) {}
                            }
                            return chain.proceed();
                        });
                    }
                }
            } catch (Throwable ignored) {}
        }
    }

    private void hookDeviceImageResources() {
        try {
            for (Method m : Resources.class.getDeclaredMethods()) {
                if ("getDrawable".equals(m.getName()) || "getDrawableForDensity".equals(m.getName())) {
                    hook(m).intercept(chain -> {
                        List<Object> args = chain.getArgs();
                        Object thiz = chain.getThisObject();
                        if (thiz instanceof Resources && args != null && !args.isEmpty() && args.get(0) instanceof Integer) {
                            Resources res = (Resources) thiz;
                            try {
                                String entry = res.getResourceEntryName((Integer) args.get(0)).toLowerCase();
                                if (entry.contains("device_image") || entry.contains("about_phone_device") || entry.contains("sec_device_info") || entry.contains("my_device_image")) {
                                    Bitmap bmp = getS25UltraBitmap(res);
                                    if (bmp != null) return new BitmapDrawable(res, bmp);
                                }
                            } catch (Throwable ignored) {}
                        }
                        return chain.proceed();
                    });
                }
            }
            for (Method m : ImageView.class.getDeclaredMethods()) {
                if ("setImageDrawable".equals(m.getName()) || "setImageBitmap".equals(m.getName())) {
                    hook(m).intercept(chain -> {
                        Object thiz = chain.getThisObject();
                        if (thiz instanceof ImageView) {
                            ImageView iv = (ImageView) thiz;
                            if (iv.getId() > 0) {
                                try {
                                    String idName = iv.getResources().getResourceEntryName(iv.getId()).toLowerCase();
                                    if (idName.contains("device_image") || idName.contains("phone_image") || idName.contains("device_img")) {
                                        Bitmap bmp = getS25UltraBitmap(iv.getResources());
                                        List<Object> args = chain.getArgs();
                                        if (bmp != null && args != null && !args.isEmpty()) {
                                            Object firstArg = args.get(0);
                                            if (firstArg instanceof Drawable) {
                                                return chain.proceed(new Object[]{new BitmapDrawable(iv.getResources(), bmp)});
                                            } else if (firstArg instanceof Bitmap) {
                                                return chain.proceed(new Object[]{bmp});
                                            }
                                        }
                                    }
                                } catch (Throwable ignored) {}
                            }
                        }
                        return chain.proceed();
                    });
                }
            }
        } catch (Throwable ignored) {}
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
