package com.rasanet.vpn

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

/**
 * Everything that keeps a live tunnel alive once the user leaves the app.
 *
 * The complaint this answers is specific: "when the app is supposed to keep
 * running in the background it does not — it disconnects". Three separate
 * mechanisms decide that on Android, and the app previously had none of the
 * three wired together:
 *
 *  1. **Process priority.** Handled by the foreground service and its
 *     notification (see [RasaNetVpnService.notification]), not here.
 *  2. **CPU scheduling.** With the screen off Android suspends the CPU, and a
 *     TUN that nobody is scheduled to pump stops moving bytes. The service
 *     holds a partial wake lock exactly while the screen is off and a tunnel is
 *     up — see `RasaNetVpnService.syncWakeLock` — because that is the only
 *     window in which the lock buys anything.
 *  3. **The OEM killer.** Doze and the vendor "battery saver" dialogs kill
 *     background services that are not on the battery-optimisation allow-list.
 *     Huawei, Xiaomi/HyperOS, Samsung and Oppo all do this. Being on the list is
 *     the documented fix, and asking for it needs a permission and a user tap,
 *     which is what this object exists for.
 *
 * The "wanted" latch is the difference between "the tunnel died" and "the user
 * turned it off". Auto-reconnect, the tile and the notification all read it, so
 * a session that the system killed is a session that is allowed to come back,
 * while an explicit Disconnect is final.
 */
object BackgroundGuard {

    /** The shared preferences file the rest of the app writes settings into. */
    private const val FILE = "settings"

    /** True from the moment a connect is requested until the user disconnects. */
    private const val KEY_WANTED = "tunnel_wanted"

    /** Set once the battery-optimisation dialog has been offered, so it is asked once. */
    private const val KEY_PROMPTED = "battery_prompt_offered"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /**
     * Record that the user wants a tunnel up (or does not any more).
     *
     * Written by the service on every connect and every explicit disconnect, and
     * read by whatever comes back after the process was killed — the tile, the
     * Quick Settings path, and a redelivered `ACTION_CONNECT`.
     */
    fun setTunnelWanted(context: Context, wanted: Boolean) {
        try {
            prefs(context).edit().putBoolean(KEY_WANTED, wanted).apply()
        } catch (_: Exception) {
        }
    }

    /** See [setTunnelWanted]. False on a fresh install, i.e. nothing to restore. */
    fun tunnelWanted(context: Context): Boolean = try {
        prefs(context).getBoolean(KEY_WANTED, false)
    } catch (_: Exception) {
        false
    }

    /**
     * Whether Android is currently allowed to put this app into Doze.
     *
     * Read by the service's watchdog: during Doze the CPU is suspended, so a
     * probe that fails says nothing about the tunnel. Tearing a session down on
     * evidence that could not be collected is exactly the "it disconnects on its
     * own overnight" report.
     */
    fun isBatteryOptimized(context: Context): Boolean = try {
        val power = context.getSystemService(PowerManager::class.java)
        power != null && !power.isIgnoringBatteryOptimizations(context.packageName)
    } catch (_: Exception) {
        // Unknown: behave as if we are optimised, which keeps the guard active.
        true
    }

    /**
     * The system dialog that puts this app on the Doze allow-list.
     *
     * `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` opens a one-tap "Allow"
     * prompt instead of the three-level Settings maze `ACTION_IGNORE_BATTERY_
     * OPTIMIZATION_SETTINGS` dumps the user into. It needs the
     * REQUEST_IGNORE_BATTERY_OPTIMIZATIONS permission, which the manifest holds,
     * and Google accepts it for VPN apps because a tunnel that Doze suspends is
     * not a tunnel.
     *
     * Returns false when the platform has no activity for the intent (some
     * vendor ROMs strip it), so the caller can fall back to the settings list.
     */
    fun requestExemption(context: Context): Boolean {
        val direct = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (launch(context, direct)) return true
        val list = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launch(context, list)
    }

    private fun launch(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (_: Exception) {
        false
    }

    /** True the first time only: the prompt is offered once per install. */
    fun shouldOfferPrompt(context: Context): Boolean {
        if (!isBatteryOptimized(context)) return false
        return try {
            !prefs(context).getBoolean(KEY_PROMPTED, false)
        } catch (_: Exception) {
            false
        }
    }

    /** Remember that the prompt was shown, whatever the user answered. */
    fun markPromptOffered(context: Context) {
        try {
            prefs(context).edit().putBoolean(KEY_PROMPTED, true).apply()
        } catch (_: Exception) {
        }
    }
}
