/*
 * Tests message validation, storage, and notification side effects using in-memory stores.
 */
package com.example.campreservation

import org.junit.Assert.*
import org.junit.Test

/**
 * In-memory message store with optional failure injection.
 *
 * @constructor Creates a store for the message service test.
 * @param failWith Optional error returned when a message is written.
 */
class FakeMessageStore(private val failWith: Exception? = null) : MessageStore {
    val added = mutableListOf<Message>()
    override fun add(message: Message, onDone: (Result<Unit>) -> Unit) {
        if (failWith != null) { onDone(Result.failure(failWith)); return }
        added.add(message); onDone(Result.success(Unit))
    }
    override fun forRecipient(recipientId: String, callback: (Result<List<Message>>) -> Unit) =
        callback(Result.success(added.filter { it.recipientId == recipientId }))
    override fun forUser(userId: String, callback: (Result<List<Message>>) -> Unit) =
        callback(Result.success(added.filter { it.senderId == userId || it.recipientId == userId }))
    override fun all(callback: (Result<List<Message>>) -> Unit) = callback(Result.success(added.toList()))
    override fun markRead(messageId: String, onDone: (Result<Unit>) -> Unit) = onDone(Result.success(Unit))
}

/** In-memory notification store used to verify delivery and chat cleanup. */
private class FakeNotificationStore : NotificationStore {
    val added = mutableListOf<Notification>()

    override fun add(notification: Notification, onDone: (Result<Unit>) -> Unit) {
        added.removeAll { it.notificationId == notification.notificationId }
        added.add(notification)
        onDone(Result.success(Unit))
    }

    override fun forRecipient(recipientId: String, callback: (Result<List<Notification>>) -> Unit) =
        callback(Result.success(added.filter { it.recipientId == recipientId }))

    override fun sentBy(senderId: String, callback: (Result<List<Notification>>) -> Unit) =
        callback(Result.success(added.filter { it.senderId == senderId }))

    override fun all(callback: (Result<List<Notification>>) -> Unit) =
        callback(Result.success(added.toList()))

    override fun markRead(notificationId: String, onDone: (Result<Unit>) -> Unit) {
        val index = added.indexOfFirst { it.notificationId == notificationId }
        if (index == -1) {
            onDone(Result.failure(IllegalArgumentException("Notification not found")))
            return
        }
        added[index] = added[index].copy(read = true)
        onDone(Result.success(Unit))
    }

    override fun deleteForChat(recipientId: String, relatedUserId: String, onDone: (Result<Unit>) -> Unit) {
        added.removeAll {
            it.recipientId == recipientId && it.relatedUserId == relatedUserId && it.type == NotificationType.MESSAGE
        }
        onDone(Result.success(Unit))
    }
}

/** Covers message creation and notification behavior on send. */
class MessageServiceTest {

    @Test fun send_validMessage_isStoredAndTrimmed() {
        val store = FakeMessageStore()
        var result: Result<Message>? = null
        MessageService(store).send(" a ", " b ", "  hello  ") { result = it }
        assertTrue(result!!.isSuccess)
        assertEquals(1, store.added.size)
        assertEquals("a", store.added[0].senderId)
        assertEquals("b", store.added[0].recipientId)
        assertEquals("hello", store.added[0].text)
    }

    @Test fun send_storesSenderRole() {
        val store = FakeMessageStore()
        MessageService(store).send("a", "b", "hi", "OWNER")
        assertEquals("OWNER", store.added[0].senderRole)
    }

    @Test fun send_blankText_failsAndStoresNothing() {
        val store = FakeMessageStore()
        var result: Result<Message>? = null
        MessageService(store).send("a", "b", "   ") { result = it }
        assertEquals("Message can not be empty", result!!.exceptionOrNull()?.message)
        assertTrue(store.added.isEmpty())
    }

    @Test fun send_blankRecipient_fails() {
        var result: Result<Message>? = null
        MessageService(FakeMessageStore()).send("a", "", "hi") { result = it }
        assertEquals("Enter who the message is for", result!!.exceptionOrNull()?.message)
    }

    @Test fun send_blankSender_fails() {
        var result: Result<Message>? = null
        MessageService(FakeMessageStore()).send("", "b", "hi") { result = it }
        assertTrue(result!!.isFailure)
    }

    @Test fun send_tooLong_fails() {
        var result: Result<Message>? = null
        MessageService(FakeMessageStore()).send("a", "b", "x".repeat(MessageService.MAX_LENGTH + 1)) { result = it }
        assertTrue(result!!.isFailure)
    }

    @Test fun send_exactlyMaxLength_succeeds() {
        var result: Result<Message>? = null
        MessageService(FakeMessageStore()).send("a", "b", "x".repeat(MessageService.MAX_LENGTH)) { result = it }
        assertTrue(result!!.isSuccess)
    }

    @Test fun send_whenStoreFails_returnsFailure() {
        var result: Result<Message>? = null
        MessageService(FakeMessageStore(Exception("offline"))).send("a", "b", "hi") { result = it }
        assertEquals("offline", result!!.exceptionOrNull()?.message)
    }

    @Test fun send_notifiesRecipient() {
        val notes = FakeNotificationStore()
        val notifier = NotificationService(notes) { _, cb -> cb(Result.success(null)) }
        MessageService(FakeMessageStore(), notifier).send("a", "b", "hi")
        assertEquals(1, notes.added.size)
        assertEquals("b", notes.added[0].recipientId)
        assertEquals("MESSAGE", notes.added[0].type)
    }

    @Test fun send_recipientWithNotificationsOff_stillSendsMessage() {
        val notes = FakeNotificationStore()
        val off = Profile(deviceId = "b").also { it.notificationPreference(false) }
        val notifier = NotificationService(notes) { _, cb -> cb(Result.success(off)) }
        val store = FakeMessageStore()
        var result: Result<Message>? = null
        MessageService(store, notifier).send("a", "b", "hi") { result = it }
        assertTrue(result!!.isSuccess)
        assertEquals(1, store.added.size)
        assertTrue(notes.added.isEmpty())
    }

    @Test fun send_invalidMessage_doesNotNotify() {
        val notes = FakeNotificationStore()
        val notifier = NotificationService(notes) { _, cb -> cb(Result.success(null)) }
        MessageService(FakeMessageStore(), notifier).send("a", "b", "")
        assertTrue(notes.added.isEmpty())
    }

    @Test fun send_reply_clearsSendersNotificationsFromThatChat() {
        val notes = FakeNotificationStore()
        notes.added.add(Notification(recipientId = "a", relatedUserId = "b", type = NotificationType.MESSAGE))
        notes.added.add(Notification(recipientId = "a", relatedUserId = "c", type = NotificationType.MESSAGE))
        val notifier = NotificationService(notes) { _, cb -> cb(Result.success(null)) }
        MessageService(FakeMessageStore(), notifier).send("a", "b", "reply")
        assertTrue(notes.added.none { it.recipientId == "a" && it.relatedUserId == "b" })
        assertTrue(notes.added.any { it.recipientId == "a" && it.relatedUserId == "c" })
    }

    @Test fun send_toYourself_createsNoNotification() {
        val notes = FakeNotificationStore()
        val notifier = NotificationService(notes) { _, cb -> cb(Result.success(null)) }
        MessageService(FakeMessageStore(), notifier).send("a", "a", "note to self")
        assertTrue(notes.added.isEmpty())
    }
}
