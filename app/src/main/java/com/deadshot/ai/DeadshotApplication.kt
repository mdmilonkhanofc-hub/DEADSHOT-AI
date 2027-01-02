package com.deadshot.ai

import android.app.Application
import android.util.Log
import com.deadshot.ai.core.audio.AudioIntelligenceServiceBridge
import com.deadshot.ai.core.network.ConnectivityState
import com.deadshot.ai.di.AppContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

class DeadshotApplication : Application() {
    lateinit var container: AppContainer
        private set

    // Application-lifetime work is limited to recovery and connectivity bookkeeping.
    // It does not keep an inference model, voice engine or foreground service alive.
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.connectivityMonitor.start()
        AudioIntelligenceServiceBridge.factory = container.audioSessionFactory

        applicationScope.launch {
            val scheduler = container.ownerTaskScheduler
            try {
                val restoredPendingTasks = scheduler.reconcileMissingScheduledWork()
                val interruptedRuns = scheduler.reconcileInterruptedRunningExecutions()
                val interruptedApprovals = scheduler.reconcileInterruptedApprovalExecutions()
                val waitingTasks = scheduler.syncNetworkStatus(
                    networkAvailable = container.connectivityMonitor.state.value !=
                        ConnectivityState.OFFLINE_LOCAL
                )
                if (restoredPendingTasks > 0 || interruptedRuns > 0 ||
                    interruptedApprovals > 0 || waitingTasks > 0
                ) {
                    Log.w(
                        TAG,
                        "Startup recovery restored $restoredPendingTasks missing scheduled jobs, " +
                            "reconciled $interruptedRuns interrupted runs, $interruptedApprovals " +
                            "interrupted approvals and $waitingTasks network states."
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                // Recovery failure is visible in Logcat but must not crash app startup.
                Log.e(TAG, "Scheduled-task startup recovery failed.", failure)
            }

            container.connectivityMonitor.state.collect { state ->
                try {
                    scheduler.syncNetworkStatus(
                        networkAvailable = state != ConnectivityState.OFFLINE_LOCAL
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    Log.e(TAG, "Scheduled-task connectivity reconciliation failed.", failure)
                }
            }
        }
    }

    private companion object {
        const val TAG = "DeadshotApplication"
    }
}
