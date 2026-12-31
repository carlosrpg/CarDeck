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
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.annotation.StringRes
import androidx.core.content.edit
import com.carlosrpg.cardeck.BuildConfig
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.car.CarState
import com.carlosrpg.cardeck.shell.DeckService
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Why an install did not go on; the offer stays. */
enum class UpdateProblem(@param:StringRes val text: Int) {
    MOVING(R.string.update_moving), NETWORK(R.string.update_network), DAMAGED(R.string.update_damaged),
    FOREIGN(R.string.update_foreign), SPACE(R.string.update_space), SOURCE(R.string.update_source), REFUSED(R.string.update_refused),
}

sealed interface UpdateState {
    /** Nothing newer is known. */
    data object None : UpdateState

    /** [ready]: its file is here and was checked. */
    data class Offer(val update: Update, val problem: UpdateProblem? = null, val ready: Boolean = false) : UpdateState

    /** After a tap. [percent] null: nothing is being downloaded yet, or no more. */
    data class Loading(val update: Update, val percent: Int? = null) : UpdateState

    /** Handed to Android, which asks the user; without an answer the offer can be tapped again. */
    data class Asking(val update: Update) : UpdateState
}

/** What a look that the user asked for has found. */
enum class Look(@param:StringRes val text: Int) {
    LOOKING(R.string.update_looking), LATEST(R.string.update_latest), FOUND(R.string.update_found), NO_ANSWER(R.string.update_no_answer),
}

/**
 * Looks for a newer version of the deck on its own site, about once a day and only while the deck is open. With [auto] it is also
 * downloaded, without a word, and offered on the deck when it is ready; without, only the settings offer it. Nothing is installed without
 * a tap, and only at a proven stop ([drive]). What fails by itself says nothing.
 */
