package com.example.campreservation


import com.google.firebase.firestore.ListenerRegistration

interface EntrantInterface {
    fun searchCampsites(query: String,
                        repository: CampsiteRepository,
                        guests: Int? = null,
                        onResult: (Result<List<Campsite>>) -> Unit)

    fun viewCampsite(
        campsiteId: String,
        repository: CampsiteRepository,
        onResult: (Result<Campsite?>) -> Unit)


    fun uploadProfileImage(image: AppImage, repository: ProfileRepository, onResult: (Result<Unit>) -> Unit)

    fun saveProfile(repository: ProfileRepository, onResult: (Result<Unit>) -> Unit)

    fun makeReservation(
        campsite: Campsite,
        startDate: Long,
        endDate: Long,
        guests: Int,
        repository: ReservationRepository,
        rulesAccepted: Boolean = false,
        onResult: (Result<Reservation>) -> Unit
    )

    fun cancelReservation(
        reservation: Reservation,
        repository: ReservationRepository,
        onResult: (Result<Unit>) -> Unit)

    fun getMyReservations(
        repository: ReservationRepository,
        onResult: (Result<List<Reservation>>) -> Unit)

    suspend fun joinWaitlist(campsiteId: String, lotteryId: String, lotteries: LotteryRepository)

    suspend fun leaveWaitlist(campsiteId: String, lotteryId: String, lotteries: LotteryRepository)

    fun listenToOutcome(
        campsiteId: String, lotteryId: String, lotteries: LotteryRepository,
        onChange: (Result<LotteryOutcome?>) -> Unit
    ): ListenerRegistration

    fun rateCampsite(campsiteId: String, stars: Int, comment: String,
                     ratings: RatingSystem, onResult: (Result<Rating>) ->Unit)

    fun scanQRCode(text: String): String?

}
