package com.wing.locationspooferunlock;

import android.content.Context;
import android.os.Bundle;
import android.widget.Toast;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Local LSPosed hook for LocationSpoofer 3.3.0.
 *
 * It rewrites the in-memory CloudAccount model after every construction and also
 * replaces the relevant getters. The server response is not modified; this is a
 * client-side account/entitlement override for the signed-in session.
 */
public final class LocationSpooferUnlock implements IXposedHookLoadPackage {
    private static final String TAG = "LocationSpooferUnlock";
    private static final String TARGET_PACKAGE = "com.vincenthzr.locationspoofer";
    private static final String ACCOUNT_CLASS =
            "com.vincenthzr.locationspoofer.data.cloud.CloudAccount";
    private static final String FORMATTER_CLASS = "yi2";
    private static final String UPDATE_CLASS = "rr3";
    private static final String MAIN_ACTIVITY_CLASS =
            "com.vincenthzr.locationspoofer.MainActivity";
    private static volatile boolean welcomeShown = false;

    private static final String MEMBERSHIP_PLAN = "pro";
    private static final String MEMBERSHIP_PLAN_ID = "year";
    private static final String MEMBERSHIP_PLAN_NAME = "Yearly Membership";
    private static final String MEMBERSHIP_TIER = "year";

    // 2099-12-31 23:59:59.999 (Asia/Shanghai)
    private static final long EXPIRY_MS = 4102415999999L;

