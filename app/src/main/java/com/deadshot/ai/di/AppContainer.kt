package com.deadshot.ai.di

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.room.Room
import com.deadshot.ai.core.brain.LocalCommandParser
import com.deadshot.ai.core.capability.CapabilityDescriptor
import com.deadshot.ai.core.capability.CapabilityRegistry
import com.deadshot.ai.core.capability.OfflineBehavior
import com.deadshot.ai.core.capability.RiskLevel
import com.deadshot.ai.core.capability.SentinelPolicyGateway
import com.deadshot.ai.core.data.ChatRepository
import com.deadshot.ai.core.data.DeadshotDatabase
import com.deadshot.ai.core.data.LocalNoteRepository
import com.deadshot.ai.core.execution.ExecutionController
import com.deadshot.ai.core.network.ConnectivityMonitor
import com.deadshot.ai.core.security.ApiKeyVault
import com.deadshot.ai.ui.ChatViewModel
import com.deadshot.ai.ui.ProviderSettingsViewModel

class AppContainer(context: Context) {
    private val database = Room.databaseBuilder(
        context.applicationContext, DeadshotDatabase::class.java, "deadshot-local.db"
    ).build()

    val connectivityMonitor = ConnectivityMonitor(context.applicationContext)
    val apiKeyVault = ApiKeyVault(context.applicationContext)
    private val chats = ChatRepository(database.messages())
    private val notes = LocalNoteRepository(database.notes())

    private val registry = CapabilityRegistry(
        listOf(CapabilityDescriptor(
            "notes.create", "Create local note",
            OfflineBehavior.FULL_LOCAL, RiskLevel.LOW, false
        ))
    )
    private val execution = ExecutionController(
        LocalCommandParser(), registry, SentinelPolicyGateway(), notes, database.receipts()
    )

    val chatFactory = factory { ChatViewModel(chats, execution, connectivityMonitor) }
    val settingsFactory = factory { ProviderSettingsViewModel(apiKeyVault) }

    private fun <T : ViewModel> factory(createViewModel: () -> T): ViewModelProvider.Factory =
        object : ViewModelProvider.Factory {
            override fun <VM : ViewModel> create(modelClass: Class<VM>): VM {
                val instance = createViewModel()
                require(modelClass.isInstance(instance)) { "Unexpected ViewModel class." }
                @Suppress("UNCHECKED_CAST")
                return instance as VM
            }
        }
}
