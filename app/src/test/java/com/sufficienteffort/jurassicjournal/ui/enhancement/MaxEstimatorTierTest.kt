package com.sufficienteffort.jurassicjournal.ui.enhancement

import org.junit.Assert.assertEquals
import org.junit.Test

class MaxEstimatorTierTest {
    @Test
    fun `apex with extended tiers goes to 9`() = assertEquals(9, maxEstimatorTier(isApex = true, dinoMaxTier = 9))

    @Test
    fun `apex without extended tiers stays at 5`() = assertEquals(5, maxEstimatorTier(isApex = true, dinoMaxTier = 5))

    @Test
    fun `unique setting stays at 5`() = assertEquals(5, maxEstimatorTier(isApex = false, dinoMaxTier = 9))
}
