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
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import info.rando.refuges.MainActivity
import info.rando.refuges.R
import info.rando.refuges.guidage.Evenement
import info.rando.refuges.guidage.Guidage
import info.rando.refuges.util.Geo

/**
 * Service de premier plan : enregistre la trace et/ou guide le long d'une trace, écran éteint.
 * Il ne tourne que pendant un enregistrement ou un guidage lancé par l'utilisateur, avec une notification visible.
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
            ACTION_MAJ -> {
                if (!Enregistrement.etat.value.actif && !Guidage.etat.value.actif) { arreterTout(); return START_NOT_STICKY }
                notifier(); return START_STICKY
            }
            ACTION_FIN_GUIDAGE -> {
                Guidage.arreter(this); annulerAlerte()
                if (!Enregistrement.etat.value.actif) { arreterTout(); return START_NOT_STICKY }
                notifier(); return START_STICKY
            }
        }
        // redémarrage par le système après un arrêt : on reprend depuis les fichiers
        val enreg = Enregistrement.etat.value.actif || Enregistrement.restaurer(this)
        val guide = Guidage.restaurer(this)
        if (!enreg && !guide) { stopSelf(); return START_NOT_STICKY }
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
        val precision = if (l.hasAccuracy()) l.accuracy else 50f
        if (Enregistrement.etat.value.actif) Enregistrement.ajouter(this, l.latitude, l.longitude, if (l.hasAltitude()) l.altitude else null,
            precision, l.time.takeIf { it > 0 } ?: System.currentTimeMillis())
        if (Guidage.etat.value.actif && precision <= 80f) {
            val ev = Guidage.position(l.latitude, l.longitude, precision)
            ev.forEach(::signaler)
            val maintenant = System.currentTimeMillis()
            if (ev.isNotEmpty() || maintenant - derniereNotif > 10_000) { derniereNotif = maintenant; notifier() }
        }
    }

    private var derniereNotif = 0L

    /** Vibration (et son pour une sortie de trace) selon l'événement. */
    private fun signaler(e: Evenement) {
        val g = Guidage.etat.value
        if (!g.alertes && e != Evenement.ARRIVEE) { if (e == Evenement.RETOUR) annulerAlerte(); return }
        when (e) {
            Evenement.SORTIE -> {
                vibrer(longArrayOf(0, 400, 200, 400, 200, 700))
                val s = g.suivi
                alerte("Vous quittez le tracé", s?.let { "À ${Geo.formatDistance(it.ecart)} du chemin · le rejoindre vers ${Geo.direction(it.capRetour ?: 0.0)}" } ?: "")
            }
            Evenement.RETOUR -> { vibrer(longArrayOf(0, 120)); annulerAlerte() }
            Evenement.APPROCHE_ETAPE -> {
                vibrer(longArrayOf(0, 150, 120, 150))
                g.suivi?.prochaine?.let { alerte("Étape en vue : ${it.nom}", "Dans ${Geo.formatDistance(g.suivi.versProchaine ?: 0.0)}", son = false) }
            }
            Evenement.ARRIVEE -> { vibrer(longArrayOf(0, 200, 150, 200, 150, 200)); alerte("Arrivée : ${g.nom}", "Vous êtes au bout de la trace. Bravo !", son = false) }
        }
    }

    private fun vibrer(motif: LongArray) {
        val v = if (Build.VERSION.SDK_INT >= 31) getSystemService(VibratorManager::class.java).defaultVibrator
            else @Suppress("DEPRECATION") getSystemService(VIBRATOR_SERVICE) as Vibrator
        if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createWaveform(motif, -1)) else @Suppress("DEPRECATION") v.vibrate(motif, -1)
    }

    private fun alerte(titre: String, texte: String, son: Boolean = true) {
        val b = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, if (son) CANAL_ALERTE else CANAL_INFO)
            else @Suppress("DEPRECATION") Notification.Builder(this).setPriority(Notification.PRIORITY_HIGH)
        val n = b.setSmallIcon(R.drawable.ic_lu_triangle_alert).setContentTitle(titre).setContentText(texte)
            .setContentIntent(ouvrirApp()).setAutoCancel(true).build()
        getSystemService(NotificationManager::class.java).notify(NOTIF_ALERTE, n)
    }

    private fun annulerAlerte() = getSystemService(NotificationManager::class.java).cancel(NOTIF_ALERTE)

    private fun arreterTout() {
        handler.removeCallbacks(maj)
        (getSystemService(LOCATION_SERVICE) as LocationManager).removeUpdates(this)
        annulerAlerte()
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE) else @Suppress("DEPRECATION") stopForeground(true)
        stopSelf()
    }

    private fun ouvrirApp() = PendingIntent.getActivity(this, 0,
        Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_ONGLET, "traces").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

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
        nm.createNotificationChannel(NotificationChannel(CANAL, "Enregistrement et guidage", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Affichée pendant l'enregistrement d'une trace ou le guidage"
            setShowBadge(false)
        })
        nm.createNotificationChannel(NotificationChannel(CANAL_ALERTE, "Sortie du tracé", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Alerte quand vous quittez la trace suivie"
            enableVibration(true); vibrationPattern = longArrayOf(0, 400, 200, 400)
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT).build())
        })
        nm.createNotificationChannel(NotificationChannel(CANAL_INFO, "Étapes du guidage", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Étape en vue, arrivée"
            setSound(null, null)
        })
    }

    private fun notifier() {
        if (!Enregistrement.etat.value.actif && !Guidage.etat.value.actif) return
        getSystemService(NotificationManager::class.java).notify(NOTIF, notification())
    }

    private fun notification(): Notification {
        val e = Enregistrement.etat.value
        val g = Guidage.etat.value
        val b = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CANAL) else @Suppress("DEPRECATION") Notification.Builder(this)
        b.setContentIntent(ouvrirApp()).setOngoing(true).setOnlyAlertOnce(true)
        val texteEnreg = "${Geo.formatDistance(e.distance)} · ${Enregistrement.formatDuree(e.duree())} · ↑ ${e.dPlus.toInt()} m"
        if (g.actif) {
            val s = g.suivi
            b.setSmallIcon(R.drawable.ic_lu_navigation_2).setContentTitle(when {
                s == null -> "Guidage : ${g.nom}"
                s.arrive -> "Arrivé : ${g.nom}"
                s.horsTrace -> "Hors du tracé : ${Geo.formatDistance(s.ecart)}"
                s.prochaine != null && s.prochaine.index != g.pts.size - 1 -> "${s.prochaine.nom} dans ${Geo.formatDistance(s.versProchaine ?: 0.0)}"
                else -> "Arrivée dans ${Geo.formatDistance(s.restant)}"
            })
            val lignes = buildList {
                if (s == null) add("En attente du GPS…")
                else if (!s.arrive) add("Reste ${Geo.formatDistance(s.restant)} · ↑ ${s.dPlusRestant.toInt()} m · ≈ ${Geo.formatHeures(s.heuresRestantes)}")
                if (s?.horsTrace == true) add("Rejoindre le tracé vers ${Geo.direction(s.capRetour ?: 0.0)}")
                if (e.actif) add("Enregistrement : $texteEnreg")
            }
            b.setContentText(lignes.firstOrNull() ?: "").setStyle(Notification.BigTextStyle().bigText(lignes.joinToString("\n")))
            val fin = PendingIntent.getService(this, 2, Intent(this, EnregistrementService::class.java).setAction(ACTION_FIN_GUIDAGE),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            b.addAction(Notification.Action.Builder(null, "Arrêter le guidage", fin).build())
        } else {
            b.setSmallIcon(R.drawable.ic_lu_footprints)
                .setContentTitle(if (e.pause) "Enregistrement en pause" else "Enregistrement de la trace")
                .setContentText(texteEnreg)
        }
        if (e.actif) {
            val action = if (e.pause) ACTION_REPRENDRE else ACTION_PAUSE
            val pi = PendingIntent.getService(this, 1, Intent(this, EnregistrementService::class.java).setAction(action),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            b.addAction(Notification.Action.Builder(null, if (e.pause) "Reprendre" else "Pause", pi).build())
        }
        return b.build()
    }

    companion object {
        private const val CANAL = "enregistrement"
        private const val CANAL_ALERTE = "guidage_alerte"
        private const val CANAL_INFO = "guidage_info"
        private const val NOTIF = 42
        private const val NOTIF_ALERTE = 43
        private const val ACTION_MAJ = "info.rando.refuges.SERVICE_MAJ"
        private const val ACTION_FIN_GUIDAGE = "info.rando.refuges.FIN_GUIDAGE"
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
        /** À appeler après la fin d'un enregistrement ou d'un guidage : arrête le service s'il ne sert plus. */
        fun actualiser(ctx: Context) {
            if (!Enregistrement.etat.value.actif && !Guidage.etat.value.actif) ctx.stopService(Intent(ctx, EnregistrementService::class.java))
            else runCatching { ctx.startService(Intent(ctx, EnregistrementService::class.java).setAction(ACTION_MAJ)) }
        }
    }
}
