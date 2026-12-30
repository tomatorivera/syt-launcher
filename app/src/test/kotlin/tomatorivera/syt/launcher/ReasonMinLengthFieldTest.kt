package tomatorivera.syt.launcher

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.data.ReasonDao
import tomatorivera.syt.launcher.data.ReasonRepository
import tomatorivera.syt.launcher.data.SytDatabase

/**
 * The database tells a collector about a change some time later, and may skip a value that is gone by then. Here each
 * read of the minimum says what the test tells it to, when it tells it to.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class ReasonMinLengthFieldTest {
    private val app = ApplicationProvider.getApplicationContext<TestSytApplication>()
    private val reads = CopyOnWriteArrayList<Channel<Int?>>()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Test
    fun anUndoRightAfterSavingIsShownEvenIfTheSavedValueWasNeverObserved() {
        val stored = SytDatabase.open(app).reasonDao()
        val dao = object : ReasonDao by stored {
            override fun observeMinLength(): Flow<Int?> = flow {
                val read = Channel<Int?>(Channel.UNLIMITED).also(reads::add)
                for (value in read) emit(value)
            }
        }
        var saved = false
        val viewModel = ReasonPromptsViewModel(
            ReasonRepository(dao),
            app.installedApps,
            app.configChanges,
            announce = { saved = true },
        )
        idle()
        reads.single().trySend(50)
        idle()
        assertEquals("50", viewModel.minLengthText)

        viewModel.onMinLengthTextChange("80")
        viewModel.saveMinLength()
        awaitUntil("the minimum to be saved") {
            idle()
            saved
        }
        // A read the save may have started on its own answers with what it saved.
        reads.drop(1).forEach { it.trySend(80) }
        idle()
        // The undo: whoever is still reading hears of the value of before, without having heard of the saved one.
        reads.forEach { it.trySend(50) }
        idle()

        assertEquals("50", viewModel.minLengthText)
    }
}
