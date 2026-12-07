package com.sufficienteffort.jurassicjournal.ui.enhancement

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.sufficienteffort.jurassicjournal.data.game.dao.DinoDao
import com.sufficienteffort.jurassicjournal.data.game.dao.EnhancementDao
import com.sufficienteffort.jurassicjournal.data.game.entity.Dino
import com.sufficienteffort.jurassicjournal.data.model.Rarity
import com.sufficienteffort.jurassicjournal.ui.navigation.Screen
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Tier cap for dinos without extended enhancements. */
const val BASE_ENHANCEMENT_TIER = 5
private const val EXTENDED_APEX_TIER = 9

/**
 * Highest tier the estimator allows. Driven by the dino's own tiers in the game DB, so it
 * matches the rows on the detail screen. Costs above [BASE_ENHANCEMENT_TIER] are only
 * known for Apex.
 */
fun maxEstimatorTier(isApex: Boolean, dinoMaxTier: Int): Int =
    if (isApex) dinoMaxTier.coerceIn(BASE_ENHANCEMENT_TIER, EXTENDED_APEX_TIER)
    else BASE_ENHANCEMENT_TIER

data class EnhancementEstimatorUiState(
    val isLoading: Boolean = true,
    val dino: Dino? = null,
    val isApex: Boolean = false,
    val current: Int = 0,
    val target: Int = 1,
    val dinoMaxTier: Int = BASE_ENHANCEMENT_TIER,
    val maxTier: Int = BASE_ENHANCEMENT_TIER,
    val result: EnhancementCostResult = EnhancementCostResult(),
)

data class EnhancementCostResult(
    val bronze: Int = 0,
    val silver: Int = 0,
    val gold: Int = 0,
    val coins: Int = 0,
    val dna: Int = 0,
)

@HiltViewModel
class EnhancementEstimatorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val dinoDao: DinoDao,
    private val enhancementDao: EnhancementDao,
) : ViewModel() {

    private val route = savedStateHandle.toRoute<Screen.EnhancementEstimator>()
    private val dinoId: Long = route.dinoId
    private val initialEnhancement: Int = route.currentEnhancement

    private val _uiState = MutableStateFlow(EnhancementEstimatorUiState())
    val uiState: StateFlow<EnhancementEstimatorUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val dino = dinoDao.getById(dinoId) ?: return@launch
            val isApex = dino.rarity == Rarity.APEX
            val dinoMaxTier = enhancementDao.getForDino(dinoId)
                .maxOfOrNull { it.enhancementTier } ?: BASE_ENHANCEMENT_TIER
            val maxTier = maxEstimatorTier(isApex, dinoMaxTier)
            val current = initialEnhancement.coerceIn(0, maxTier - 1)
            val target = current + 1
            _uiState.update {
                it.copy(
                    isLoading = false,
                    dino = dino,
                    isApex = isApex,
                    current = current,
                    target = target,
                    dinoMaxTier = dinoMaxTier,
                    maxTier = maxTier,
                    result = computeCost(isApex, current, target),
                )
            }
        }
    }

    fun setIsApex(apex: Boolean) = updateAndCompute { state ->
        val maxTier = maxEstimatorTier(apex, state.dinoMaxTier)
        val current = state.current.coerceAtMost(maxTier - 1)
        val target = state.target.coerceIn(current + 1, maxTier)
        state.copy(isApex = apex, maxTier = maxTier, current = current, target = target)
    }

    fun setCurrent(value: Int) = updateAndCompute { state ->
        val clamped = value.coerceIn(0, state.maxTier - 1)
        val newTarget = maxOf(state.target, clamped + 1).coerceIn(1, state.maxTier)
        state.copy(current = clamped, target = newTarget)
    }

    fun setTarget(value: Int) = updateAndCompute { state ->
        state.copy(target = value.coerceIn(state.current + 1, state.maxTier))
    }

    private fun updateAndCompute(transform: (EnhancementEstimatorUiState) -> EnhancementEstimatorUiState) {
        _uiState.update { state ->
            val next = transform(state)
            next.copy(result = computeCost(next.isApex, next.current, next.target))
        }
    }

    private fun computeCost(isApex: Boolean, current: Int, target: Int): EnhancementCostResult {
        val costs = if (isApex) APEX_COSTS else UNIQUE_COSTS
        var bronze = 0; var silver = 0; var gold = 0; var coins = 0; var dna = 0
        for (tier in (current + 1)..target) {
            val c = costs[tier - 1]
            bronze += c.bronze; silver += c.silver; gold += c.gold
            coins += c.coins; dna += c.dna
        }
        return EnhancementCostResult(bronze, silver, gold, coins, dna)
    }

    private data class TierCost(val bronze: Int, val silver: Int, val gold: Int, val coins: Int, val dna: Int)

    companion object {
        // Per-tier catalyst/coin/DNA costs. The game DB's catalyst tables exist but
        // are unpopulated; these hardcoded tables are the source of truth for now.
        private val UNIQUE_COSTS = listOf(
            TierCost(bronze = 360,  silver = 0,    gold = 0,    coins = 100_000, dna = 200),
            TierCost(bronze = 1620, silver = 270,  gold = 0,    coins = 150_000, dna = 250),
            TierCost(bronze = 1080, silver = 1620, gold = 0,    coins = 200_000, dna = 300),
            TierCost(bronze = 0,    silver = 3240, gold = 0,    coins = 250_000, dna = 400),
            TierCost(bronze = 0,    silver = 0,    gold = 2000, coins = 350_000, dna = 500),
        )
        private val APEX_COSTS = listOf(
            TierCost(bronze = 360,  silver = 0,    gold = 0,    coins = 150_000, dna = 100),
            TierCost(bronze = 1300, silver = 430,  gold = 0,    coins = 200_000, dna = 150),
            TierCost(bronze = 1080, silver = 1620, gold = 0,    coins = 250_000, dna = 200),
            TierCost(bronze = 0,    silver = 1940, gold = 650,  coins = 300_000, dna = 250),
            TierCost(bronze = 0,    silver = 1020, gold = 1540, coins = 400_000, dna = 300),
            TierCost(bronze = 920,  silver = 1680, gold = 730,  coins = 400_000, dna = 350),
            TierCost(bronze = 920,  silver = 1680, gold = 730,  coins = 450_000, dna = 400),
            TierCost(bronze = 1100, silver = 2010, gold = 880,  coins = 500_000, dna = 450),
            TierCost(bronze = 1100, silver = 2010, gold = 880,  coins = 550_000, dna = 500),
        )
    }
}
