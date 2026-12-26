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

/** Tests that [MapViewModel.resetToDefaults] resets live state, not just the saved preferences. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MapViewModelResetTest {

    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun freshVm(): MapViewModel = MapViewModel(
        appContext = context,
        prefsRepo = PreferencesRepository(context),
        externalScope = CoroutineScope(Dispatchers.Unconfined),
    )

    @Test
    fun resetToDefaults_restoresCenterOffsetsImmediately() {
        val vm = freshVm()
        vm.updateMapCenterOffsetPortraitFraction(0.9f)
        vm.updateMapCenterOffsetLandscapeFraction(0.9f)
        vm.updateMapCenterOffsetCarFraction(0.9f)
        var carOffsetSeenByListener: Float? = null
        vm.addRefreshListener { carOffsetSeenByListener = it.mapCenterOffsetCarFraction }

        vm.resetToDefaults(MapStyle.LIBERTY) {}

        assertEquals(PrefsDefaults.MAP_CENTER_OFFSET_PORTRAIT_FRACTION, vm.mapCenterOffsetPortraitFraction, 0f)
        assertEquals(PrefsDefaults.MAP_CENTER_OFFSET_LANDSCAPE_FRACTION, vm.mapCenterOffsetLandscapeFraction, 0f)
        assertEquals(PrefsDefaults.MAP_CENTER_OFFSET_CAR_FRACTION, vm.mapCenterOffsetCarFraction, 0f)
        assertEquals(PrefsDefaults.MAP_CENTER_OFFSET_CAR_FRACTION, carOffsetSeenByListener!!, 0f)
    }
}
