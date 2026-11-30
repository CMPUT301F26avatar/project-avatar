/*
 * Models campsite locations and computes distances for proximity filtering.
 * The app has no map screen or proximity filter wired into campsite search.
 */
package com.example.campreservation

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Holds a place label and an optional pair of geographic coordinates.
 *
 * @constructor Creates a location from an address or area label and optional coordinates.
 * @param address Display text for the place.
 * @param latitude Latitude in degrees, if known.
 * @param longitude Longitude in degrees, if known.
 */
data class Location(
    val address: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null
) {

    /**
     * Creates a location from a campsite listing.
     *
     * @param campsite Listing whose location label and coordinates are copied.
     */
    constructor(campsite: Campsite) : this(campsite.location, campsite.latitude, campsite.longitude)

    /**
     * Checks whether the location has a complete coordinate pair.
     *
     * @return True when both latitude and longitude are present.
     */
    fun hasCoordinates(): Boolean {
        return latitude != null && longitude != null
    }

    /**
     * Computes the great-circle distance between the two locations using the haversine formula.
     *
     * @param other Location to measure the distance to.
     * @return Distance in kilometers, or null if either location lacks a complete coordinate pair.
     */
    fun distanceKmTo(other: Location): Double? {
        // Both places need a pin
        if (latitude == null || longitude == null) {
            return null
        }
        if (other.latitude == null || other.longitude == null) {
            return null
        }

        // The parameters of the functions, value in radians
        val lat1 = Math.toRadians(latitude)
        val lat2 = Math.toRadians(other.latitude)
        val latDifference = Math.toRadians(other.latitude - latitude)
        val lngDifference = Math.toRadians(other.longitude - longitude)

        // Haversine formula
        val sinHalfLat = sin(latDifference / 2)
        val sinHalfLng = sin(lngDifference / 2)
        val a = sinHalfLat * sinHalfLat + cos(lat1) * cos(lat2) * sinHalfLng * sinHalfLng

        val earthRadiusKm = 6371.0
        return 2 * earthRadiusKm * asin(sqrt(a))
    }

    /**
     * Checks whether a second location falls within the given distance of this one.
     *
     * @param other Location to compare with this one.
     * @param km Maximum distance in kilometers.
     * @return True when both locations have coordinates and the distance is at most [km].
     */
    fun isWithinKm(other: Location, km: Double): Boolean {
        val distance = distanceKmTo(other)
        if (distance == null) {
            return false   // one of the places has no pin
        }
        return distance <= km
    }
}