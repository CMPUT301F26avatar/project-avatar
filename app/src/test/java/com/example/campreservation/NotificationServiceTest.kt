/*
 * Tests in-app notification delivery with an in-memory store and a stub profile lookup.
 */
package com.example.campreservation

import org.junit.Assert.*
import org.junit.Test

/** In-memory store that captures notifications written by the service. */
class FakeNotificationStore : NotificationStore {
    val added = mutableListOf<Notification>()
    override fun add(notification: Notification, onDone: (Result<Unit>) -> Unit) {
        added.add(notification); onDone(Result.success(Unit))
    }
    override fun forRecipient(recipientId: String, callback: (Result<List<Notification>>) -> Unit) =
        callback(Result.success(added.filter { it.recipientId == recipientId }))
    override fun sentBy(senderId: String, callback: (Result<List<Notification>>) -> Unit) =
        callback(Result.success(added.filter { it.senderId == senderId }))
    override fun all(callback: (Result<List<Notification>>) -> Unit) =
        callback(Result.success(added.toList()))
    override fun markRead(notificationId: String, onDone: (Result<Unit>) -> Unit) = onDone(Result.success(Unit))
    override fun deleteForChat(recipientId: String, relatedUserId: String, onDone: (Result<Unit>) -> Unit) {
        added.removeAll {
            it.recipientId == recipientId && it.relatedUserId == relatedUserId && it.type == NotificationType.MESSAGE
        }
        onDone(Result.success(Unit))
    }
}

/** Covers single-recipient delivery, opt-outs, and owner broadcasts. */
class NotificationServiceTest {

    private fun service(store: NotificationStore, lookup: Result<Profile?>) =
        NotificationService(store) { _, cb -> cb(lookup) }

    // ---- send ----

    @Test fun send_toEnabledProfile_isStored() {
        val store = FakeNotificationStore()
        var result: Result<Boolean>? = null
        service(store, Result.success(Profile(deviceId = "u1"))).send("u1", "Hi", "Body") { result = it }
        assertEquals(true, result?.getOrNull())
        assertEquals(1, store.added.size)
        assertEquals("u1", store.added[0].recipientId)
    }

    @Test fun send_toDisabledProfile_isSkipped() {
        val store = FakeNotificationStore()
        var result: Result<Boolean>? = null
        val p = Profile(deviceId = "u1").also { it.notificationPreference(false) }
        service(store, Result.success(p)).send("u1", "Hi", "Body") { result = it }
        assertEquals(false, result?.getOrNull())
        assertTrue(store.added.isEmpty())
    }

    @Test fun send_withNoProfile_stillDelivers() {
        val store = FakeNotificationStore()
        service(store, Result.success(null)).send("u1", "Hi", "Body")
        assertEquals(1, store.added.size)
    }

    @Test fun send_whenLookupFails_returnsFailure_andStoresNothing() {
        val store = FakeNotificationStore()
        var result: Result<Boolean>? = null
        service(store, Result.failure(Exception("offline"))).send("u1", "Hi", "Body") { result = it }
        assertTrue(result!!.isFailure)
        assertTrue(store.added.isEmpty())
    }

    @Test fun send_blankRecipient_fails() {
        var result: Result<Boolean>? = null
        service(FakeNotificationStore(), Result.success(null)).send(" ", "Hi", "Body") { result = it }
        assertTrue(result!!.isFailure)
    }

    @Test fun sendTest_usesTestType() {
        val store = FakeNotificationStore()
        service(store, Result.success(null)).sendTest("u1")
        assertEquals("TEST", store.added[0].type)
    }

    // ---- system notifications (US 01.03.01, 01.03.02, 01.05.02, 01.07.02) ----

    @Test fun notifyWin_storesWinNotificationNamingTheCampsite() {
        val store = FakeNotificationStore()
        service(store, Result.success(null)).notifyWin("u1", "Lakeview")
        assertEquals(NotificationType.WIN, store.added[0].type)
        assertTrue(store.added[0].body.contains("Lakeview"))
    }

    @Test fun notifyLoss_storesLoseNotification() {
        val store = FakeNotificationStore()
        service(store, Result.success(null)).notifyLoss("u1", "Lakeview")
        assertEquals(NotificationType.LOSE, store.added[0].type)
    }

    @Test fun notifyReservationConfirmed_includesDetails() {
        val store = FakeNotificationStore()
        service(store, Result.success(null)).notifyReservationConfirmed("u1", "Lakeview", "May 3-5")
        assertEquals(NotificationType.RESERVATION, store.added[0].type)
        assertTrue(store.added[0].body.contains("May 3-5"))
    }

