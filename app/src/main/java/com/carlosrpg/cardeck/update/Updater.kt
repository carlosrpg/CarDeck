package com.carlosrpg.cardeck.update

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings
import android.util.Log
import androidx.annotation.StringRes
import androidx.core.content.edit
import com.carlosrpg.cardeck.BuildConfig
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.car.CarState
import com.carlosrpg.cardeck.car.isMoving
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Why an install did not go on; the offer stays. */
enum class UpdateProblem(@param:StringRes val text: Int) {
    MOVING(R.string.update_moving), NETWORK(R.string.update_network), DAMAGED(R.string.update_damaged),
    FOREIGN(R.string.update_foreign), SPACE(R.string.update_space), SOURCE(R.string.update_source), REFUSED(R.string.update_refused),
}

sealed interface UpdateState {
    /** Nothing newer is known. */
    data object None : UpdateState
    data class Offer(val update: Update, val problem: UpdateProblem? = null) : UpdateState
    data class Loading(val update: Update, val percent: Int) : UpdateState

    /** Handed to Android, which asks the user; without an answer the offer can be tapped again. */
    data class Asking(val update: Update) : UpdateState
}

/**
 * Looks for a newer version of the deck on its own site, about once a day and only while the deck is open, and offers it. Nothing is
 * downloaded or installed without a tap, and only at a proven stop ([drive]). A check that fails says nothing.
 */
class Updater(private val context: Context, private val scope: CoroutineScope, private val drive: Flow<CarState>) {
    private val prefs by lazy { context.getSharedPreferences("update", Context.MODE_PRIVATE) }
    private val _state = MutableStateFlow<UpdateState>(UpdateState.None)
    val state: StateFlow<UpdateState> = _state.asStateFlow()
    private var checking: Job? = null
    private var installing: Job? = null

    /** Of the install that Android was asked for last: the answer to an older one says nothing about it. */
    @Volatile private var session = 0

    /** Until it is cancelled: while the deck can be seen. The look itself goes on in [scope], so that cancelling never waits for it. */
    suspend fun watch() {
        // The simulated build has another key: no published version installs over it.
        if (BuildConfig.USE_MOCK) return
        while (true) {
            if (checking?.isActive != true) checking = scope.launch(Dispatchers.IO) { look() }
            delay(LOOK_MS)
        }
    }

    private fun look() {
        // What the last look found, also after a restart.
        prefs.getString(KEY_BODY, null)?.let(::parseUpdate)?.let(::offer)
        // The one installed last, or given up for a newer one.
        if (_state.value == UpdateState.None) apk().delete()
        if (isDue(System.currentTimeMillis(), prefs.getLong(KEY_ANSWERED, 0), prefs.getLong(KEY_TRIED, 0)) && online()) ask()?.let(::offer)
    }

    /** What is published now; null when it could not be read. */
    private fun ask(): Update? {
        val now = System.currentTimeMillis()
        prefs.edit { putLong(KEY_TRIED, now) }
        val body = try {
            // A new address each time: the site's cache keeps an answer for some minutes.
            connect("$SITE/version.json?t=$now") { it.inputStream.bufferedReader().readText() }
        } catch (e: IOException) {
            Log.w(TAG, "no version: $e")
            return null
        }
        val update = parseUpdate(body) ?: return null
        prefs.edit {
            putString(KEY_BODY, body)
            putLong(KEY_ANSWERED, now)
        }
        return update
    }

    private fun offer(update: Update) {
        if (!isNewer(update.version, BuildConfig.VERSION_NAME)) return
        // Never over a download or a question under way, nor over what was said about this version.
        val now = _state.value
        if (now == UpdateState.None || now is UpdateState.Offer && now.update != update) {
            _state.compareAndSet(now, UpdateState.Offer(update))
        }
    }

    /** From a tap. */
    fun install() {
        val offered = when (val now = _state.value) {
            is UpdateState.Offer -> now.update
            is UpdateState.Asking -> now.update
            else -> return
        }
        if (installing?.isActive == true) return
        installing = scope.launch {
            var update = offered
            _state.value = UpdateState.Loading(update, 0)
            val problem = if (!stopped()) UpdateProblem.MOVING else {
                // The site keeps only the newest file: an offer of yesterday may be gone.
                update = toInstall(offered, withContext(Dispatchers.IO) { ask() })
                withContext(Dispatchers.IO) { fetch(update) }
                    // It may have taken minutes. What was downloaded is kept for the next tap.
                    ?: if (stopped()) withContext(Dispatchers.IO) { hand(update) } else UpdateProblem.MOVING
            }
            // Android may have answered already.
            if (problem != null) _state.value = UpdateState.Offer(update, problem)
        }
    }

    /** Long enough for a reading of its own: the first one may be old. */
    private suspend fun stopped(): Boolean {
        var last = CarState()
        withTimeoutOrNull(READ_MS) { drive.collect { last = it } }
        return !isMoving(last)
    }

    private fun apk() = File(context.cacheDir, "update.apk")

