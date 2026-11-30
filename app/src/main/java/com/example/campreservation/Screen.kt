/*
 * Provides a shared Compose screen contract and helpers for navigation and images.
 */
package com.example.campreservation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage


/** Base class for role screens that expose refresh behavior and Compose content. */
abstract class Screen {

    /** User role represented by the screen. */
    abstract val role: UserRole

    /** Callback used to request navigation to an app route. */
    var onNavigate: (String) -> Unit = {}

    /** Reloads the data shown by this screen. */
    abstract fun refresh()

    /** Renders the current screen state. */
    @Composable
    abstract fun Content()

    /**
     * Forwards a navigation request to the host callback.
     *
     * @param route Route to open.
     */
    fun navigate(route: String) = onNavigate(route)

    /** Callback used to request a return to role selection. */
    var onChangeRole: () -> Unit = {}

    /**
     * Renders a decorative photo with the shared picture component.
     *
     * @param url Image source, if present.
     * @param modifier Layout and appearance modifiers for the image.
     */
    @Composable
    fun ShowImage(url: String?, modifier: Modifier = Modifier) = PictureView(url, modifier)
}