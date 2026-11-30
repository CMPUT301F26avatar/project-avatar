/*
 * Implements entrant actions for profile management, campsite search, lotteries, and bookings.
 * Lottery operations use the campsite ID supplied by the caller. Shared lotteries are stored under their host campsite.
 */
package com.example.campreservation

import java.util.Calendar

/**
 * Applies entrant-specific checks and delegates storage operations to repositories. Equality is based on the entrant ID.
 *
 * @constructor Creates an entrant and fills in a blank profile device ID from the entrant ID.
 * @param entrantId Device ID used for entrant actions.
 * @param profile Current profile for this entrant.
 */
class Entrant (
    var entrantId: String = "",
    var profile: Profile = Profile()
): EntrantInterface{


    init {
        if (profile.deviceId.isBlank()) profile.deviceId = entrantId
    }

    /** Implements [EntrantInterface.searchCampsites] through the campsite repository. */
    override fun searchCampsites(
                                query: String,
                                repository: CampsiteRepository,
                                guests: Int?,
                                onResult: (Result<List<Campsite>>) -> Unit )
                                = repository.search(query, guests, onResult)
    

    /** Implements [EntrantInterface.joinWaitlist] using this entrant's ID and profile name. */
    override suspend fun joinWaitlist(campsiteId: String, lotteryId: String, lotteries: LotteryRepository) = 
        lotteries.waitlist(campsiteId, lotteryId).addEntrant(entrantId, profile.name)

    /** Implements [EntrantInterface.leaveWaitlist] using this entrant's ID. */
    override suspend fun leaveWaitlist(campsiteId: String, lotteryId: String, lotteries: LotteryRepository) = 
        lotteries.waitlist(campsiteId, lotteryId).removeEntrant(entrantId)

    /** Implements [EntrantInterface.listenToOutcome] for this entrant's lottery entry. */
    override fun listenToOutcome(
        campsiteId: String, lotteryId: String, lotteries: LotteryRepository,
        onChange: (Result<LotteryOutcome?>) -> Unit) = 
        lotteries.listenToOutcome(campsiteId, lotteryId, entrantId, onChange)

    /** Implements [EntrantInterface.rateCampsite] using this entrant's ID. */
    override fun rateCampsite(campsiteId: String, stars: Int, comment: String,
        ratings: RatingSystem, onResult: (Result<Rating>) ->Unit) = 
        ratings.submit(entrantId, campsiteId, stars, comment, onResult)

    /** Implements [EntrantInterface.scanQRCode] using the campsite QR payload parser. */
    override fun scanQRCode(text: String): String? = QRCode.parse(text)

    /** Implements [EntrantInterface.saveProfile] using the current profile. */
    override fun saveProfile(repository: ProfileRepository, onResult: (Result<Unit>) -> Unit){
        repository.updateProfile(profile, onResult)
    }


    /** Implements [EntrantInterface.viewCampsite] through the campsite repository. */
    override fun viewCampsite(
        campsiteId: String,
        repository: CampsiteRepository,
        onResult: (Result<Campsite?>) -> Unit) =
        repository.getById(campsiteId, onResult)

    /** Implements [EntrantInterface.uploadProfileImage] by updating the in-memory profile and saving the URL. */
    override fun uploadProfileImage(image: AppImage, repository: ProfileRepository, onResult: (Result<Unit>) -> Unit) {
        profile.setImage(image)
        repository.setProfileImageUrl(entrantId, image.url, onResult)
    }

    /**
     * Declines a winning lottery entry for this entrant.
     *
     * @param campsiteId ID of the campsite hosting the lottery.
     * @param lotteryId ID of the lottery to decline.
     * @param repo Repository that records the decision.
     */
    suspend fun declineWin(campsiteId: String, lotteryId: String, repo: LotteryRepository) {
        repo.decline(campsiteId, lotteryId, entrantId)
    }

    private fun startOfToday(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** Implements [EntrantInterface.makeReservation]. Checks the date, capacity, and rules acknowledgement before requesting the booking. */
    override fun makeReservation(
        campsite: Campsite,
        startDate: Long,
        endDate: Long,
        guests: Int,
        repository: ReservationRepository,
        rulesAccepted: Boolean,
        onResult: (Result<Unit>) -> Unit){
        
        when {
            startDate < startOfToday() -> return onResult(Result.failure(IllegalArgumentException("Check-in can not be in the past")))
            guests > campsite.maxOccupancy -> return onResult(Result. failure(IllegalArgumentException("This campsite holds at most ${campsite.maxOccupancy} guests")))
        }
        val reservation = Reservation.forCampsite(campsite, entrantId, startDate, endDate, guests, rulesAccepted)

        val problem = reservation.newBookingError()
        if (problem != null){
            onResult(Result.failure(IllegalArgumentException(problem)))
            return
        }
        repository.saveIfAvailable(reservation, onResult)
    }

    /** Implements [EntrantInterface.cancelReservation] after checking that the booking belongs to this entrant. */
    override fun cancelReservation(
        reservation: Reservation,
        repository: ReservationRepository,
        onResult: (Result<Unit>) -> Unit){
        if (!reservation.isOwnedBy(entrantId)) {
            onResult(Result.failure(IllegalArgumentException("Not your reservation")))
            return
        }
        repository.cancel(reservation.reservationId, onResult)
    }

    /** Implements [EntrantInterface.getMyReservations] using this entrant's ID. */
    override fun getMyReservations(
        repository: ReservationRepository,
        onResult: (Result<List<Reservation>>) -> Unit) =
        repository.getByEntrant(entrantId, onResult)

    /**
     * Compares entrants by ID.
     *
     * @param other Object to compare with this entrant.
     * @return True when the other object is an entrant with the same ID.
     */
    override fun equals(other: Any?): Boolean =
        other is Entrant && other.entrantId == entrantId

    /**
     * Computes the hash code from this entrant's ID.
     *
     * @return Hash code of the current entrant ID.
     */
    override fun hashCode(): Int = entrantId.hashCode()
}
