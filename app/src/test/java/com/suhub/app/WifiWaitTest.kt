package com.suhub.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiWaitTest {

    @Test
    fun gateResumesOnceOnWifiOnly() {
        val gate = WifiGate()
        assertTrue(gate.offer(onWifi = true))
        assertTrue(gate.hasResumed())
        assertFalse(gate.offer(onWifi = true))
        assertFalse(gate.offer(onWifi = true))
    }

    @Test
    fun gateIgnoresCallbacksUntilWifiArrives() {
        val gate = WifiGate()
        assertFalse(gate.offer(onWifi = false))
        assertFalse(gate.offer(onWifi = false))
        assertFalse(gate.hasResumed())
        assertTrue(gate.offer(onWifi = true))
        assertFalse(gate.offer(onWifi = true))
    }

    @Test
    fun shouldWaitOnlyWhenWifiOnlyIsOnAndLinkIsNotWifiAndWorkIsQueued() {
        assertTrue(WifiRule.shouldWait(wifiOnly = true, onWifi = false, queued = 2))
        assertFalse(WifiRule.shouldWait(wifiOnly = false, onWifi = false, queued = 2))
        assertFalse(WifiRule.shouldWait(wifiOnly = true, onWifi = true, queued = 2))
        assertFalse(WifiRule.shouldWait(wifiOnly = true, onWifi = false, queued = 0))
    }
}
