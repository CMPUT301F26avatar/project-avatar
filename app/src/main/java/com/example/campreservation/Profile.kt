/*
 * Defines the device-linked profile used by entrants, owners, and administrators.
 */
package com.example.campreservation

/**
 * Stores contact details, role, photo reference, and notification preferences for a device.
 * Profile changes are persisted by [ProfileRepository].
 *
 * @constructor Creates a mutable profile with entrant access and notifications enabled by default.
 * @param deviceId Android device ID used to look up the profile.
 * @param name Display name.
 * @param email Contact email address.
 * @param phoneNumber Optional contact phone number.
 * @param profileImageUrl Reference to the current profile photo, if present.
 * @param notificationsEnabled Whether the user accepts app notifications.
 * @param role Stored name of the user's [UserRole].
 */
class Profile (
    var deviceId: String = "",
    var name: String = "",
    var email: String = "",
    var phoneNumber: String = "",
    var profileImageUrl: String? = null,
    var notificationsEnabled: Boolean = true,
    var role: String = UserRole.ENTRANT.name
){

    /**
     * Updates the contact fields after checking that the name and email are valid.
     * A blank name or invalid email causes an [IllegalArgumentException].
     *
     * @param newName Display name to store.
     * @param newEmail Email address to store. The format check trims surrounding whitespace.
     * @param newPhoneNumber Phone number to store, or an empty string to clear it.
     */
    fun updateInfo(newName: String, newEmail: String, newPhoneNumber: String = ""){
        require(newName.isNotBlank()) {"Name can not be left empty"}
        require(newEmail.isNotBlank()) {"Email can not be left empty"}
        require(EMAIL.matches(newEmail.trim())) {"Enter a valid email address"}
        name = newName
        email = newEmail
        phoneNumber = newPhoneNumber
    }
    //to push
    /**
     * Changes the profile's notification preference.
     *
     * @param enabled Whether the user wants to receive app notifications.
     */
    fun notificationPreference(enabled: Boolean){
        notificationsEnabled = enabled
    }

    /**
     * Reports whether the user has opted out of notifications.
     *
     * @return True when notifications are disabled.
     */
    fun disableNotifications(): Boolean = !notificationsEnabled

    /**
     * Sets the profile photo reference.
     *
     * @param image Image whose URL becomes the profile photo reference.
     */
    fun setImage(image: AppImage){
        profileImageUrl = image.url
    }

    /** Clears the profile photo reference. */
    fun removeImage(){
        profileImageUrl= null
    }

    /**
     * Formats the profile's contact details.
     *
     * @return A string containing the name, email, and phone number.
     */
    override fun toString(): String = "Profile(name = $name, email = $email, phone =  $phoneNumber)"

    /** Email format used by profile contact validation. */
    companion object {
        private val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
    }
}