    @Test fun notifyCancellationConfirmed_usesCancellationType() {
        val store = FakeNotificationStore()
        service(store, Result.success(null)).notifyCancellationConfirmed("u1", "Lakeview")
        assertEquals(NotificationType.CANCELLATION, store.added[0].type)
    }

    @Test fun notifyWin_respectsOptOut() {
        val store = FakeNotificationStore()
        val off = Profile(deviceId = "u1").also { it.notificationPreference(false) }
        service(store, Result.success(off)).notifyWin("u1", "Lakeview")
        assertTrue(store.added.isEmpty())
    }

    // ---- owner broadcast (US 02.10.01) ----

    private fun broadcastService(store: NotificationStore, profiles: Map<String, Profile>) =
        NotificationService(store) { id, cb -> cb(Result.success(profiles[id])) }

    @Test fun broadcast_sendsToEveryoneWhoAcceptsNotifications() {
        val store = FakeNotificationStore()
        val optedOut = Profile(deviceId = "c").also { it.notificationPreference(false) }
        var summary: BroadcastSummary? = null
        broadcastService(store, mapOf("c" to optedOut))
            .broadcast("owner", listOf("a", "b", "c"), "Hello", "Body") { summary = it.getOrNull() }
        assertEquals(BroadcastSummary(sent = 2, skipped = 1, failed = 0), summary)
        assertEquals(2, store.added.size)
        assertTrue(store.added.all { it.senderId == "owner" && it.type == NotificationType.OWNER })
        assertEquals(1, store.added.map { it.batchId }.distinct().size)
    }

    @Test fun broadcast_ignoresBlankAndDuplicateRecipients() {
        val store = FakeNotificationStore()
        broadcastService(store, emptyMap()).broadcast("owner", listOf("a", " a ", "", "b"), "Hi", "Body")
        assertEquals(listOf("a", "b"), store.added.map { it.recipientId })
    }

    @Test fun broadcast_emptyWaitlist_succeedsWithZeros() {
        var summary: BroadcastSummary? = null
        broadcastService(FakeNotificationStore(), emptyMap())
            .broadcast("owner", emptyList(), "Hi", "Body") { summary = it.getOrNull() }
        assertEquals(BroadcastSummary(0, 0, 0), summary)
    }

    @Test fun broadcast_blankTitle_fails() {
        var result: Result<BroadcastSummary>? = null
        broadcastService(FakeNotificationStore(), emptyMap())
            .broadcast("owner", listOf("a"), " ", "Body") { result = it }
        assertEquals("Title can not be empty", result!!.exceptionOrNull()?.message)
    }

    @Test fun broadcast_blankBody_fails() {
        var result: Result<BroadcastSummary>? = null
        broadcastService(FakeNotificationStore(), emptyMap())
            .broadcast("owner", listOf("a"), "Hi", "") { result = it }
        assertEquals("Message can not be empty", result!!.exceptionOrNull()?.message)
    }

    @Test fun broadcast_countsFailedLookups() {
        val store = FakeNotificationStore()
        var summary: BroadcastSummary? = null
        NotificationService(store) { _, cb -> cb(Result.failure(Exception("offline"))) }
            .broadcast("owner", listOf("a", "b"), "Hi", "Body") { summary = it.getOrNull() }
        assertEquals(BroadcastSummary(0, 0, 2), summary)
    }

    @Test fun sentBy_returnsOnlyThatSendersNotifications() {
        val store = FakeNotificationStore()
        val s = broadcastService(store, emptyMap())
        s.broadcast("owner1", listOf("a"), "One", "Body")
        s.broadcast("owner2", listOf("a"), "Two", "Body")
        var found: List<Notification> = emptyList()
        store.sentBy("owner1") { found = it.getOrDefault(emptyList()) }
        assertEquals(listOf("One"), found.map { it.title })
    }

    @Test fun clearChat_removesOnlyThatChatsMessageNotifications() {
        val store = FakeNotificationStore()
        store.added.add(Notification(recipientId = "me", relatedUserId = "a", type = NotificationType.MESSAGE))
        store.added.add(Notification(recipientId = "me", relatedUserId = "b", type = NotificationType.MESSAGE))
        store.added.add(Notification(recipientId = "me", relatedUserId = "a", type = NotificationType.TEST))
        service(store, Result.success(null)).clearChat("me", "a")
        assertEquals(2, store.added.size)
        assertTrue(store.added.none { it.relatedUserId == "a" && it.type == NotificationType.MESSAGE })
    }

    @Test fun notifyMessage_storesTheChatPartner() {
        val store = FakeNotificationStore()
        service(store, Result.success(null)).notifyMessage("u1", "u2")
        assertEquals("u2", store.added[0].relatedUserId)
        assertEquals(NotificationType.MESSAGE, store.added[0].type)
    }
}