/*
 * Persists device-linked profiles and exposes a Firestore-backed list for admin browsing.
 * The snapshot listener has no disposal hook. Profile deletion does not report image cleanup failures.
 */
package com.example.campreservation

import android.util.Log
import androidx.compose.runtime.mutableStateListOf
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import com.google.firebase.storage.storage

/**
 * Reads and writes profiles keyed by device ID and maintains the latest observed profile list.
 *
 * @constructor Creates a profile repository and starts observing the profiles collection.
 * @param imageRepo Repository used to remove a deleted profile's photo record.
 */
class ProfileRepository(private val imageRepo: ImageRepository = ImageRepository()) {

    private val db = Firebase.firestore
    private val profilesRef = db.collection("profiles")
    private val storage = Firebase.storage

    private val _profiles = mutableStateListOf<Profile>()

    // Up-to-date list for admin tracking
    /** Current profile list populated by the snapshot listener. */
    val profiles: List<Profile>
        get() = _profiles

    // Save a new profile
    /**
     * Writes a profile by device ID and logs write failures.
     *
     * @param profile Profile to save.
     */
    fun addProfile(profile: Profile) {
        profilesRef.document(profile.deviceId).set(profile)
            .addOnFailureListener { Log.e(TAG, "addProfile failed", it) }
    }

    // Update personal info

    /**
     * Updates the photo reference on an existing profile.
     *
     * @param deviceId Device ID of the profile to update.
     * @param url New image source, or null to clear the reference.
     * @param onDone Receives the update result.
     */
    fun setProfileImageUrl(deviceId: String, url: String?, onDone: (Result<Unit>) -> Unit = {}){
        profilesRef.document(deviceId).update("profileImageUrl", url)
            .addOnSuccessListener { onDone(Result.success(Unit)) }
            .addOnFailureListener {onDone(Result.failure(it)) }  
    }

    
    /**
     * Creates or replaces a profile document by device ID.
     *
     * @param profile Profile to persist.
     * @param onDone Receives the write result.
     */
    fun updateProfile(profile: Profile, onDone: (Result<Unit>) -> Unit = {}) {
        profilesRef.document(profile.deviceId).set(profile)
            .addOnSuccessListener { onDone(Result.success(Unit)) }
            .addOnFailureListener {
                Log.e(TAG, "updateProfile failed", it)
                onDone(Result.failure(it))
            }
    }

    /**
     * Loads a profile document from Firestore.
     *
     * @param deviceId Device ID to look up.
     * @param callback Receives the profile, null when missing, or a failure.
     */
    fun findProfile(deviceId: String, callback: (Result<Profile?>) -> Unit) {
        profilesRef.document(deviceId).get()
            .addOnSuccessListener { doc -> callback(Result.success(doc.toObject(Profile::class.java))) }
            .addOnFailureListener { callback(Result.failure(it)) }
    }

    /**
     * Queries for the first profile matching a normalized email address.
     *
     * @param email Email entered by the caller. The lookup trims spaces and lowercases it.
     * @param callback Receives the matching profile, null when missing, or a failure.
     */
    fun findProfileByEmail(email: String, callback: (Result<Profile?>) -> Unit) {
        profilesRef.whereEqualTo("email", email.trim().lowercase()).limit(1).get()
            .addOnSuccessListener { snap ->
                callback(Result.success(snap.toObjects(Profile::class.java).firstOrNull()))
            }
            .addOnFailureListener { callback(Result.failure(it)) }
    }

    // Delete profile and its image
    /**
     * Deletes the profile document and then requests deletion of its photo record.
     *
     * @param profile Profile to remove.
     * @param onDone Receives a profile deletion failure or success after the image cleanup callback.
     */
    fun removeProfile(profile: Profile, onDone: (Result<Unit>) -> Unit = {}) {
        profilesRef.document(profile.deviceId).delete()
            .addOnSuccessListener {
                imageRepo.deleteFor(ImageType.PROFILE, profile.deviceId) { onDone(Result.success(Unit)) }
            }
            .addOnFailureListener {
                Log.e(TAG, "removeProfile failed", it)
                onDone(Result.failure(it))
            }
    }

    // Admin Feature: Remove only the image
    /**
     * Clears the profile's photo reference.
     *
     * @param deviceId Device ID of the profile to update.
     */
    fun removeProfileImage(deviceId: String) {
        profilesRef.document(deviceId).update("profileImageUrl", null)
    }

    // All profiles (admin browse)
    /**
     * Exposes the current list from the profile snapshot listener.
     *
     * @return Profiles currently held by the repository.
     */
    @JvmName("fetchProfiles")
    fun getProfiles(): List<Profile> = _profiles

    // Look up one profile by device ID from the list
    /**
     * Looks up a profile in the current observed list.
     *
     * @param deviceId Device ID to look up.
     * @return The matching profile, or null when it is absent from the list.
     */
    fun getProfile(deviceId: String): Profile? {
        return _profiles.find { it.deviceId == deviceId }
    }

    /**
     * Loads a profile or writes a default profile for the device when none exists.
     *
     * @param deviceId Device ID to look up or initialize.
     * @param callback Receives the existing or newly saved profile, or a failure.
     */
    fun getOrCreateProfile(deviceId: String, callback: (Result<Profile>) -> Unit) {
        val docRef = profilesRef.document(deviceId)
        docRef.get()
            .addOnSuccessListener { doc ->
                val existing = doc.toObject(Profile::class.java)
                if (existing != null) {
                    callback(Result.success(existing))
                } else {
                    val newProfile = Profile(deviceId = deviceId) // adjust to your constructor
                    docRef.set(newProfile)
                        .addOnSuccessListener { callback(Result.success(newProfile)) }
                        .addOnFailureListener { callback(Result.failure(it)) }
                }
            }
            .addOnFailureListener { callback(Result.failure(it)) }
    }

    init {
        profilesRef.addSnapshotListener { snapshot, error ->
            if (error != null) {
                Log.e(TAG, "Snapshot listener failed", error)
                return@addSnapshotListener
            }
            _profiles.clear()
            snapshot?.documents?.forEach { doc ->
                doc.toObject(Profile::class.java)?.let { _profiles.add(it) }
            }
        }
    }

    /** Logging tag for profile persistence failures. */
    companion object {
        private const val TAG = "ProfileRepository"
    }
}