    // CloudAccount.searchLimit is an int, so the real in-memory value is
    // clamped to Integer.MAX_VALUE. The UI formatter hook below presents it as
    // 9999999999 without altering unrelated resource strings.
    private static final int QUOTA_INT = Integer.MAX_VALUE;
    private static final String QUOTA_DISPLAY = "9999999999";

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) throws Throwable {
        if (!TARGET_PACKAGE.equals(lpparam.packageName)) {
            return;
        }

        try {
            hookAccount(lpparam.classLoader);
            hookQuotaDisplay(lpparam.classLoader);

            try {
                hookUpdate(lpparam.classLoader);
            } catch (Throwable t) {
                XposedBridge.log(TAG + ": update hook failed: " + t);
            }

            try {
                hookWelcome(lpparam.classLoader);
            } catch (Throwable t) {
                XposedBridge.log(TAG + ": welcome hook failed: " + t);
            }

            XposedBridge.log(TAG + ": hooked " + TARGET_PACKAGE);
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": hook failed: " + t);
            XposedBridge.log(t);
        }
    }

    private static void hookAccount(ClassLoader classLoader) {
        final Class<?> accountClass = XposedHelpers.findClass(ACCOUNT_CLASS, classLoader);

        XposedBridge.hookAllConstructors(accountClass, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                Object account = param.thisObject;

                setObject(account, "subscriptionExpiresAt", Long.valueOf(EXPIRY_MS));
                setObject(account, "plan", MEMBERSHIP_PLAN);
                setObject(account, "membershipPlanId", MEMBERSHIP_PLAN_ID);
                setObject(account, "membershipPlanName", MEMBERSHIP_PLAN_NAME);
                setObject(account, "membershipTier", MEMBERSHIP_TIER);

                setInt(account, "searchLimit", QUOTA_INT);
                setInt(account, "searchUsed", 0);
                setInt(account, "extraQuotaRemaining", QUOTA_INT);
                setLong(account, "resetsAt", EXPIRY_MS);

                setBoolean(account, "approvedFreeAccess", true);
                setBoolean(account, "softwareMembershipRequired", false);
            }
        });

        replaceGetter(accountClass, "getSubscriptionExpiresAt", Long.valueOf(EXPIRY_MS));
        replaceGetter(accountClass, "getPlan", MEMBERSHIP_PLAN);
        replaceGetter(accountClass, "getMembershipPlanId", MEMBERSHIP_PLAN_ID);
        replaceGetter(accountClass, "getMembershipPlanName", MEMBERSHIP_PLAN_NAME);
        replaceGetter(accountClass, "getMembershipTier", MEMBERSHIP_TIER);
        replaceGetter(accountClass, "getSearchLimit", Integer.valueOf(QUOTA_INT));
        replaceGetter(accountClass, "getSearchUsed", Integer.valueOf(0));
        replaceGetter(accountClass, "getExtraQuotaRemaining", Integer.valueOf(QUOTA_INT));
        replaceGetter(accountClass, "getResetsAt", Long.valueOf(EXPIRY_MS));
        replaceGetter(accountClass, "getApprovedFreeAccess", Boolean.TRUE);
        replaceGetter(accountClass, "getSoftwareMembershipRequired", Boolean.FALSE);
    }

    /**
     * The account model stores the call allowance as a 32-bit int. The main
     * Compose screens obtain the limit through Resource.getString(), so this
     * after-hook changes only the two quota labels that were fed the clamped
     * value. It deliberately leaves plan cards and unrelated strings alone.
     */
    private static void hookQuotaDisplay(ClassLoader classLoader) {
        final Class<?> formatterClass = XposedHelpers.findClass(FORMATTER_CLASS, classLoader);

        XposedBridge.hookAllMethods(formatterClass, "o", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                Object result = param.getResult();
                if (!(result instanceof String)) {
                    return;
                }
                String text = (String) result;
                String replacement = rewriteQuotaLabel(text);
                if (!text.equals(replacement)) {
                    param.setResult(replacement);
                }
            }
        });
    }


    /**
     * rr3.g() is the update coordinator's entry point. Making it a no-op stops
     * the client from starting update checks/downloads on launch.
     */
    private static void hookUpdate(ClassLoader classLoader) {
        final Class<?> updateClass = XposedHelpers.findClass(UPDATE_CLASS, classLoader);
        XposedHelpers.findAndHookMethod(updateClass, "g", new XC_MethodReplacement() {
            @Override
            protected Object replaceHookedMethod(MethodHookParam param) {
                return null;
            }
        });
    }

    /**
     * Shows the local module banner once after the launcher activity has been
     * created. It is a process-local flag, so rotations do not spam the toast.
     */
    private static void hookWelcome(ClassLoader classLoader) {
        final Class<?> mainActivity = XposedHelpers.findClass(MAIN_ACTIVITY_CLASS, classLoader);
        XposedHelpers.findAndHookMethod(mainActivity, "onCreate", Bundle.class, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (welcomeShown) {
                    return;
                }
                welcomeShown = true;
                try {
                    Toast.makeText((Context) param.thisObject, "Unlock by Wing",
                            Toast.LENGTH_SHORT).show();
                } catch (Throwable t) {
                    XposedBridge.log(TAG + ": toast failed: " + t);
                }
            }
        });
    }

    private static String rewriteQuotaLabel(String text) {
        if (!text.contains("calls") && !text.contains("Calls")) {
            return text;
        }

        final String clamped = String.valueOf(QUOTA_INT);

        if (text.contains(" calls / calendar month")) {
            return text.replace(clamped, QUOTA_DISPLAY);
        }

        if (text.startsWith("Calls this period:")
                || text.startsWith("Calls on this device this period:")) {
            return text.replace(" / " + clamped, " / " + QUOTA_DISPLAY);
        }

        if (text.startsWith("Extra calls remaining: " + clamped)) {
            return "Extra calls remaining: " + QUOTA_DISPLAY;
        }

        return text;
    }

    private static void replaceGetter(Class<?> clazz, String name, final Object value) {
        XposedHelpers.findAndHookMethod(clazz, name, new XC_MethodReplacement() {
            @Override
            protected Object replaceHookedMethod(MethodHookParam param) {
                return value;
            }
        });
    }

    private static void setObject(Object target, String field, Object value) {
        try {
            XposedHelpers.setObjectField(target, field, value);
        } catch (Throwable ignored) {
            // A getter override still covers this field.
        }
    }

    private static void setInt(Object target, String field, int value) {
        try {
            XposedHelpers.setIntField(target, field, value);
        } catch (Throwable ignored) {
            // A getter override still covers this field.
        }
    }

    private static void setLong(Object target, String field, long value) {
        try {
            XposedHelpers.setLongField(target, field, value);
        } catch (Throwable ignored) {
            // A getter override still covers this field.
        }
    }

    private static void setBoolean(Object target, String field, boolean value) {
        try {
            XposedHelpers.setBooleanField(target, field, value);
        } catch (Throwable ignored) {
            // A getter override still covers this field.
        }
    }
}
