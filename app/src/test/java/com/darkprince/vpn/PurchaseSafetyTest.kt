package com.darkprince.vpn

import com.darkprince.vpn.data.api.dto.ActiveDiscountDto
import com.darkprince.vpn.data.api.dto.SubscriptionListItem
import com.darkprince.vpn.data.repo.PendingPurchase
import com.darkprince.vpn.data.repo.PeriodPrice
import com.darkprince.vpn.ui.vm.confirmedAbsent
import com.darkprince.vpn.ui.vm.currentPeriod
import com.darkprince.vpn.ui.vm.expiryMillis
import org.junit.Assert.*
import org.junit.Test

class PurchaseSafetyTest {
    private val sub = SubscriptionListItem(id = 1, tariffId = 2, endDate = "2027-01-31")
    private val order = PendingPurchase("renew", subscriptionId = 1, periodDays = 90,
        priceKopeks = 28800, missingKopeks = 28800, title = "90 дней", endDatesBefore = mapOf(1L to sub.endDate))

    @Test fun missingSnapshotNeverAuthorizesRetry() {
        assertFalse(order.copy(endDatesBefore = emptyMap()).canRetry(listOf(sub)))
        assertFalse(order.canRetry(emptyList()))
        assertFalse(order.canRetry(listOf(sub.copy(id = 2))))
        assertTrue(order.canRetry(listOf(sub)))
    }

    @Test fun changedSubscriptionDoesNotProvePayment() {
        assertFalse(order.canRetry(listOf(sub.copy(endDate = "2027-02-01"))))
        assertFalse(order.canRetry(listOf(sub.copy(endDate = null))))
    }

    @Test fun neverChargeAgainForAnExistingPurchaseOrSwitch() {
        val buy = order.copy(kind = "buy", tariffId = 2, subscriptionId = null)
        assertTrue(buy.canRetry(emptyList()))
        assertFalse(buy.canRetry(listOf(sub)))
        val switch = order.copy(kind = "switch", tariffId = 3)
        assertTrue(switch.canRetry(listOf(sub)))
        assertFalse(switch.canRetry(listOf(sub.copy(tariffId = 3))))
    }

    @Test fun retryRequiresExactPrice() {
        assertTrue(order.acceptsPrice(28800L))
        for (quote in listOf(null, 49900L, 28799L, -1L)) assertFalse(order.acceptsPrice(quote))
        assertTrue(order.copy(priceKopeks = 0).acceptsPrice(0))
    }

    @Test fun removedOrAmbiguousPeriodCannotBecomeAnotherOrder() {
        val list = listOf(PeriodPrice(30, 12300), PeriodPrice(90, 28800, highlighted = true))
        assertEquals(90, list.currentPeriod(null)?.days)
        assertEquals(30, list.currentPeriod(30)?.days)
        assertNull(list.currentPeriod(365))
        assertNull((list + list.first()).currentPeriod(30))
    }

    @Test fun serverDatesWithoutZoneUseUtc() {
        fun expiry(stamp: String) = ActiveDiscountDto(expiresAt = stamp, isActive = true, discountPercent = 20).expiryMillis()
        val end = expiry("2027-01-31T21:00:00Z")
        assertNotNull(end)
        assertEquals(end,expiry("2027-02-01T00:00:00+03:00"))
        assertEquals(end,expiry("2027-01-31T21:00:00"))
        assertEquals(end,expiry("2027-01-31 21:00:00"))
    }

    @Test fun offlineAndGuestProfilesSurviveMissingStatus() {
        assertTrue(confirmedAbsent(0, true, false))
        assertFalse(confirmedAbsent(0, true, true))
        assertFalse(confirmedAbsent(null, true, false))
        assertFalse(confirmedAbsent(0, false, false))
        assertFalse(confirmedAbsent(1, true, false))
    }
}
