package info.rando.refuges

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import info.rando.refuges.ui.App
import info.rando.refuges.util.Position
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import java.io.File

class MainActivity : ComponentActivity() {
    companion object { const val EXTRA_ONGLET = "onglet" }

    private val vm: AppViewModel by viewModels()

    private val demandePermission = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { res -> if (res.values.any { it }) suivrePosition() else vm.info("Sans localisation, la recherche « à proximité » est désactivée") }

    private var suiviLance = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Configuration.getInstance().apply {
            load(applicationContext, getSharedPreferences("osmdroid", MODE_PRIVATE))
            userAgentValue = info.rando.refuges.data.Api.USER_AGENT
            osmdroidBasePath = File(filesDir, "osmdroid")
            osmdroidTileCache = File(cacheDir.parentFile, "tuiles").apply { mkdirs() }
            tileFileSystemCacheMaxBytes = 800L * 1024 * 1024
            tileFileSystemCacheTrimBytes = 700L * 1024 * 1024
            expirationExtendedDuration = 30L * 24 * 3600 * 1000 // garder les tuiles longtemps (hors ligne)
        }

        if (aPermission()) suivrePosition()
        else demandePermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                Position.boussole(this@MainActivity).collect { vm.boussole.value = it }
            }
        }
        // Enregistrement interrompu (application fermée par le système) : on le reprend
        val enCours = info.rando.refuges.enregistrement.Enregistrement.restaurer(this)
        val guide = info.rando.refuges.guidage.Guidage.restaurer(this)
        if ((enCours || guide) && aPermission())
            runCatching { info.rando.refuges.enregistrement.EnregistrementService.lancer(this) }
        gererIntent(intent)
        setContent { App(vm) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        gererIntent(intent)
    }

    private fun gererIntent(i: Intent?) {
        if (i?.action == Intent.ACTION_VIEW) i.data?.let { vm.importerGpx(it); i.data = null }
        i?.getStringExtra(EXTRA_ONGLET)?.let { vm.ongletDemande.value = it; i.removeExtra(EXTRA_ONGLET) }
        val id = i?.getIntExtra(TakuWidget.EXTRA_POINT, 0) ?: 0
        if (id != 0) { vm.ouvrirFicheId(id); vm.ficheDemandee.value = id; i?.removeExtra(TakuWidget.EXTRA_POINT) }
    }

    private fun aPermission() = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun suivrePosition() {
        if (suiviLance) return
        suiviLance = true
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                Position.suivre(this@MainActivity).collect {
                    vm.position.value = it
                    TakuWidget.memoriserPosition(this@MainActivity, it.latitude, it.longitude)
                }
            }
        }
    }
}
