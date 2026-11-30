/*
 * Implements the owner model in the MVC flow and reports state changes to registered views.
 * The primary owner screen has its own listing form. This model's lottery publishing flow belongs to OwnerView.
 */
package com.example.campreservation

import com.example.campreservation.model.Owner
import com.example.campreservation.Campsite
import com.example.campreservation.CampsiteRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Tracks an owner's listings, selected campsite, lotteries, and form feedback.
 *
 * @constructor Creates an owner model with listing and lottery repositories.
 * @param ownerId Device ID of the owner.
 * @param displayName Name associated with the owner model.
 * @param campsites Repository used to load and save listings.
 * @param lotteryRepo Repository used to load and publish lotteries.
 * @param scope Coroutine scope for lottery operations.
 */
class CampsiteOwner(
    override val ownerId: String,
    val displayName: String,
    private val campsites: CampsiteRepository,
    private val lotteryRepo: LotteryRepository = LotteryRepository(),
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Main),
) : Owner {

    // ---- observers --------------------------------------------------------------------------------------

    private val listeners = mutableListOf<(CampsiteOwner) -> Unit>()

    /**
     * Registers a callback for future model changes.
     *
     * @param listener Callback that receives this model when state changes.
     */
    fun addListener(listener: (CampsiteOwner) -> Unit) {
        listeners.add(listener)
    }

    /**
     * Unregisters an existing change callback.
     *
     * @param listener The same function supplied to [addListener].
     */
    fun removeListener(listener: (CampsiteOwner) -> Unit) {
        listeners.remove(listener)
    }

    private fun notifyViews(model: CampsiteOwner) {
        listeners.toList().forEach { it(model) }
    }

    // ---- state shown by the views -----------------------------------------------------------------------

    private val _ownedCampsites = mutableListOf<Campsite>()

    /** Read-only snapshot of this owner's campsites, sorted by name (US 02.03.01). */
    val ownedCampsites: List<Campsite> get() = _ownedCampsites.toList()

    /** The campsite opened on the overview screen (US 02.01.04), or null. */
    var selectedCampsite: Campsite? = null
        private set

    /** Problems with the form the owner last submitted: field name to message. */
    var errors: Map<String, String> = emptyMap()
        private set

    /** One-off message (success or unexpected failure) for the views to show. */
    var message: String? = null
        private set

    /** The text inside the selected campsite's QR code (US 02.02.01). */
    val selectedQrPayload: String?
        get() = selectedCampsite?.let { "campreservation://campsite/${it.campsiteId}" }

    // ---- loading ----------------------------------------------------------------------------------------

    /** Loads the owner's listings, sorts them by name, and reports the result to listeners. */
    override fun loadCampsites() {
        campsites.getByOwner(ownerId) { result ->
            result.onSuccess { list ->
                _ownedCampsites.clear()
                _ownedCampsites.addAll(list.sortedBy { it.campName.lowercase() })
                notifyViews(this)
            }.onFailure { reportFailure(it) }
        }
    }

    // ---- campsites --------------------------------------------------------------------------------------

    /**
     * Validates a draft and saves it with a generated ID and this owner's ID.
     *
     * @param draft Listing fields from the form.
     * @param onDone Receives the saved listing or the failure.
     */
    override fun registerCampsite(draft: Campsite, onDone: (Result<Campsite>) -> Unit) {
        val problems = validate(draft)
        if (problems.isNotEmpty()) return reject(problems, onDone)
        val campsite = draft.copy(campsiteId = campsites.newId(), ownerId = ownerId)
        campsites.save(campsite) { saved ->
            saved.onSuccess {
                _ownedCampsites.add(campsite)
                _ownedCampsites.sortBy { it.campName.lowercase() }
                succeed("Campsite saved")
                onDone(Result.success(campsite))
            }.onFailure { fail(it, onDone) }
        }
    }

    /**
     * Validates and saves updated details for a listing already loaded for this owner.
     *
     * @param campsiteId ID of the listing being edited.
     * @param draft Replacement listing details.
     * @param onDone Receives the updated listing or the failure.
     */
    override fun updateCampsite(campsiteId: String, draft: Campsite, onDone: (Result<Campsite>) -> Unit) {
        val existing = _ownedCampsites.firstOrNull { it.campsiteId == campsiteId }
            ?: return fail(IllegalArgumentException("Campsite $campsiteId is not one of your campsites"), onDone)
        val problems = validate(draft)
        if (problems.isNotEmpty()) return reject(problems, onDone)
        val updated = draft.copy(campsiteId = existing.campsiteId, ownerId = ownerId)
        campsites.save(updated) { saved ->
            saved.onSuccess {
                _ownedCampsites[_ownedCampsites.indexOf(existing)] = updated
                _ownedCampsites.sortBy { it.campName.lowercase() }
                if (selectedCampsite?.campsiteId == campsiteId) selectedCampsite = updated
                succeed("Campsite saved")
                onDone(Result.success(updated))
            }.onFailure { fail(it, onDone) }
        }
    }

    /**
     * Selects a listing from this owner's loaded campsites.
     *
     * @param campsiteId ID of the listing to select.
     * @param onDone Receives the selected listing or a failure if it is missing.
     */
    fun selectCampsite(campsiteId: String, onDone: (Result<Campsite>) -> Unit = {}) {
        val campsite = _ownedCampsites.firstOrNull { it.campsiteId == campsiteId }
            ?: return fail(IllegalArgumentException("Campsite $campsiteId is not one of your campsites"), onDone)
        selectedCampsite = campsite
        notifyViews(this)
        onDone(Result.success(campsite))
    }

    // ---- messages and errors ----------------------------------------------------------------------------

    /** Clears the form errors and notifies listeners. */
    fun clearErrors() {
        errors = emptyMap()
        notifyViews(this)
    }

    /** Clears the one-off status message and notifies listeners. */
    fun clearMessage() {
        message = null
        notifyViews(this)
    }

    // ---- helpers ----------------------------------------------------------------------------------------

    private fun succeed(text: String) {
        errors = emptyMap()
        message = text
        notifyViews(this)
    }

    private fun reportFailure(e: Throwable) {
        message = e.message ?: "Something went wrong"
        notifyViews(this)
    }

    private fun <T> fail(e: Throwable, onDone: (Result<T>) -> Unit) {
        reportFailure(e)
        onDone(Result.failure(e))
    }

    /** Form problems: shown under their fields, and reported to the caller as a failure. */
    private fun <T> reject(problems: Map<String, String>, onDone: (Result<T>) -> Unit) {
        errors = problems
        message = null
        notifyViews(this)
        onDone(Result.failure(IllegalArgumentException("Some fields need fixing")))
    }

    /** The business rules for a campsite. The keys match the field names the form screen shows errors on. */
    private fun validate(c: Campsite): Map<String, String> = buildMap {
        if (c.campName.isBlank()) put("name", "Name is required")
        if (c.descr.isBlank()) put("description", "Describe the amenities")
        if (c.maxOccupancy < 1) put("maxOccupancy", "Must be at least 1")
        if (c.pricePerNight < 0) put("pricePerNight", "Cannot be negative")
        if (c.location.isBlank()) put("location", "Location is required")
    }
    // ---- lotteries --------------------------------------------------------------------------------------

    private var _lotteries: List<Lottery> = emptyList()

    /** Lotteries of the selected campsite, sorted by booking start. */
    val lotteries: List<Lottery> get() = _lotteries

    /** Loads lotteries for the selected campsite and reports the result to listeners. */
    fun loadLotteries() {
        val campsite = selectedCampsite ?: return
        scope.launch {
            try {
                _lotteries = lotteryRepo.listings(campsite.campsiteId)
                notifyViews(this@CampsiteOwner)
            } catch (e: Exception) { reportFailure(e) }
        }
    }

    /**
     * Validates and publishes a lottery for the selected campsite.
     *
     * @param bookingStart First booking date in YYYY-MM-DD format.
     * @param bookingEnd Last booking date in YYYY-MM-DD format.
     * @param winners Number of winner slots.
     * @param onDone Receives the published lottery or the failure.
     */
    fun createLottery(
        bookingStart: String, bookingEnd: String, winners: Int,
        onDone: (Result<Lottery>) -> Unit = {}
    ) {
        val campsite = selectedCampsite
            ?: return fail(IllegalStateException("Open a campsite first"), onDone)
        if (winners < 1) return reject(mapOf("winnerCount" to "Need at least 1 winner"), onDone)
        val lottery = try {
            Lottery.create(lotteryRepo.newId(campsite.campsiteId), bookingStart, bookingEnd, winners)
        } catch (e: IllegalArgumentException) {
            return reject(mapOf("dates" to (e.message ?: "Check the dates")), onDone)
        }
        scope.launch {
            try {
                lotteryRepo.publish(campsite.campsiteId, ownerId, lottery)
                _lotteries = (_lotteries + lottery).sortedBy { it.bookingStart }
                succeed("Lottery published")
                onDone(Result.success(lottery))
            } catch (e: Exception) { fail(e, onDone) }
        }
    }
}