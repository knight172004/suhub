package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BootLogicTest {

    @Test
    fun unfinishedCountsQueuedAndRunningOnly() {
        val statuses = listOf(
            TaskStatus.QUEUED,
            TaskStatus.RUNNING,
            TaskStatus.DONE,
            TaskStatus.FAILED,
            TaskStatus.CANCELLED,
            TaskStatus.QUEUED
        )
        assertEquals(3, BootDecision.unfinished(statuses))
        assertEquals(0, BootDecision.unfinished(listOf(TaskStatus.DONE, TaskStatus.FAILED)))
    }

    @Test
    fun bootNotifiesWhenWorkIsWaitingAndNothingCanStart() {
        val plan = BootDecision.atBoot(
            statuses = listOf(TaskStatus.QUEUED, TaskStatus.DONE),
            scheduleEnabled = true,
            canStartNow = false
        )
        assertTrue(plan.rearmSchedule)
        assertTrue(plan.notifyWaiting)
        assertFalse(plan.startNow)
    }

    @Test
    fun bootStartsInsteadOfNotifyingWhenItMay() {
        val plan = BootDecision.atBoot(
            statuses = listOf(TaskStatus.QUEUED),
            scheduleEnabled = false,
            canStartNow = true
        )
        assertFalse(plan.rearmSchedule)
        assertTrue(plan.startNow)
        assertFalse(plan.notifyWaiting)
    }

    @Test
    fun bootIsQuietWithNothingUnfinished() {
        val plan = BootDecision.atBoot(
            statuses = listOf(TaskStatus.DONE, TaskStatus.FAILED, TaskStatus.CANCELLED),
            scheduleEnabled = true,
            canStartNow = true
        )
        assertTrue(plan.rearmSchedule)
        assertFalse(plan.notifyWaiting)
        assertFalse(plan.startNow)
    }

    @Test
    fun bootDoesNotStartWhenNothingIsWaitingEvenIfAllowed() {
        val plan = BootDecision.atBoot(emptyList(), scheduleEnabled = false, canStartNow = true)
        assertFalse(plan.startNow)
        assertFalse(plan.notifyWaiting)
        assertFalse(plan.rearmSchedule)
    }

    @Test
    fun resumeOnStartOnlyWhenNotPaused() {
        assertTrue(BootDecision.resumeOnStart(listOf(TaskStatus.QUEUED), paused = false))
        assertFalse(BootDecision.resumeOnStart(listOf(TaskStatus.QUEUED), paused = true))
        assertFalse(BootDecision.resumeOnStart(listOf(TaskStatus.DONE, TaskStatus.FAILED), paused = false))
        assertFalse(BootDecision.resumeOnStart(emptyList(), paused = false))
    }

    @Test
    fun scheduledStartNeedsTheSwitchAndWaitingWork() {
        assertTrue(BootDecision.scheduledStart(true, listOf(TaskStatus.QUEUED)))
        assertFalse(BootDecision.scheduledStart(false, listOf(TaskStatus.QUEUED)))
        assertFalse(BootDecision.scheduledStart(true, listOf(TaskStatus.RUNNING, TaskStatus.DONE)))
        assertFalse(BootDecision.scheduledStart(true, emptyList()))
    }
}
