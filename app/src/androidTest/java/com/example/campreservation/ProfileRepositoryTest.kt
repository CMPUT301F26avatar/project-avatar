/*
 * Exercises Firestore-backed profile repository operations in the Android instrumentation suite.
 */
package com.example.campreservation

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Tests profile and image-reference operations against Firestore. */
@RunWith(AndroidJUnit4::class)
class ProfileRepositoryTest {

    private val repo = ProfileRepository()

    // A new id for every test, so tests never touch real users' profiles
    private val testId = "test-" + UUID.randomUUID()

    private val testProfile = Profile(
        deviceId = testId,
        name = "Test Camper",
        email = "$testId@example.com"
    )

    // Runs after every test: deletes the test profile from the database
    @After
    fun cleanUp() {
        Tasks.await(Firebase.firestore.collection("profiles").document(testId).delete())
    }

    // Saves a profile and waits until Firestore is done
    private fun save(profile: Profile) {
        val done = CountDownLatch(1)
        repo.updateProfile(profile) { done.countDown() }
        done.await(10, TimeUnit.SECONDS)
    }

    // Looks up a profile and waits for the answer
    private fun find(deviceId: String): Profile? {
        val done = CountDownLatch(1)
        var found: Profile? = null
        repo.findProfile(deviceId) { result ->
            found = result.getOrNull()
            done.countDown()
        }
        done.await(10, TimeUnit.SECONDS)
        return found
    }

    @Test
    fun savedProfileCanBeFound() {
        save(testProfile)

        val found = find(testId)

        assertNotNull(found)
        assertEquals("Test Camper", found!!.name)
        assertEquals(testProfile.email, found.email)
    }

    @Test
    fun updateProfileChangesTheName() {
        save(testProfile)

        testProfile.name = "New Name"
        save(testProfile)

        assertEquals("New Name", find(testId)!!.name)
    }

    @Test
    fun unknownProfileIsNull() {
        assertNull(find("test-nobody-" + UUID.randomUUID()))
    }

    @Test
    fun profileCanBeFoundByEmail() {
        save(testProfile)

        val done = CountDownLatch(1)
        var found: Profile? = null
        repo.findProfileByEmail(testProfile.email.uppercase()) { result ->
            found = result.getOrNull()
            done.countDown()
        }
        done.await(10, TimeUnit.SECONDS)

        assertEquals(testId, found?.deviceId)
    }

    @Test
    fun removedProfileIsGone() {
        save(testProfile)

        val done = CountDownLatch(1)
        repo.removeProfile(testProfile) { done.countDown() }
        done.await(10, TimeUnit.SECONDS)

        assertNull(find(testId))
    }
}