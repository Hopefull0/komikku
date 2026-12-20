package eu.kanade.tachiyomi.data.library

import android.app.Notification
import android.content.Context
import androidx.core.app.NotificationCompat
import eu.kanade.tachiyomi.core.security.SecurityPreferences
import eu.kanade.tachiyomi.data.LibraryUpdateStatus
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.util.system.cancelNotification
import eu.kanade.tachiyomi.util.system.notificationBuilder
import eu.kanade.tachiyomi.util.system.notify
import io.kotest.matchers.shouldBe
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager

class LibraryUpdateNotifierTest {

    @BeforeEach
    fun setUp() {
        mockkStatic("eu.kanade.tachiyomi.util.system.NotificationExtensionsKt")
        mockkStatic("tachiyomi.core.common.i18n.LocalizeKt")
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic("eu.kanade.tachiyomi.util.system.NotificationExtensionsKt")
        unmockkStatic("tachiyomi.core.common.i18n.LocalizeKt")
    }

    @Test
    fun `showProgressNotification updates status immediately while throttling system notifications`() = runTest {
        var now = 1_000L
        val notification = mockk<Notification>()
        val builder = mockk<NotificationCompat.Builder>(relaxed = true) {
            every { setContentTitle(any()) } returns this
            every { setStyle(any()) } returns this
            every { setProgress(any(), any(), any()) } returns this
            every { build() } returns notification
        }
        val context = mockk<Context>(relaxed = true)
        every { context.notificationBuilder(any(), any()) } returns builder
        every { context.notify(any(), any<Notification>()) } returns Unit
        every { context.cancelNotification(any()) } returns Unit
        every { context.stringResource(any(), any()) } returns "Updating"
        every { context.stringResource(any()) } returns "Komikku"

        val securityPreferences = mockk<SecurityPreferences> {
            every { hideNotificationContent.get() } returns true
        }
        val libraryUpdateStatus = mockk<LibraryUpdateStatus>(relaxed = true)
        val notifier = LibraryUpdateNotifier(
            context = context,
            securityPreferences = securityPreferences,
            sourceManager = mockk<SourceManager>(),
            libraryUpdateStatus = libraryUpdateStatus,
            clock = { now },
        )

        // First call notifies immediately
        notifier.showProgressNotification(emptyList(), current = 0, total = 10)
        // Intermediate calls within 500ms update in-app progress but skip system notification IPC
        now += 100L
        notifier.showProgressNotification(emptyList(), current = 1, total = 10)
        now += 200L
        notifier.showProgressNotification(emptyList(), current = 2, total = 10)
        // Call after >= 500ms notifies again
        now += PROGRESS_NOTIFICATION_INTERVAL_MS
        notifier.showProgressNotification(emptyList(), current = 5, total = 10)
        // Final completion call always notifies even within 500ms
        now += 50L
        notifier.showProgressNotification(emptyList(), current = 10, total = 10)

        coVerify(exactly = 5) { libraryUpdateStatus.updateProgress(any()) }
        verify(exactly = 3) { context.notify(Notifications.ID_LIBRARY_PROGRESS, notification) }

        // Cancel resets throttle timer so a subsequent run notifies immediately again
        notifier.cancelProgressNotification()
        now += 10L
        notifier.showProgressNotification(listOf(mockk<Manga>(relaxed = true)), current = 0, total = 10)
        verify(exactly = 4) { context.notify(Notifications.ID_LIBRARY_PROGRESS, notification) }
        (now > 1_000L) shouldBe true
    }
}
