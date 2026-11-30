/*
 * Defines the campsite listing operations shared by the owner and administrator models.
 */
package com.example.campreservation.model

import com.example.campreservation.Campsite

/** Exposes the owner's identity and operations for managing their campsite listings. */
interface Owner {
    /** Device ID of the listing owner. */
    val ownerId: String
    /** Refreshes the campsites owned by [ownerId]. */
    fun loadCampsites()
    /**
     * Creates a campsite from a listing draft.
     *
     * @param draft Listing details to save.
     * @param onDone Receives the saved listing or the failure.
     */
    fun registerCampsite(draft: Campsite, onDone: (Result<Campsite>) -> Unit = {})
    /**
     * Saves replacement details for an existing campsite.
     *
     * @param campsiteId ID of the listing being edited.
     * @param draft Replacement details.
     * @param onDone Receives the updated listing or the failure.
     */
    fun updateCampsite(campsiteId: String, draft: Campsite, onDone: (Result<Campsite>) -> Unit = {})
}