    /** Null when the whole, right file is there. */
    private fun fetch(update: Update): UpdateProblem? = try {
        val file = apk()
        val there = update.matches(file)
        if (!there) file.delete()
        // Android makes a copy of its own.
        if (context.cacheDir.usableSpace < update.size * (if (there) 1 else 2)) UpdateProblem.SPACE else {
            if (!there) download(update, file)
            when {
                !update.matches(file) -> UpdateProblem.DAMAGED
                !isOurs(file, update) -> UpdateProblem.FOREIGN
                else -> null
            }.also { if (it != null) file.delete() }
        }
    } catch (e: IOException) {
        Log.w(TAG, "download: $e")
        UpdateProblem.NETWORK
    } catch (e: RuntimeException) {
        // Whatever Android throws at a file that is no app: the offer must come back, not stay at "loading".
        Log.w(TAG, "download: $e")
        UpdateProblem.DAMAGED
    }

    private fun download(update: Update, file: File) = connect("$SITE/CarDeck.apk?v=${update.version}") { connection ->
        connection.inputStream.use { input ->
            file.outputStream().use { out ->
                val buffer = ByteArray(BUFFER)
                var done = 0L
                // Not one buffer more than was announced.
                while (done <= update.size) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    done += read
                    _state.value = UpdateState.Loading(update, (done * 100 / update.size).toInt().coerceAtMost(100))
                }
            }
        }
    }

    /** Android refuses another key as well, but only after its question, and without saying why. */
    @Suppress("DEPRECATION") // For a file, some versions fill the signers in only when both flags are there.
    @SuppressLint("PackageManagerGetSignatures")
    private fun isOurs(file: File, update: Update): Boolean {
        val flags = PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
        val manager = context.packageManager
        val new = manager.getPackageArchiveInfo(file.path, flags) ?: return false
        val own = manager.getPackageInfo(context.packageName, flags)
        fun signers(of: PackageInfo) = of.signingInfo?.apkContentsSigners.orEmpty().toSet()
        return new.packageName == context.packageName && new.longVersionCode == code(update.version) &&
            signers(new).isNotEmpty() && signers(new) == signers(own)
    }

    /** Gives the file to Android, which shows its own question ([UpdateReceiver]). */
    private fun hand(update: Update): UpdateProblem? {
        val manager = context.packageManager
        // Not allowed yet: Android's question leads to a page of its settings where the user can allow it, but this car may have none.
        if (!manager.canRequestPackageInstalls() && Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).resolveActivity(manager) == null) {
            return UpdateProblem.SOURCE
        }
        val installer = manager.packageInstaller
        return try {
            // One that was never answered.
            installer.mySessions.forEach { installer.abandonSession(it.sessionId) }
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setAppPackageName(context.packageName)
            val id = installer.createSession(params)
            session = id
            installer.openSession(id).use { session ->
                session.openWrite("base.apk", 0, update.size).use { out ->
                    apk().inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                _state.value = UpdateState.Asking(update)
                UpdateReceiver.onAnswer = ::answered
                // Android adds its answer to this intent, so it must not be immutable: on Android 11 that is the default.
                val answer = Intent(context, UpdateReceiver::class.java)
                session.commit(PendingIntent.getBroadcast(context, id, answer, PendingIntent.FLAG_UPDATE_CURRENT).intentSender)
            }
            null
        } catch (e: IOException) {
            UpdateProblem.REFUSED.also { Log.w(TAG, "session: $e") }
        } catch (e: RuntimeException) {
            // The car may not let an app do this at all.
            UpdateProblem.REFUSED.also { Log.w(TAG, "session: $e") }
        }
    }

    /** Android's last word, when it is not a new process of the new version. */
    private fun answered(id: Int, status: Int) {
        if (id != session) return
        val update = (_state.value as? UpdateState.Asking)?.update ?: return
        // The user said no: that is no problem to report.
        _state.value = UpdateState.Offer(update, UpdateProblem.REFUSED.takeIf { status != PackageInstaller.STATUS_FAILURE_ABORTED })
    }

    private fun online(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        return manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    }

    private fun <T> connect(url: String, use: (HttpURLConnection) -> T): T {
        val connection = URL(url).openConnection() as HttpURLConnection
        // The usual one names the device and its system.
        connection.setRequestProperty("User-Agent", "CarDeck")
        connection.connectTimeout = CONNECT_MS
        connection.readTimeout = ANSWER_MS
        return try {
            use(connection)
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val TAG = "DeckUpdate"
        const val SITE = "https://carlosrpg.github.io/CarDeck/latest"
        const val KEY_BODY = "body"
        const val KEY_ANSWERED = "answered"
        const val KEY_TRIED = "tried"
        const val LOOK_MS = 5 * 60_000L
        /** A little over one round of the car's readings. */
        const val READ_MS = 3_000L
        const val CONNECT_MS = 10_000
        const val ANSWER_MS = 30_000
    }
}

/** What Android says about the install, first of all that the user has to agree. Not exported: only our own PendingIntent reaches it. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION") // The other form is of a later Android.
            val question = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            try {
                context.startActivity(question?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) ?: return)
                return
            } catch (e: RuntimeException) {
                Log.w("DeckUpdate", "question: $e")
            }
        }
        onAnswer?.invoke(intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, 0), status)
    }

    internal companion object {
        /** The session and its status, for the install under way; null in a process that began after it. */
        var onAnswer: ((Int, Int) -> Unit)? = null
    }
}
