/*
 * Handles listing and lottery actions for the MVC owner view.
 * The app's primary owner route uses OwnerScreen. This controller serves the separate OwnerView flow.
 */
package com.example.campreservation.controller

import com.example.campreservation.Campsite
import com.example.campreservation.CampsiteOwner
import com.example.campreservation.Lottery
//import com.example.campreservation.mvc.TCommand

/**
 * Routes owner view actions to [CampsiteOwner].
 *
 * @constructor Creates a controller for the supplied owner model.
 * @param model Owner model that handles listing and lottery operations.
 */
class OwnerController(
    private val model: CampsiteOwner,
    //private val zone: ZoneId = ZoneId.systemDefault(),
) {
    /** Requests a reload of the owner's campsite listings. */
    fun refresh() = model.loadCampsites()
    /** Clears the validation errors held by the model. */
    fun clearErrors() = model.clearErrors()
    /** Clears the model's current status message. */
    fun dismissMessage() = model.clearMessage()

    /**
     * Selects a listing and loads its lotteries when selection succeeds.
     *
     * @param campsiteId ID of the owner's listing to open.
     */
    fun openCampsite(campsiteId: String) {
        model.selectCampsite(campsiteId) { result ->
            if (result.isSuccess) model.loadLotteries()
        }
    }

    /**
     * Creates a listing or updates an existing one.
     *
     * @param draft Listing details from the form.
     * @param campsiteId ID of the listing to update, or null for a new listing.
     * @param onSaved Invoked only after a successful save.
     */
    fun saveCampsite(draft: Campsite, campsiteId: String?, onSaved: () -> Unit) {
        val done: (Result<Campsite>) -> Unit = { if (it.isSuccess) onSaved() }
        if (campsiteId == null) model.registerCampsite(draft, done)
        else model.updateCampsite(campsiteId, draft, done)
    }

    /** Requests a reload of lotteries for the selected campsite. */
    fun loadLotteries() = model.loadLotteries()
    /**
     * Publishes a lottery for the currently selected campsite.
     *
     * @param start First booking date in YYYY-MM-DD format.
     * @param end Last booking date in YYYY-MM-DD format.
     * @param winners Number of winner slots.
     * @param onSaved Invoked only after successful publication.
     */
    fun createLottery(start: String, end: String, winners: Int, onSaved: () -> Unit) {
        model.createLottery(start, end, winners) { if (it.isSuccess) onSaved() }
    }


}
