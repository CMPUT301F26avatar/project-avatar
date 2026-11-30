/*
 * Tests in-app notification delivery with an in-memory store and a stub profile lookup.
 */
package com.example.campreservation

import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertTrue
import org.junit.Test

/** Groups notification delivery tests and their in-memory store. */
class NotificationServiceTest {
    /** In-memory store that captures notifications written by the service. */
    class FakeNotificationStore : NotificationStore {
        val added = mutableListOf<Notification>()
        override fun add(notification: Notification, onDone: (Result<Unit>) -> Unit) {
            added.add(notification); onDone(Result.success(Unit))
        }
        override fun forRecipient(recipientId: String, callback: (Result<List<Notification>>) -> Unit) =
            callback(Result.success(added.filter { it.recipientId == recipientId }))
        override fun markRead(notificationId: String, onDone: (Result<Unit>) -> Unit) = onDone(Result.success(Unit))
    }

    /** Groups notification delivery tests and their in-memory store. */
    class NotificationServiceTest {

        private fun service(store: NotificationStore, lookup: Result<Profile?>) =
            NotificationService(store) { _, cb -> cb(lookup) }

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

        @Test
        fun sendTest_usesTestType() {
            val store = FakeNotificationStore()
            service(store, Result.success(null)).sendTest("u1")
            assertEquals("TEST", store.added[0].type)
        }
    }
}