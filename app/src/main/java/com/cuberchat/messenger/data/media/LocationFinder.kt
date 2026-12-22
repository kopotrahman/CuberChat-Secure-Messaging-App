package com.cuberchat.messenger.data.media

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.cuberchat.messenger.domain.model.DomainError
import com.cuberchat.messenger.domain.model.GeoPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** One-off position, read only when the user shares it. Nothing runs in the background. */
class LocationFinder @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val manager = context.getSystemService(LocationManager::class.java)

    /**
     * A location permission must already be granted.
     * @throws DomainError.LocationUnavailable if location is off or no position arrives in time.
     */
    suspend fun current(): GeoPoint {
        for (provider in providers()) {
            val location = withTimeoutOrNull(TIMEOUT_MS) { request(provider) } ?: continue
            return GeoPoint(location.latitude, location.longitude)
        }
        throw DomainError.LocationUnavailable()
    }

    private fun providers(): List<String> = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
        val precise = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
        if (precise == PackageManager.PERMISSION_GRANTED) add(LocationManager.GPS_PROVIDER)
        add(LocationManager.NETWORK_PROVIDER)
    }.filter { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }

    @SuppressLint("MissingPermission") // Checked by the caller right before.
    private suspend fun request(provider: String): Location? = suspendCancellableCoroutine { continuation ->
        val signal = CancellationSignal()
        continuation.invokeOnCancellation { signal.cancel() }
        LocationManagerCompat.getCurrentLocation(manager, provider, signal, ContextCompat.getMainExecutor(context)) { location ->
            if (continuation.isActive) continuation.resume(location)
        }
    }

    private companion object {
        const val TIMEOUT_MS = 15_000L
    }
}
