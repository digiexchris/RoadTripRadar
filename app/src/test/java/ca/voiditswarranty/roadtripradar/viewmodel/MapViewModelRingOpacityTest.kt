package ca.voiditswarranty.roadtripradar.viewmodel

import androidx.test.core.app.ApplicationProvider
import ca.voiditswarranty.roadtripradar.data.PreferencesRepository
import ca.voiditswarranty.roadtripradar.model.MapStyle
import ca.voiditswarranty.roadtripradar.model.PrefsDefaults
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Tests for the range-ring opacity setting shared by the phone and car maps. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MapViewModelRingOpacityTest {

    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun freshVm(): MapViewModel = MapViewModel(
        appContext = context,
        prefsRepo = PreferencesRepository(context),
        externalScope = CoroutineScope(Dispatchers.Unconfined),
    )

    @Test
    fun updateRingOpacity_changesStateAndNotifiesCarSurface() {
        val vm = freshVm()
        var seenByListener: Float? = null
        vm.addRefreshListener { seenByListener = it.ringOpacity }

        vm.updateRingOpacity(0.3f)

        assertEquals(0.3f, vm.ringOpacity, 0f)
        assertEquals(0.3f, seenByListener!!, 0f)
    }

    @Test
    fun saveRingOpacity_persistsAcrossViewModels() {
        freshVm().apply {
            updateRingOpacity(0f)
            saveRingOpacity()
        }

        assertEquals(0f, freshVm().ringOpacity, 0f)
    }

    @Test
    fun resetToDefaults_restoresRingOpacity() {
        val vm = freshVm()
        vm.updateRingOpacity(0f)
        vm.saveRingOpacity()

        vm.resetToDefaults(MapStyle.LIBERTY) {}

        assertEquals(PrefsDefaults.RING_OPACITY, vm.ringOpacity, 0f)
    }
}
