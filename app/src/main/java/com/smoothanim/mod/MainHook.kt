package com.smoothanim.mod

import android.animation.Animator
import android.animation.AnimatorSet
import android.animation.ValueAnimator
import android.view.animation.Animation
import android.view.animation.AnimationSet
import android.view.animation.DecelerateInterpolator
import android.view.animation.Interpolator
import android.view.animation.PathInterpolator
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.lang.reflect.Method
import java.lang.reflect.Modifier

private const val TAG = "[SmoothAnim] "
private const val MODULE_PKG = "com.smoothanim.mod"

class MainHook : IXposedHookLoadPackage {

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        when (lpparam.packageName) {
            "com.android.systemui" -> hookTransitionAnimation(lpparam)
            "com.android.launcher3" -> hookLauncher(lpparam)
        }
    }

    // ---------- Konfigurasi (dibaca ulang setiap animasi dibuat) ----------

    private val prefs by lazy { XSharedPreferences(MODULE_PKG, "settings") }

    private fun scale(): Float {
        prefs.reload()
        return prefs.getInt("scale_pct", 100).coerceIn(30, 200) / 100f
    }

    private fun interpolator(): Interpolator? {
        return when (prefs.getInt("interp", 4)) {
            1 -> PathInterpolator(0.05f, 0.7f, 0.1f, 1f)   // emphasized decelerate
            2 -> PathInterpolator(0.4f, 0f, 0.2f, 1f)      // fast-out-slow-in
            3 -> DecelerateInterpolator(1.8f)
            4 -> PathInterpolator(0.32f, 0.72f, 0f, 1f)    // mirip iOS
            else -> null                                    // bawaan ROM
        }
    }

    // ---------- Hook 1: animasi transisi window (SystemUI / Shell) ----------

    private fun hookTransitionAnimation(lpparam: XC_LoadPackage.LoadPackageParam) {
        val cls = XposedHelpers.findClassIfExists(
            "com.android.internal.policy.TransitionAnimation", lpparam.classLoader
        )
        if (cls == null) {
            XposedBridge.log(TAG + "TransitionAnimation tidak ditemukan")
            return
        }
        hookReturning(
            cls,
            match = { Animation::class.java.isAssignableFrom(it.returnType) }
        ) { result ->
            val s = scale()
            val ip = interpolator()
            scaleAnimation(result as Animation, s, ip)
        }
        XposedBridge.log(TAG + "hook TransitionAnimation aktif di systemui")
    }

    private fun scaleAnimation(a: Animation, s: Float, ip: Interpolator?) {
        if (a is AnimationSet) {
            // Jangan set durasi di AnimationSet (akan menimpa anak-anaknya)
            a.animations.forEach { scaleAnimation(it, s, ip) }
            return
        }
        val d = a.duration
        a.duration = (d * s).toLong()
        a.startOffset = (a.startOffset * s).toLong()
        if (ip != null && d >= 150) a.interpolator = ip
    }

    // ---------- Hook 2: animasi buka/tutup dari launcher ----------

    private fun hookLauncher(lpparam: XC_LoadPackage.LoadPackageParam) {
        val cls = XposedHelpers.findClassIfExists(
            "com.android.launcher3.QuickstepTransitionManager", lpparam.classLoader
        )
        if (cls == null) {
            XposedBridge.log(TAG + "QuickstepTransitionManager tidak ditemukan")
            return
        }
        hookReturning(
            cls,
            match = { Animator::class.java.isAssignableFrom(it.returnType) }
        ) { result ->
            val s = scale()
            val ip = interpolator()
            scaleAnimator(result as Animator, s, ip)
        }
        XposedBridge.log(TAG + "hook QuickstepTransitionManager aktif di launcher")
    }

    private fun scaleAnimator(a: Animator, s: Float, ip: Interpolator?) {
        when (a) {
            is AnimatorSet -> {
                a.childAnimations.forEach { scaleAnimator(it, s, ip) }
                a.startDelay = (a.startDelay * s).toLong()
                val d = a.duration
                if (d >= 0) a.duration = (d * s).toLong()
            }
            is ValueAnimator -> {
                val d = a.duration
                a.duration = (d * s).toLong()
                a.startDelay = (a.startDelay * s).toLong()
                if (ip != null && d >= 200) a.interpolator = ip
            }
        }
    }

    // ---------- Helper hook (tanpa bergantung signature) ----------

    private val depth = ThreadLocal.withInitial { 0 }

    /**
     * Hook semua method di [cls] yang lolos [match]. Karena method-method ini
     * sering saling memanggil, hasil hanya diproses di panggilan terluar
     * supaya tidak ter-skala dua kali.
     */
    private fun hookReturning(
        cls: Class<*>,
        match: (Method) -> Boolean,
        apply: (Any) -> Unit
    ) {
        cls.declaredMethods
            .filter { !Modifier.isAbstract(it.modifiers) && !it.isSynthetic && match(it) }
            .forEach { m ->
                try {
                    XposedBridge.hookMethod(m, object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            depth.set(depth.get()!! + 1)
                        }

                        override fun afterHookedMethod(param: MethodHookParam) {
                            val d = depth.get()!! - 1
                            depth.set(d)
                            val r = param.result
                            if (d == 0 && param.throwable == null && r != null) {
                                try {
                                    apply(r)
                                } catch (t: Throwable) {
                                    XposedBridge.log(TAG + "gagal skala ${m.name}: $t")
                                }
                            }
                        }
                    })
                } catch (t: Throwable) {
                    XposedBridge.log(TAG + "gagal hook ${m.name}: $t")
                }
            }
    }
}
