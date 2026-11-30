/*
 * Defines actions shared by entrant and administrator models, including lottery participation and reservations.
 */
package com.example.campreservation


import com.google.firebase.firestore.ListenerRegistration

/** Public contract for actions performed on behalf of an entrant. */
interface EntrantInterface {
    /**
     * Searches listings by text and optional capacity.
     *
     * @param query Search words.
     * @param repository Source of listings.
     * @param guests Requested party size, or null to skip filtering by capacity.
     * @param onResult Receives matching listings or a load failure.
     */
    fun searchCampsites(query: String,
                        repository: CampsiteRepository,
                        guests: Int? = null,
                        onResult: (Result<List<Campsite>>) -> Unit)

    /**
     * Looks up a campsite listing by ID.
     *
     * @param campsiteId ID of the listing to load.
     * @param repository Source of listings.
     * @param onResult Receives the listing, null when missing, or a failure.
     */
    fun viewCampsite(
        campsiteId: String,
        repository: CampsiteRepository,
        onResult: (Result<Campsite?>) -> Unit)


    /**
     * Applies an already uploaded image to the entrant's profile.
     *
     * @param image Image whose URL becomes the photo reference.
     * @param repository Repository that saves the reference.
     * @param onResult Receives the update result.
     */
    fun uploadProfileImage(image: AppImage, repository: ProfileRepository, onResult: (Result<Unit>) -> Unit)

    /**
     * Persists the current entrant profile.
     *
     * @param repository Repository that saves the profile.
     * @param onResult Receives the save result.
     */
    fun saveProfile(repository: ProfileRepository, onResult: (Result<Unit>) -> Unit)

    /**
     * Attempts to save a booking and reserve its nights after the entrant acknowledges the campsite rules and cancellation policy.
     *
     * @param campsite Listing being booked.
     * @param startDate Check-in time in epoch milliseconds.
     * @param endDate Check-out time in epoch milliseconds.
     * @param guests Number of guests.
     * @param repository Repository that writes the booking and checks for occupied nights.
     * @param rulesAccepted Whether the entrant accepted the campsite rules and cancellation policy.
     * @param onResult Receives the booking result.
     */
    fun makeReservation(
        campsite: Campsite,
        startDate: Long,
        endDate: Long,
        guests: Int,
        repository: ReservationRepository,
        rulesAccepted: Boolean = false,
        onResult: (Result<Unit>) -> Unit
    )

    /**
     * Requests cancellation of a reservation belonging to this entrant.
     *
     * @param reservation Booking to cancel.
     * @param repository Repository that cancels the booking.
     * @param onResult Receives the cancellation result.
     */
    fun cancelReservation(
        reservation: Reservation,
        repository: ReservationRepository,
        onResult: (Result<Unit>) -> Unit)

    /**
     * Loads reservations for this entrant.
     *
     * @param repository Source of booking records.
     * @param onResult Receives the bookings or a load failure.
     */
    fun getMyReservations(
        repository: ReservationRepository,
        onResult: (Result<List<Reservation>>) -> Unit)

    /**
     * Adds this entrant to a waitlist while registration is open.
     *
     * @param campsiteId ID of the campsite holding the lottery.
     * @param lotteryId ID of the lottery to enter.
     * @param lotteries Repository that supplies the waitlist.
     */
    suspend fun joinWaitlist(campsiteId: String, lotteryId: String, lotteries: LotteryRepository)

    /**
     * Removes this entrant from a waitlist before the lottery is drawn.
     *
     * @param campsiteId ID of the campsite holding the lottery.
     * @param lotteryId ID of the lottery to leave.
     * @param lotteries Repository that supplies the waitlist.
     */
    suspend fun leaveWaitlist(campsiteId: String, lotteryId: String, lotteries: LotteryRepository)

    /**
     * Observes the stored lottery result for this entrant.
     *
     * @param campsiteId ID of the campsite holding the lottery.
     * @param lotteryId ID of the lottery to observe.
     * @param lotteries Repository that observes the entry.
     * @param onChange Receives the outcome, null while pending or missing, or a listener failure.
     * @return Registration to remove when observation ends.
     */
    fun listenToOutcome(
        campsiteId: String, lotteryId: String, lotteries: LotteryRepository,
        onChange: (Result<LotteryOutcome?>) -> Unit
    ): ListenerRegistration

    /**
     * Submits a score and optional feedback.
     *
     * @param campsiteId ID of the campsite being rated.
     * @param stars Whole-number score from one to five.
     * @param comment Optional written feedback.
     * @param ratings Service that validates and stores the rating.
     * @param onResult Receives the saved rating or the failure.
     */
    fun rateCampsite(campsiteId: String, stars: Int, comment: String,
                     ratings: RatingSystem, onResult: (Result<Rating>) ->Unit)

    /**
     * Interprets text already decoded from a campsite QR code.
     *
     * @param text Decoded QR payload.
     * @return The campsite ID, or null if the payload is invalid.
     */
    fun scanQRCode(text: String): String?

}
