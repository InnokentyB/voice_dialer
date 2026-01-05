package com.voicedialer.webrtc

import android.content.Context
import android.util.Log
import com.voicedialer.data.SignalingClient
import com.voicedialer.data.SignalingMessage
import org.webrtc.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class WebRtcClient(
    private val context: Context,
    private val signalingClient: SignalingClient
) {
    private val rootEglBase: EglBase = EglBase.create()
    private var peerConnectionFactory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    
    private var localAudioTrack: AudioTrack? = null

    private val iceServers = listOf(
        PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
        // Add TURN servers here from config
    )

    private var currentCallId: String? = null
    private var remoteUserId: String? = null

    private val _iceConnectionState = MutableStateFlow(PeerConnection.IceConnectionState.NEW)
    val iceConnectionState = _iceConnectionState.asStateFlow()

    init {
        initPeerConnectionFactory()
    }

    private fun initPeerConnectionFactory() {
        val options = PeerConnectionFactory.InitializationOptions.builder(context)
            .setEnableInternalTracer(true)
            .setFieldTrials("WebRTC-H264HighProfile/Enabled/")
            .createInitializationOptions()
        PeerConnectionFactory.initialize(options)

        peerConnectionFactory = PeerConnectionFactory.builder()
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(rootEglBase.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(rootEglBase.eglBaseContext))
            .setOptions(PeerConnectionFactory.Options())
            .createPeerConnectionFactory()
    }

    private fun createPeerConnection(observer: PeerConnection.Observer): PeerConnection? {
        return peerConnectionFactory?.createPeerConnection(iceServers, observer)
    }

    fun startCall(toUserId: String) {
        // Just send the request, don't create offer yet
        // Offer will be created in onCallAccepted() when we receive CALL_ACCEPT
        sendCallRequest(toUserId)
    }
    
    // Correct Flow as per plan spec:
    fun sendCallRequest(toUserId: String) {
        val callId = java.util.UUID.randomUUID().toString()
        currentCallId = callId
        remoteUserId = toUserId
        
        signalingClient.send(SignalingMessage(
            type = "CALL_REQUEST",
            callId = callId,
            to = toUserId
        ))
    }
    
    fun acceptCall(callId: String, fromUserId: String) {
        currentCallId = callId
        remoteUserId = fromUserId
        
        setupPeerConnection()
        
        signalingClient.send(SignalingMessage(
            type = "CALL_ACCEPT",
            callId = callId,
            to = fromUserId
        ))
    }
    
    fun onCallAccepted() {
        // Called when CALLEE sends ACCEPT, and CALLER receives it.
        // CALLER creates OFFER
        setupPeerConnection()
        peerConnection?.createOffer(object : SdpObserverImpl() {
            override fun onCreateSuccess(sdp: SessionDescription) {
                super.onCreateSuccess(sdp)
                peerConnection?.setLocalDescription(object : SdpObserverImpl() {}, sdp)
                signalingClient.send(SignalingMessage(
                    type = "SDP_OFFER",
                    callId = currentCallId,
                    to = remoteUserId,
                    sdp = sdp.description
                ))
            }
        }, MediaConstraints())
    }

    fun onOfferReceived(sdpString: String) {
        // Callee receives OFFER
        if (peerConnection == null) setupPeerConnection() // Should exist if accepted
        
        peerConnection?.setRemoteDescription(object : SdpObserverImpl() {}, SessionDescription(SessionDescription.Type.OFFER, sdpString))
        peerConnection?.createAnswer(object : SdpObserverImpl() {
            override fun onCreateSuccess(sdp: SessionDescription) {
                super.onCreateSuccess(sdp)
                peerConnection?.setLocalDescription(object : SdpObserverImpl() {}, sdp)
                signalingClient.send(SignalingMessage(
                    type = "SDP_ANSWER",
                    callId = currentCallId,
                    to = remoteUserId,
                    sdp = sdp.description
                ))
            }
        }, MediaConstraints())
    }
    
    fun onAnswerReceived(sdpString: String) {
        peerConnection?.setRemoteDescription(object : SdpObserverImpl() {}, SessionDescription(SessionDescription.Type.ANSWER, sdpString))
    }
    
    fun onIceCandidateReceived(candidateMap: Map<String, Any>) {
        val candidate = IceCandidate(
            candidateMap["sdpMid"] as String,
            (candidateMap["sdpMLineIndex"] as Number).toInt(), 
            candidateMap["candidate"] as String
        )
        peerConnection?.addIceCandidate(candidate)
    }

    private fun setupPeerConnection() {
        if (peerConnection != null) return
        
        peerConnection = createPeerConnection(object : PeerConnectionObserverImpl() {
            override fun onIceCandidate(candidate: IceCandidate) {
                super.onIceCandidate(candidate)
                val map = mapOf(
                    "sdpMid" to candidate.sdpMid,
                    "sdpMLineIndex" to candidate.sdpMLineIndex,
                    "candidate" to candidate.sdp
                )
                signalingClient.send(SignalingMessage(
                    type = "ICE_CANDIDATE",
                    callId = currentCallId,
                    to = remoteUserId,
                    candidate = map
                ))
            }

            override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState) {
                super.onIceConnectionChange(newState)
                Log.d("WebRtcClient", "ICE State: $newState")
                _iceConnectionState.value = newState
            }
            
            override fun onAddStream(stream: MediaStream) {
                super.onAddStream(stream)
                Log.d("WebRtcClient", "Stream added, audio tracks: ${stream.audioTracks.size}")
                // In audio-only, we might just play it via Android AudioManager automatically if tracks are enabled?
                // Actually need to ensure audio output is routed.
            }
        })
        
        // Add Local Audio
        val audioSource = peerConnectionFactory?.createAudioSource(MediaConstraints())
        localAudioTrack = peerConnectionFactory?.createAudioTrack("101", audioSource)
        
        val stream = peerConnectionFactory?.createLocalMediaStream("102")
        stream?.addTrack(localAudioTrack)
        peerConnection?.addStream(stream)
    }

    fun endCall() {
        currentCallId?.let {
            signalingClient.send(SignalingMessage(
                type = "CALL_END",
                callId = it,
                to = remoteUserId
            ))
        }
        closePeerConnection()
    }
    
    fun onRemoteHangup() {
        closePeerConnection()
    }
    
    private fun closePeerConnection() {
        peerConnection?.close()
        peerConnection = null
        currentCallId = null
        remoteUserId = null
        localAudioTrack = null
        _iceConnectionState.value = PeerConnection.IceConnectionState.NEW
    }

    // Observers
    open class SdpObserverImpl : SdpObserver {
        override fun onCreateSuccess(p0: SessionDescription) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(p0: String?) { Log.e("SdpObserver", "Create Failure: $p0") }
        override fun onSetFailure(p0: String?) { Log.e("SdpObserver", "Set Failure: $p0") }
    }

    open class PeerConnectionObserverImpl : PeerConnection.Observer {
        override fun onSignalingChange(p0: PeerConnection.SignalingState?) {}
        override fun onIceConnectionChange(p0: PeerConnection.IceConnectionState) {}
        override fun onIceConnectionReceivingChange(p0: Boolean) {}
        override fun onIceGatheringChange(p0: PeerConnection.IceGatheringState?) {}
        override fun onIceCandidate(p0: IceCandidate) {}
        override fun onIceCandidatesRemoved(p0: Array<out IceCandidate>?) {}
        override fun onAddStream(p0: MediaStream) {}
        override fun onRemoveStream(p0: MediaStream) {}
        override fun onDataChannel(p0: DataChannel?) {}
        override fun onRenegotiationNeeded() {}
        override fun onAddTrack(p0: RtpReceiver?, p1: Array<out MediaStream>?) {}
    }
}
