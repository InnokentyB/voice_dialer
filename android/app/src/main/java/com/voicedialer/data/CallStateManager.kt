package com.voicedialer.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object CallStateManager {
    
    enum class CallState {
        IDLE,
        INCOMING,
        OUTGOING, // Not strictly used for "Answer Screen" but good to have
        IN_CALL
    }

    data class IncomingCallInfo(
        val callId: String,
        val fromId: String,
        val fromName: String?
    )

    private val _callState = MutableStateFlow(CallState.IDLE)
    val callState: StateFlow<CallState> = _callState.asStateFlow()

    private val _incomingCallInfo = MutableStateFlow<IncomingCallInfo?>(null)
    val incomingCallInfo: StateFlow<IncomingCallInfo?> = _incomingCallInfo.asStateFlow()

    fun onIncomingCall(callId: String, fromId: String, fromName: String?) {
        _incomingCallInfo.value = IncomingCallInfo(callId, fromId, fromName)
        _callState.value = CallState.INCOMING
    }

    fun onCallAccepted() {
        _callState.value = CallState.IN_CALL
        // Keep info? Maybe needed for intent?
    }

    fun onCallEnded() {
        _callState.value = CallState.IDLE
        _incomingCallInfo.value = null
    }
}
