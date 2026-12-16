package com.suhub.app

/** What the app does after a reboot, decided from the queue's statuses and free of Android types. */
data class BootPlan(
    val rearmSchedule: Boolean,
    val notifyWaiting: Boolean,
    val startNow: Boolean
)

object BootDecision {
    /** Tasks that were still waiting or running when the process ended. */
    fun unfinished(statuses: List<TaskStatus>): Int =
        statuses.count { it == TaskStatus.QUEUED || it == TaskStatus.RUNNING }

    fun atBoot(statuses: List<TaskStatus>, scheduleEnabled: Boolean, canStartNow: Boolean): BootPlan {
        val waiting = unfinished(statuses)
        val startNow = waiting > 0 && canStartNow
        return BootPlan(
            rearmSchedule = scheduleEnabled,
            notifyWaiting = waiting > 0 && !startNow,
            startNow = startNow
        )
    }

    /** When the app opens again: waiting work resumes unless the user paused the queue. */
    fun resumeOnStart(statuses: List<TaskStatus>, paused: Boolean): Boolean =
        !paused && statuses.any { it == TaskStatus.QUEUED }

    /** The scheduled-start worker runs only when the schedule is on and something is waiting. */
    fun scheduledStart(scheduleEnabled: Boolean, statuses: List<TaskStatus>): Boolean =
        scheduleEnabled && statuses.any { it == TaskStatus.QUEUED }
}
