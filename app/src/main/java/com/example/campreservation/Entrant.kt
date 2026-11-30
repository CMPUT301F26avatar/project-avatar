package com.example.campreservation

import java.util.Calendar

class Entrant (
    var entrantId: String = "",
    var profile: Profile = Profile()
): EntrantInterface{


    init {
        if (profile.deviceId.isBlank()) profile.deviceId = entrantId
    }

    override fun searchCampsites(
                                query: String,
                                repository: CampsiteRepository,
                                guests: Int?,
                                onResult: (Result<List<Campsite>>) -> Unit )
                                = repository.search(query, guests, onResult)
    

    override suspend fun joinWaitlist(campsiteId: String, lotteryId: String, lotteries: LotteryRepository) =
        lotteries.waitlist(campsiteId, lotteryId).addEntrant(entrantId, profile.name)

    override suspend fun leaveWaitlist(campsiteId: String, lotteryId: String, lotteries: LotteryRepository) = 
        lotteries.waitlist(campsiteId, lotteryId).removeEntrant(entrantId)

    override fun listenToOutcome(
        campsiteId: String, lotteryId: String, lotteries: LotteryRepository,
        onChange: (Result<LotteryOutcome?>) -> Unit) = 
        lotteries.listenToOutcome(campsiteId, lotteryId, entrantId, onChange)

    override fun rateCampsite(campsiteId: String, stars: Int, comment: String,
        ratings: RatingSystem, onResult: (Result<Rating>) ->Unit) = 
        ratings.submit(entrantId, campsiteId, stars, comment, onResult)

    override fun scanQRCode(text: String): String? = QRCode.parse(text)

    override fun saveProfile(repository: ProfileRepository, onResult: (Result<Unit>) -> Unit){
        repository.updateProfile(profile, onResult)
    }


    override fun viewCampsite(
        campsiteId: String,
        repository: CampsiteRepository,
        onResult: (Result<Campsite?>) -> Unit) =
        repository.getById(campsiteId, onResult)

    override fun uploadProfileImage(image: AppImage, repository: ProfileRepository, onResult: (Result<Unit>) -> Unit) {
        profile.setImage(image)
        repository.setProfileImageUrl(entrantId, image.url, onResult)
    }

    suspend fun declineWin(campsiteId: String, lotteryId: String, repo: LotteryRepository) {
        repo.decline(campsiteId, lotteryId, entrantId)
    }

    suspend fun winnerOptions(hostCampsiteId: String, lotteryId: String, lotteries: LotteryRepository) =
    lotteries.availableDates(hostCampsiteId, lotteryId, entrantId)

    suspend fun chooseStay(
        hostCampsiteId: String, lotteryId: String, campsiteId: String,
        checkIn: String, checkOut: String, guests: Int, lotteries: LotteryRepository
    ): Reservation = lotteries.selectStay(hostCampsiteId, lotteryId, entrantId, campsiteId, checkIn, checkOut, guests)

    fun startOfToday(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    override fun makeReservation(
        campsite: Campsite,
        startDate: Long,
        endDate: Long,
        guests: Int,
        repository: ReservationRepository,
        rulesAccepted: Boolean,
        onResult: (Result<Reservation>) -> Unit){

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
        repository.saveIfAvailable(reservation) {onResult(it.map { reservation }) }
    }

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

    override fun getMyReservations(
        repository: ReservationRepository,
        onResult: (Result<List<Reservation>>) -> Unit) =
        repository.getByEntrant(entrantId, onResult)

    override fun equals(other: Any?): Boolean =
        other is Entrant && other.entrantId == entrantId

    override fun hashCode(): Int = entrantId.hashCode()
}
