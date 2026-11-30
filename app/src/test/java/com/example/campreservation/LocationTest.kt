/*
 * Tests the location model's coordinate checks and distance calculations.
 */
package com.example.campreservation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Covers campsite coordinate conversion and distance and proximity behavior. */
class LocationTest {

    // Real places, so the distances can be checked against a map
    private val edmonton = Location("Edmonton, AB", 53.5461, -113.4938)
    private val calgary = Location("Calgary, AB", 51.0447, -114.0719)
    private val noPin = Location("Somewhere, AB")

    // ---- hasCoordinates ----

    @Test
    fun hasCoordinates_trueWhenBothNumbersAreSet() {
        assertTrue(edmonton.hasCoordinates())
    }

    @Test
    fun hasCoordinates_falseWithNoPin() {
        assertFalse(noPin.hasCoordinates())
    }

    @Test
    fun hasCoordinates_falseWhenOnlyLatitudeIsSet() {
        assertFalse(Location("Half pin", latitude = 53.5).hasCoordinates())
    }

    @Test
    fun hasCoordinates_falseWhenOnlyLongitudeIsSet() {
        assertFalse(Location("Half pin", longitude = -113.5).hasCoordinates())
    }

    @Test
    fun defaultLocation_isEmptyWithNoPin() {
        val empty = Location()
        assertEquals("", empty.address)
        assertFalse(empty.hasCoordinates())
    }

    // ---- making a Location from a Campsite ----

    @Test
    fun campsiteConstructor_copiesAddressAndPin() {
        val campsite = Campsite(location = "Jasper, AB", latitude = 52.8737, longitude = -118.0814)
        val place = Location(campsite)

        assertEquals("Jasper, AB", place.address)
        assertEquals(52.8737, place.latitude!!, 0.0)
        assertEquals(-118.0814, place.longitude!!, 0.0)
        assertTrue(place.hasCoordinates())
    }

    @Test
    fun campsiteConstructor_campsiteWithoutPinHasNoCoordinates() {
        val place = Location(Campsite(location = "Jasper, AB"))
        assertEquals("Jasper, AB", place.address)
        assertFalse(place.hasCoordinates())
    }

    // ---- distanceKmTo ----

    @Test
    fun distanceKmTo_edmontonToCalgaryIsAbout280Km() {
        val distance = edmonton.distanceKmTo(calgary)!!
        assertEquals(280.0, distance, 5.0)   // within 5 km of the straight-line distance
    }

    @Test
    fun distanceKmTo_isTheSameBothWays() {
        assertEquals(edmonton.distanceKmTo(calgary)!!, calgary.distanceKmTo(edmonton)!!, 0.0001)
    }

    @Test
    fun distanceKmTo_samePlaceIsZero() {
        assertEquals(0.0, edmonton.distanceKmTo(edmonton)!!, 0.0001)
    }

    @Test
    fun distanceKmTo_nullWhenThisPlaceHasNoPin() {
        assertNull(noPin.distanceKmTo(edmonton))
    }

    @Test
    fun distanceKmTo_nullWhenOtherPlaceHasNoPin() {
        assertNull(edmonton.distanceKmTo(noPin))
    }

    // ---- isWithinKm ----

    @Test
    fun isWithinKm_trueWhenCloseEnough() {
        assertTrue(edmonton.isWithinKm(calgary, 300.0))
    }

    @Test
    fun isWithinKm_falseWhenTooFar() {
        assertFalse(edmonton.isWithinKm(calgary, 100.0))
    }

    @Test
    fun isWithinKm_trueForSamePlaceWithZeroKm() {
        assertTrue(edmonton.isWithinKm(edmonton, 0.0))
    }

    @Test
    fun isWithinKm_falseWhenAPlaceHasNoPin() {
        assertFalse(edmonton.isWithinKm(noPin, 10_000.0))
        assertFalse(noPin.isWithinKm(edmonton, 10_000.0))
    }

    // ---- data class ----

    @Test
    fun twoLocationsWithSameValuesAreEqual() {
        assertEquals(Location("Edmonton, AB", 53.5461, -113.4938), edmonton)
    }
}
