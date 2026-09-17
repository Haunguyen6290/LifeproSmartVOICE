package com.lifepro.smartvoice.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

sealed class LocationResult {
    data class Success(val location: Location) : LocationResult()
    data class Failure(val reason: String) : LocationResult()
}

class LocationProvider(private val context: Context) {
    @SuppressLint("MissingPermission")
    suspend fun getCurrentLocation(): LocationResult = suspendCancellableCoroutine { cont ->
        try {
            val client = LocationServices.getFusedLocationProviderClient(context)
            client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null)
                .addOnSuccessListener { loc ->
                    if (loc != null) cont.resume(LocationResult.Success(loc))
                    else cont.resume(LocationResult.Failure("LOCATION_UNAVAILABLE"))
                }
                .addOnFailureListener { e -> cont.resume(LocationResult.Failure(e.message ?: "LOCATION_FAILED")) }
        } catch (e: Exception) {
            cont.resume(LocationResult.Failure(e.message ?: "LOCATION_ERROR"))
        }
    }
}
