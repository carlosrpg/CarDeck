package com.carlosrpg.cardeck.messages

import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle

/**
 * Another app of the same owner, by the [authority] of its provider. Any app may take that name while the real one is not installed, so
 * the signature is looked at first: what it hears is obeyed, and what it is given is private.
 */
internal class OwnApp(private val context: Context, private val authority: String) {
    /** Null when the real one is not installed. */
    fun packageName(): String? = context.packageManager.run {
        resolveContentProvider(authority, 0)?.packageName
            ?.takeIf { checkSignatures(context.packageName, it) == PackageManager.SIGNATURE_MATCH }
    }

    /** Blocks. Null: nothing was asked. A failure came after the question, so what became of it is not known. */
    fun ask(method: String, arg: String? = null): Result<Bundle?>? {
        if (packageName() == null) return null
        // Not the plain call of the resolver: Android ends the caller with it when the other app dies meanwhile.
        val client = runCatching { context.contentResolver.acquireUnstableContentProviderClient(authority) }.getOrNull() ?: return null
        return client.use { runCatching { it.call(method, arg, null) } }
    }
}
