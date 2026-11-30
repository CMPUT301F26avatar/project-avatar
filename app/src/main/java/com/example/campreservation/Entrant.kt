package com.example.campreservation

class Entrant (
    var entrantId: String = "",
    var profile: Profile = Profile()
): EntrantInterface{

    /**
    val reservations: MutableList<Reservation> = mutableListOf()
    val notifications: MutableList<Notification> = mutableListOf()
    val messages: MutableList<Message> = mutableListOf()
    **/
    init {
        if (profile.deviceId.isBlank()) profile.deviceId = entrantId
    }

    override fun searchCampsites(
                                query: String,
                                repository: CampsiteRepository,
                                guests: Int?,
                                onResult: (Result<List<Campsite>>) -> Unit )
                                = repository.search(query, guests, onResult)

    /**

    override fun joinWaitlist(waitList: WaitList): Boolean = waitList.addEntrant(entrantId)

    override fun leaveWaitlist(waitList: WaitList): Boolean = waitList.removeEntrant(entrantId)

    override fun receiveNotification(notification: Notification){
        if (profile.disableNotifications()) return
        notifications.add(notification)
    }

    fun receiveMessage(message: Message) {
        messages.add(message)
    }
    override fun rateCampsite(rating: Rating, repository: RatingRepository) {
        repository.save(rating.copy(raterId = entrantId)){}
    }
    **/

    override fun scanQRCode(scannedText: String?): String? {
        // This must be the same start as in QRCode.getText()
        val start = "campreservation://campsite/"

        // Nothing was scanned (the user pressed Back)
        if (scannedText == null) {
            return null
        }

        // Not one of our codes
        if (!scannedText.startsWith(start)) {
            return null
        }

        // Everything after the start is the campsite id
        val campsiteId = scannedText.substring(start.length)

        if (campsiteId == "" || campsiteId.contains("/")) {
            return null
        }

        return campsiteId
    }

    override fun viewCampsite(
        campsiteId: String,
        repository: CampsiteRepository,
        onResult: (Result<Campsite?>) -> Unit) =
        repository.getById(campsiteId, onResult)

    override fun uploadProfileImage(image: AppImage) {
        profile.setImage(image)
    }

    override fun makeReservation(
        campsite: Campsite,
        startDate: Long,
        endDate: Long,
        guests: Int,
        repository: ReservationRepository,
        onResult: (Result<Unit>) -> Unit
    ){
        val reservation = Reservation.forCampsite(campsite, entrantId, startDate, endDate, guests)
        repository.saveIfAvailable(reservation, onResult)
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