class Updater(
    private val context: Context, private val scope: CoroutineScope, private val drive: Flow<CarState>,
    private val auto: () -> Boolean,
) {
    private val prefs by lazy { context.getSharedPreferences("update", Context.MODE_PRIVATE) }
    private val _state = MutableStateFlow<UpdateState>(UpdateState.None)
    val state: StateFlow<UpdateState> = _state.asStateFlow()
    private var checking: Job? = null
    private var installing: Job? = null

    /** Held while the files are written or cleared away: a tap waits for a download that is under way instead of beginning another. */
    private val filing = Mutex()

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

    private suspend fun look() {
        val due = isDue(System.currentTimeMillis(), prefs.getLong(KEY_ANSWERED, 0), prefs.getLong(KEY_TRIED, 0))
        // Or what the last look found, also after a restart.
        take((if (due && online()) ask() else null) ?: prefs.getString(KEY_BODY, null)?.let(::parseUpdate))
    }

    /** From a tap. */
    suspend fun search(): Look {
        val found = withContext(Dispatchers.IO) { ask() } ?: return Look.NO_ANSWER
        if (!isNewer(found.version, BuildConfig.VERSION_NAME)) return Look.LATEST
        // At once: the download may take minutes.
        _state.update { if (it == UpdateState.None) it.with(found, ready = false) else it }
        scope.launch(Dispatchers.IO) { take(found) }
        return Look.FOUND
    }

    /** Offers [update] when it is newer, with its file as soon as that is here. */
    private suspend fun take(update: Update?) = filing.withLock {
        val now = _state.value
        val busy = now is UpdateState.Loading || now is UpdateState.Asking
        val known = now is UpdateState.Offer && now.ready && now.update == update && file(now.update).exists()
        if (update != null && !busy && !known && isNewer(update.version, BuildConfig.VERSION_NAME)) {
            val may = auto() && mayFetch(update, attempt(), System.currentTimeMillis()) && online()
            val ready = isHere(update) || may && fetchAlone(update)
            _state.update { it.with(update, ready) }
        }
        clean()
    }

    private fun attempt() = prefs.getString(KEY_FETCHED, null)?.let {
        Attempt(it, prefs.getLong(KEY_FETCHED_AT, 0), prefs.getLong(KEY_FETCHED_WAIT, 0))
    }

    /** Without a tap. Noted before it begins: the car may cut the power in the middle. */
    private fun fetchAlone(update: Update): Boolean {
        prefs.edit {
            putString(KEY_FETCHED, update.version)
            putLong(KEY_FETCHED_AT, System.currentTimeMillis())
            putLong(KEY_FETCHED_WAIT, HOUR_MS)
        }
        val problem = fetch(update) ?: return true
        Log.w(TAG, "download: $problem")
        // The same file would be as wrong an hour later.
        if (problem != UpdateProblem.NETWORK) prefs.edit { putLong(KEY_FETCHED_WAIT, DAY_MS) }
        return false
    }

    /** The files of versions that were installed, or given up for a newer one. */
    private fun clean() {
        val kept = when (val now = _state.value) {
            UpdateState.None -> null
            is UpdateState.Offer -> now.update
            is UpdateState.Loading -> now.update
            is UpdateState.Asking -> now.update
        }?.let(::file)
        context.cacheDir.listFiles { f -> f.name.startsWith("update") && f.name.endsWith(".apk") && f != kept }?.forEach { it.delete() }
    }

    /**
     * Until it is cancelled: while the deck can be seen. Calls [show] with a version that is ready, at a proven stop; it says whether the
     * offer is on the deck now, which it must not be over anything else.
     */
    suspend fun offerOnDeck(show: (version: String) -> Boolean) {
        while (true) {
            delay(OFFER_MS)
            val day = LocalDate.now().toEpochDay()
            val start = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
            val last = prefs.getString(KEY_OFFERED, null)?.let {
                Offered(it, prefs.getLong(KEY_OFFERED_DAY, 0), prefs.getInt(KEY_OFFERED_START, 0))
            }
            val update = toOffer(_state.value, auto(), last, day, start) ?: continue
            if (!mayInstall() || !isStopped(drive) || !show(update.version)) continue
            prefs.edit {
                putString(KEY_OFFERED, update.version)
                putLong(KEY_OFFERED_DAY, day)
                putInt(KEY_OFFERED_START, start)
            }
        }
    }

    /** This version came over an older one, and the driver has not been told ([told]). */
    fun isFresh(): Boolean {
        val own = context.packageManager.getPackageInfo(context.packageName, 0)
        return own.firstInstallTime != own.lastUpdateTime && prefs.getString(KEY_TOLD, null) != BuildConfig.VERSION_NAME
    }

    fun told() = prefs.edit { putString(KEY_TOLD, BuildConfig.VERSION_NAME) }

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

    /** From a tap. [refused] is told why it did not get as far as Android's question. */
    fun install(refused: (UpdateProblem) -> Unit = {}) {
        val offered = when (val now = _state.value) {
            is UpdateState.Offer -> now.update
            is UpdateState.Asking -> now.update
            else -> return
        }
        if (installing?.isActive == true) return
        installing = scope.launch {
            var update = offered
            _state.value = UpdateState.Loading(update)
            val problem = when {
                !isStopped(drive) -> UpdateProblem.MOVING
                // Straight to Android's question.
                withContext(Dispatchers.IO) { isHere(offered) } -> withContext(Dispatchers.IO) { hand(offered) }
                else -> {
                    // The site keeps only the newest file: an offer of yesterday may be gone.
                    update = toInstall(offered, withContext(Dispatchers.IO) { ask() })
                    _state.value = UpdateState.Loading(update)
                    withContext(Dispatchers.IO) { filing.withLock { fetch(update) } }
                        // It may have taken minutes. What was downloaded is kept for the next tap.
                        ?: if (isStopped(drive)) withContext(Dispatchers.IO) { hand(update) } else UpdateProblem.MOVING
                }
            }
            // Android may have answered already.
            if (problem != null) {
                // One that is not right has been deleted.
                _state.value = UpdateState.Offer(update, problem, ready = withContext(Dispatchers.IO) { isHere(update) })
                refused(problem)
            }
        }
    }

    /** Named by the number alone: what else a version may carry comes over the network. */
    private fun file(update: Update) = File(context.cacheDir, "update-${code(update.version)}.apk")

    /** The whole, right file is here. */
    private fun isHere(update: Update) = try {
        file(update).let { update.matches(it) && isOurs(it, update) }
    } catch (e: IOException) {
        false.also { Log.w(TAG, "file: $e") }
    } catch (e: RuntimeException) {
        false.also { Log.w(TAG, "file: $e") }
    }

    /** Null when the whole, right file is there. */
    private fun fetch(update: Update): UpdateProblem? = try {
        val file = file(update)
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
                    val percent = (done * 100 / update.size).toInt().coerceAtMost(100)
                    // Only for one who has tapped: what begins by itself is not shown.
                    _state.update { if (it is UpdateState.Loading && it.update == update) it.copy(percent = percent) else it }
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

    /** Not allowed yet: Android's question leads to a page of its settings where the user can allow it, but this car may have none. */
    private fun mayInstall() = context.packageManager.let {
        it.canRequestPackageInstalls() || Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).resolveActivity(it) != null
    }

    /** Gives the file to Android, which shows its own question ([UpdateReceiver]). */
    private fun hand(update: Update): UpdateProblem? {
        if (!mayInstall()) return UpdateProblem.SOURCE
        // Android makes a copy of its own.
        if (context.cacheDir.usableSpace < update.size) return UpdateProblem.SPACE
        val installer = context.packageManager.packageInstaller
        return try {
            // One that was never answered.
            installer.mySessions.forEach { installer.abandonSession(it.sessionId) }
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setAppPackageName(context.packageName)
            val id = installer.createSession(params)
            session = id
            installer.openSession(id).use { session ->
                session.openWrite("base.apk", 0, update.size).use { out ->
                    file(update).inputStream().use { it.copyTo(out) }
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
        // An answer about an earlier one leaves the question that is open now.
        if (id != session) return
        DeckService.question.answered()
        val update = (_state.value as? UpdateState.Asking)?.update ?: return
        // The user said no: that is no problem to report.
        _state.value = UpdateState.Offer(
            update, UpdateProblem.REFUSED.takeIf { status != PackageInstaller.STATUS_FAILURE_ABORTED }, ready = file(update).exists(),
        )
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
        const val KEY_FETCHED = "fetched"
        const val KEY_FETCHED_AT = "fetchedAt"
        const val KEY_FETCHED_WAIT = "fetchedWait"
        const val KEY_OFFERED = "offered"
        const val KEY_OFFERED_DAY = "offeredDay"
        const val KEY_OFFERED_START = "offeredStart"
        const val KEY_TOLD = "told"
        const val LOOK_MS = 5 * 60_000L
        const val OFFER_MS = 10_000L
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
                if (question == null) return
                // Before it comes: the deck has to be out of its way.
                val asker = question.`package` ?: question.resolveActivity(context.packageManager)?.packageName.orEmpty()
                DeckService.question.asked(asker, SystemClock.elapsedRealtime())
                context.startActivity(question.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (e: RuntimeException) {
                Log.w("DeckUpdate", "question: $e")
                DeckService.question.answered()
            }
        }
        onAnswer?.invoke(intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, 0), status) ?: DeckService.question.answered()
    }

    internal companion object {
        /** The session and its status, for the install under way; null in a process that began after it. */
        var onAnswer: ((Int, Int) -> Unit)? = null
    }
}
