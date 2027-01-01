package info.rando.refuges.enregistrement

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import info.rando.refuges.MainActivity
import info.rando.refuges.R
import info.rando.refuges.util.Geo

/**
 * Service de premier plan : continue d'enregistrer la trace écran éteint.
 * Il ne tourne que pendant un enregistrement lancé par l'utilisateur, avec une notification visible.
 */
class EnregistrementService : Service(), LocationListener {
    private val handler = Handler(Looper.getMainLooper())
    private val maj = object : Runnable {
        override fun run() {
            notifier(); Enregistrement.sauvegarder(this@EnregistrementService)
            handler.postDelayed(this, 15_000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> { Enregistrement.pause(this); notifier(); return START_STICKY }
            ACTION_REPRENDRE -> { Enregistrement.reprendre(this); notifier(); return START_STICKY }
        }
        // redémarrage par le système après un arrêt : on reprend depuis le fichier
        if (!Enregistrement.etat.value.actif && !Enregistrement.restaurer(this)) { stopSelf(); return START_NOT_STICKY }
        creerCanal()
        val n = notification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) startForeground(NOTIF, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        else startForeground(NOTIF, n)
        ecouter()
        handler.removeCallbacks(maj); handler.postDelayed(maj, 15_000)
        return START_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun ecouter() {
        val lm = getSystemService(LOCATION_SERVICE) as LocationManager
        lm.removeUpdates(this)
        runCatching { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000L, 3f, this, Looper.getMainLooper()) }
    }

    override fun onLocationChanged(l: Location) {
        Enregistrement.ajouter(this, l.latitude, l.longitude, if (l.hasAltitude()) l.altitude else null,
            if (l.hasAccuracy()) l.accuracy else 50f, l.time.takeIf { it > 0 } ?: System.currentTimeMillis())
    }

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}

    override fun onDestroy() {
        handler.removeCallbacks(maj)
        (getSystemService(LOCATION_SERVICE) as LocationManager).removeUpdates(this)
        super.onDestroy()
    }

    private fun creerCanal() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CANAL, "Enregistrement de trace", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Affichée pendant l'enregistrement d'une trace GPS"
            setShowBadge(false)
        })
    }

    private fun notifier() {
        if (!Enregistrement.etat.value.actif) return
        getSystemService(NotificationManager::class.java).notify(NOTIF, notification())
    }

    private fun notification(): Notification {
        val e = Enregistrement.etat.value
        val ouvrir = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_ONGLET, "traces").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val action = if (e.pause) ACTION_REPRENDRE else ACTION_PAUSE
        val pi = PendingIntent.getService(this, 1, Intent(this, EnregistrementService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val texte = "${Geo.formatDistance(e.distance)} · ${Enregistrement.formatDuree(e.duree())} · ↑ ${e.dPlus.toInt()} m"
        val b = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CANAL) else @Suppress("DEPRECATION") Notification.Builder(this)
        return b.setSmallIcon(R.drawable.ic_lu_footprints)
            .setContentTitle(if (e.pause) "Enregistrement en pause" else "Enregistrement de la trace")
            .setContentText(texte)
            .setContentIntent(ouvrir)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(Notification.Action.Builder(null, if (e.pause) "Reprendre" else "Pause", pi).build())
            .build()
    }

    companion object {
        private const val CANAL = "enregistrement"
        private const val NOTIF = 42
        private const val ACTION_PAUSE = "info.rando.refuges.ENREG_PAUSE"
        private const val ACTION_REPRENDRE = "info.rando.refuges.ENREG_REPRENDRE"

        fun demarrer(ctx: Context) {
            Enregistrement.demarrer(ctx)
            lancer(ctx)
        }

        fun lancer(ctx: Context) {
            val i = Intent(ctx, EnregistrementService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i) else ctx.startService(i)
        }

        fun pause(ctx: Context) { Enregistrement.pause(ctx); ctx.startService(Intent(ctx, EnregistrementService::class.java).setAction(ACTION_PAUSE)) }
        fun reprendre(ctx: Context) { Enregistrement.reprendre(ctx); ctx.startService(Intent(ctx, EnregistrementService::class.java).setAction(ACTION_REPRENDRE)) }
        fun arreter(ctx: Context) = ctx.stopService(Intent(ctx, EnregistrementService::class.java))
    }
}
