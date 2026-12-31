package com.darkprince.vpn

import com.darkprince.vpn.data.api.dto.ActiveDiscountDto
import com.darkprince.vpn.data.api.dto.SubscriptionListItem
import com.darkprince.vpn.data.repo.PeriodPrice
import com.darkprince.vpn.data.repo.TariffOffer
import com.darkprince.vpn.ui.vm.OwnedSubscription
import com.darkprince.vpn.ui.vm.PlansUiState
import com.darkprince.vpn.ui.vm.currentPeriod
import com.darkprince.vpn.ui.vm.purchasePrices
import org.junit.Assert.*
import org.junit.Test

class PlanPriceTest {
    private val tariff = TariffOffer(1, "Test", null,
        listOf(PeriodPrice(30, 10001), PeriodPrice(90, 24000)), null, null)
    private val discount = ActiveDiscountDto(discountPercent = 20, isActive = true)

    @Test fun discountIsAppliedOnceAndSelectionUsesFreshPrice() {
        val state = PlansUiState(tariffs = listOf(tariff), discount = discount)
        repeat(2) {
            assertEquals(8001L, state.offers.single().periods.first().priceKopeks)
            assertEquals(19200L, state.offers.single().periods.currentPeriod(90)?.priceKopeks)
        }
        assertEquals(24000L, state.copy(discount = null).offers.single().periods.currentPeriod(90)?.priceKopeks)
    }

    @Test fun expiredInactiveAndFree() {
        assertEquals(tariff, tariff.purchasePrices(discount.copy(expiresAt = "2021-01-01T00:00:00Z")))
        assertEquals(tariff, tariff.purchasePrices(discount.copy(isActive = false)))
        assertEquals(0L, tariff.purchasePrices(discount.copy(discountPercent = 100)).periods.first().priceKopeks)
    }

    @Test fun renewalAlreadyIncludesDiscount() {
        val card = OwnedSubscription(SubscriptionListItem(id = 3, tariffId = 1),
            tariff.purchasePrices(discount), renewalOptions = listOf(PeriodPrice(30, 8900)))
        assertEquals(8900L, card.periods.currentPeriod(30)?.priceKopeks)
        assertTrue(card.copy(renewalOptions = emptyList()).periods.isEmpty())
    }

    @Test fun dailyDiscountIsForFirstChargeOnly() {
        val day = tariff.copy(periods = listOf(PeriodPrice(1, 1500, daily = true)))
            .purchasePrices(discount).periods.single()
        assertEquals(1200L, day.priceKopeks)
        assertEquals(1500L, day.regularPriceKopeks)
    }
}
