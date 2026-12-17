package app.perfectdnsmanager.service

import androidx.core.content.edit
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import app.perfectdnsmanager.R
import app.perfectdnsmanager.BuildConfig
import app.perfectdnsmanager.data.UpdateChannel
import app.perfectdnsmanager.data.ReleaseLookup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class UpdateManager(private val context: Context) {

    // [context] est souvent une Activity (dialog/Toast). Pour tout ce qui n'est
    // pas de l'UI (prefs, cacheDir, PackageManager, FileProvider, lancement de
    // l'intent d'install) on passe par l'applicationContext afin de ne pas
    // retenir l'Activity dans les callbacks de download asynchrones.
    private val appContext: Context = context.applicationContext

    // Poster sur le main thread depuis un thread de fond, sans dépendre d'une Activity.
    private val mainHandler = Handler(Looper.getMainLooper())

    companion object {
        private val transferActive = java.util.concurrent.atomic.AtomicBoolean(false)
        private const val TAG = "UpdateManager"
        private const val GITHUB_REPO = "PerfectDNSManager/PerfectDNSManager"

        /**
         * Hôtes admis pour le téléchargement de l'APK. L'URL vient du JSON de
         * l'API GitHub : sans ce filtre, une réponse altérée pouvait envoyer le
         * téléchargement n'importe où. La vérification de signature reste la
         * garantie de fond, mais autant échouer avant d'écrire 30 Mo sur disque.
         */
        private val ALLOWED_APK_HOSTS = setOf(
            "github.com", "www.github.com",
            "objects.githubusercontent.com", "release-assets.githubusercontent.com"
        )

        private const val MAX_APK_BYTES = 200L * 1024 * 1024
    }

    /**
     * Client HTTP unique. Remplace Fuel (kittinunf), qui n'était utilisé que
     * dans ce fichier : une seconde pile HTTP complète, non maintenue depuis
     * des années, embarquée dans le chemin le plus sensible de l'app.
     */
    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            // Pas de plafond global : 180 s empêchaient tout téléchargement de
            // l'APK (~15 Mo) sous ~0,7 Mbps. readTimeout coupe déjà un flux figé.
            .callTimeout(0, TimeUnit.SECONDS)
            .followSslRedirects(false)
            // Chaque saut de redirection doit rester sur un hôte autorisé : seul
            // l'hôte initial était vérifié, OkHttp suivait ensuite n'importe où.
            .addNetworkInterceptor { chain ->
                val h = chain.request().url.host.lowercase()
                if (chain.request().url.scheme != "https" || h !in ALLOWED_APK_HOSTS && h != "api.github.com")
                    throw java.io.IOException("Redirection vers un hôte non autorisé")
                chain.proceed(chain.request())
            }
            .build()
    }

    private data class ReleaseInfo(val version: String, val apkUrl: String, val apkSize: Long, val target: UpdateChannel)

    /**
     * Compare deux versions sémantiques avec support des suffixes pré-release (`1.1.0-beta.3`).
     * Une version sans suffixe est supérieure à la même version avec suffixe.
     * Renvoie positif si remote > local, 0 si égales, négatif si remote < local.
     */
    private fun compareVersions(remote: String, local: String): Int {
        val (rBase, rSuffix) = splitVersion(remote)
        val (lBase, lSuffix) = splitVersion(local)
        val baseCmp = compareNumericParts(rBase, lBase)
        if (baseCmp != 0) return baseCmp
        if (rSuffix == null && lSuffix == null) return 0
        if (rSuffix == null) return 1
        if (lSuffix == null) return -1
        return compareNumericParts(rSuffix, lSuffix)
    }

    private fun splitVersion(v: String): Pair<String, String?> {
        val clean = v.removePrefix("v").trim()
        val idx = clean.indexOf('-')
        return if (idx < 0) clean to null else clean.substring(0, idx) to clean.substring(idx + 1)
    }

    private fun compareNumericParts(a: String, b: String): Int {
        val ap = a.split('.', '-').map { it.replace(Regex("[^0-9]"), "").toIntOrNull() ?: 0 }
        val bp = b.split('.', '-').map { it.replace(Regex("[^0-9]"), "").toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(ap.size, bp.size)) {
            val av = ap.getOrElse(i) { 0 }
            val bv = bp.getOrElse(i) { 0 }
            if (av != bv) return av - bv
        }
        return 0
    }

    /**
     * Vérification manuelle (About) : Toast "à jour" ou téléchargement direct.
     */
    fun checkForUpdateGitHub(githubRepo: String, currentVersion: String) {
        fetchRelease(githubRepo) { (release, complete) ->
            if (release == null) {
                showToastOnMainThread(appContext.getString(R.string.variant_unavailable))
                return@fetchRelease
            }
            if (compareVersions(release.version, currentVersion) > 0) {
                // Le téléchargement démarrait immédiatement : plusieurs dizaines
                // de Mo sans confirmation, y compris en données mobiles.
                val sizeStr = if (release.apkSize > 0)
                    String.format(java.util.Locale.getDefault(), "%.1f Mo", release.apkSize / 1_000_000.0) else ""
                runOnMainThread {
                    if (context is Activity && !context.isFinishing && !context.isDestroyed) {
                        AlertDialog.Builder(context)
                            .setTitle(context.getString(R.string.update_dialog_title))
                            .setMessage(context.getString(R.string.update_dialog_message, release.version, sizeStr))
                            .setPositiveButton(context.getString(R.string.update_dialog_install)) { _, _ ->
                                downloadAndInstallUpdate(release.apkUrl, release.apkSize, release.target, release.version)
                            }
                            .setNegativeButton(context.getString(R.string.update_dialog_later), null)
                            .show()
                    } else {
                        showToastOnMainThread(appContext.getString(R.string.update_available, release.version))
                    }
                }
            } else {
                showToastOnMainThread(appContext.getString(if (complete) R.string.app_up_to_date else R.string.update_check_incomplete))
            }
        }
    }

    /**
     * Vérification silencieuse au lancement : AlertDialog si MAJ dispo, ne se déclenche
     * qu'une fois par version détectée.
     */
    fun checkOnLaunch(currentVersion: String) {
        val prefs = appContext.getSharedPreferences("update_prefs", Context.MODE_PRIVATE)
        val dismissedVersion = prefs.getString("dismissed_version", null)

        fetchRelease(GITHUB_REPO) { (release, _) ->
            if (release == null) return@fetchRelease
            if (compareVersions(release.version, currentVersion) <= 0) return@fetchRelease
            if (release.version == dismissedVersion) return@fetchRelease

            val sizeStr = if (release.apkSize > 0) String.format(java.util.Locale.getDefault(), "%.1f Mo", release.apkSize / 1_000_000.0) else ""
            runOnMainThread {
                if (context is Activity && !context.isFinishing && !context.isDestroyed) {
                    AlertDialog.Builder(context)
                        .setTitle(context.getString(R.string.update_dialog_title))
                        .setMessage(context.getString(R.string.update_dialog_message, release.version, sizeStr))
                        .setPositiveButton(context.getString(R.string.update_dialog_install)) { _, _ ->
                            downloadAndInstallUpdate(release.apkUrl, release.apkSize, release.target, release.version)
                        }
                        .setNegativeButton(context.getString(R.string.update_dialog_later)) { _, _ ->
                            prefs.edit { putString("dismissed_version", release.version) }
                        }
                        .setCancelable(false)
                        .show()
                }
            }
        }
    }

    private fun betaEnabled() = UpdateChannel.betaEnabled(appContext.getSharedPreferences("prefs", Context.MODE_PRIVATE))

    private fun fetchRelease(githubRepo: String, callback: (ReleaseLookup<ReleaseInfo>) -> Unit) {
        val includeBeta = betaEnabled()
        CoroutineScope(Dispatchers.IO).launch {
            val result = ReleaseLookup.check(includeBeta, { readRelease(it, githubRepo) }) { a, b ->
                compareVersions(a.version, b.version)
            }
            // Never offer a beta after the user opted out during the network request.
            if (includeBeta == betaEnabled()) callback(result)
            else callback(ReleaseLookup(null, false))
        }
    }

    private fun readRelease(target: UpdateChannel, githubRepo: String): ReleaseInfo? {
        val apiUrl = "https://api.github.com/repos/$githubRepo/releases/${target.path}"
        return try {
            val req = Request.Builder().url(apiUrl).header("Accept", "application/vnd.github.v3+json").build()
            val call = http.newCall(req)
            // Bound metadata requests separately from downloads on slow connections.
            call.timeout().timeout(30, TimeUnit.SECONDS)
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    Log.w(TAG, "Release indisponible ($apiUrl): HTTP ${resp.code}")
                    return null
                }
                val json = JSONObject(app.perfectdnsmanager.util.Http.readText(resp.body))
                val version = target.version(json.getString("tag_name"), json.optString("body", ""),
                    json.getBoolean("prerelease"), json.getBoolean("draft")) ?: return null
                val (url, size) = pickAsset(json.getJSONArray("assets"), target.asset)
                if (size !in 1..MAX_APK_BYTES) return null
                ReleaseInfo(version, url ?: return null, size, target)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Release indisponible ($apiUrl): ${e.javaClass.simpleName}")
            null
        }
    }

    private fun pickAsset(assets: org.json.JSONArray, preferredName: String): Pair<String?, Long> {
        for (i in 0 until assets.length()) {
            val asset = assets.getJSONObject(i)
            if (asset.optString("name", "") == preferredName) {
                return asset.optString("browser_download_url", "").ifEmpty { null } to asset.optLong("size", 0)
            }
        }
        // Never fall back to another edition or an arbitrary first APK.
        return null to 0L
    }

    private fun downloadAndInstallUpdate(apkUrl: String, expectedSize: Long, target: UpdateChannel, version: String) {
        if (target == UpdateChannel.BETA && !betaEnabled()) return
        // A5 : l'URL vient d'un JSON distant — on refuse tout hôte inattendu.
        val host = try { java.net.URL(apkUrl).host?.lowercase() } catch (_: Exception) { null }
        if (expectedSize !in 1..MAX_APK_BYTES || !apkUrl.startsWith("https://") || host == null || host !in ALLOWED_APK_HOSTS) {
            Log.e(TAG, "URL de téléchargement refusée (hôte inattendu)")
            showToastOnMainThread(appContext.getString(R.string.update_download_error))
            return
        }

        runOnMainThread {
            val activity = context as? Activity ?: return@runOnMainThread
            if (activity.isFinishing || activity.isDestroyed) return@runOnMainThread
            if (!transferActive.compareAndSet(false,true)) {
                showToastOnMainThread(appContext.getString(R.string.update_downloading))
                return@runOnMainThread
            }
            val activeCall = java.util.concurrent.atomic.AtomicReference<okhttp3.Call?>()
            val progressUi = UpdateProgressUi(activity) { activeCall.get()?.cancel() }
            try { progressUi.show() } catch (_: Exception) {
                transferActive.set(false)
                showToastOnMainThread(appContext.getString(R.string.update_download_error))
                return@runOnMainThread
            }
            Thread {
                // Création du fichier HORS du main thread et DANS le try : sur cache
                // plein, l'IOException faisait planter l'app au clic sur « Installer ».
                var destination: File? = null
                try {
                    val updatesDir = File(appContext.cacheDir, "updates").apply { mkdirs() }
                    // Purge des APK précédents : les noms uniques s'accumulaient (≈15 Mo
                    // chacun) car la suppression différée ne survit pas au remplacement
                    // du package.
                    updatesDir.listFiles()?.forEach { runCatching { it.delete() } }
                    val dest = File.createTempFile("update-", ".apk", updatesDir)
                    destination = dest
                    val req = Request.Builder().url(apkUrl).build()
                    val call = http.newCall(req)
                    activeCall.set(call)
                    if (progressUi.cancelled.get()) throw java.io.IOException("cancelled")
                    call.execute().use { resp ->
                        if (!resp.isSuccessful) throw java.io.IOException("HTTP ${resp.code}")
                        val body = resp.body
                        var written = 0L
                        val declared = body.contentLength()
                        if (declared >= 0 && declared != expectedSize) throw java.io.IOException("APK size changed")
                        val total = expectedSize
                        progressUi.progress(0,total)
                        body.byteStream().use { input ->
                            dest.outputStream().use { output ->
                                val buf = ByteArray(64 * 1024)
                                while (true) {
                                    if (progressUi.cancelled.get()) throw java.io.IOException("cancelled")
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    written += n
                                    if (written > expectedSize) throw java.io.IOException("APK trop volumineux")
                                    output.write(buf, 0, n)
                                    progressUi.progress(written,total)
                                }
                            }
                        }
                        if (written != expectedSize) throw java.io.IOException("Incomplete APK")
                    }
                    Log.i(TAG, "Download complete")
                    if (progressUi.cancelled.get()) throw java.io.IOException("cancelled")
                    progressUi.stage(R.string.update_verifying)
                    installApk(dest, progressUi, target, version)
                } catch (e: Exception) {
                    Log.e(TAG, "Download error: ${e.javaClass.simpleName}")
                    destination?.delete()
                    finishTransfer(progressUi,if(progressUi.cancelled.get()) null else appContext.getString(R.string.update_download_error))
                }
            }.start()
        }
    }

    private fun finishTransfer(ui: UpdateProgressUi, error: String? = null) {
        runOnMainThread {
            transferActive.set(false)
            if(error == null || ui.cancelled.get()) ui.close() else ui.error(error)
        }
    }

    /** Runs on the download worker. Only the installer hand-off needs the main thread. */
    private fun installApk(apkFile: File, ui: UpdateProgressUi, target: UpdateChannel, version: String) {
        val problem = verifyUpdate(apkFile, target, version)
        if (problem != null) {
            apkFile.delete()
            finishTransfer(ui, appContext.getString(problem.message))
            return
        }
        runOnMainThread {
            if (ui.cancelled.get() || (target == UpdateChannel.BETA && !betaEnabled())) {
                apkFile.delete()
                finishTransfer(ui)
                return@runOnMainThread
            }
            try {
                val uri = FileProvider.getUriForFile(appContext, appContext.packageName + ".provider", apkFile)
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ui.stage(R.string.update_opening_installer)
                appContext.startActivity(intent)
                finishTransfer(ui)
                mainHandler.postDelayed({ runCatching { apkFile.delete() } }, 24 * 60 * 60_000L)
            } catch (_: Exception) {
                apkFile.delete()
                finishTransfer(ui, appContext.getString(R.string.update_install_error))
            }
        }
    }

    internal enum class UpdateProblem(@get:androidx.annotation.StringRes val message: Int) {
        UNREADABLE(R.string.update_invalid_apk),
        CHANNEL(R.string.update_wrong_package),
        VERSION(R.string.update_version_changed),
        OLDER(R.string.update_older_version),
        UNVERIFIED(R.string.update_verification_failed),
        SIGNATURE(R.string.update_signature_mismatch)
    }

    /** Null only once identity, version and signer have all been verified. */
    internal fun verifyUpdate(apkFile: File, target: UpdateChannel, version: String): UpdateProblem? {
        return try {
            val pm = appContext.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            }
            val downloadedInfo = pm.getPackageArchiveInfo(apkFile.absolutePath, flags or PackageManager.GET_META_DATA)
                ?: return UpdateProblem.UNREADABLE
            val metadata = downloadedInfo.applicationInfo?.metaData
            if (!target.accepts(downloadedInfo.packageName, metadata?.getString("app.perfectdnsmanager.EDITION"),
                    metadata?.getString("app.perfectdnsmanager.CHANNEL"), BuildConfig.DEBUG)) return UpdateProblem.CHANNEL
            // The moving beta tag may have changed between confirmation and download.
            val expectedName = if (BuildConfig.DEBUG) "$version-local" else version
            if (downloadedInfo.versionName != expectedName) return UpdateProblem.VERSION
            val installedInfo = pm.getPackageInfo(appContext.packageName, flags)

            @Suppress("DEPRECATION")
            if (downloadedInfo.versionCode < installedInfo.versionCode) return UpdateProblem.OLDER
            val downloadedSigs = signaturesFor(downloadedInfo)
            val installedSigs = signaturesFor(installedInfo)
            if (downloadedSigs.isEmpty() || installedSigs.isEmpty()) {
                return UpdateProblem.UNVERIFIED
            }
            if (app.perfectdnsmanager.util.ApkSignerPolicy.accepts(
                    installedSigs, downloadedSigs, signaturesFor(downloadedInfo, history = true))
            ) null else UpdateProblem.SIGNATURE
        } catch (e: Exception) {
            Log.e(TAG, "APK verification failed: ${e.javaClass.simpleName}")
            UpdateProblem.UNVERIFIED
        }
    }

    private fun signaturesFor(info: android.content.pm.PackageInfo, history: Boolean = false): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.let {
                if (history && !it.hasMultipleSigners()) it.signingCertificateHistory else it.apkContentsSigners
            } ?: emptyArray()
        } else {
            @Suppress("DEPRECATION")
            info.signatures ?: emptyArray()
        }
        val md = MessageDigest.getInstance("SHA-256")
        return sigs.map { sig ->
            md.reset()
            md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    private fun showToastOnMainThread(message: String) {
        runOnMainThread {
            Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
        }
    }

    private fun runOnMainThread(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action()
        } else {
            mainHandler.post(action)
        }
    }
}
