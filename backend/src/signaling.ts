import { WebSocket } from 'ws';
import * as admin from 'firebase-admin';
import * as path from 'path';
import * as fs from 'fs';

// Initialize Firebase
try {
    const serviceAccountPath = path.resolve(__dirname, '../service-account.json');
    admin.initializeApp({
        credential: admin.credential.cert(serviceAccountPath)
    });
    console.log("Firebase Admin initialized successfully");
} catch (e) {
    console.warn("Firebase init failed (check service-account.json):", e);
}

// Data structures
interface UserSession {
    userId: string;
    ws: WebSocket;
    fcmToken?: string;
    displayName?: string;
}

const sessions = new Map<string, UserSession>(); // userId -> Session

const PUSH_TOKENS_FILE = path.resolve(__dirname, '../../push_tokens.json');
let pushTokens = new Map<string, string>(); // userId -> FCM Token

// Load tokens on startup
try {
    if (fs.existsSync(PUSH_TOKENS_FILE)) {
        const data = JSON.parse(fs.readFileSync(PUSH_TOKENS_FILE, 'utf8'));
        pushTokens = new Map(Object.entries(data));
        console.log("Loaded", pushTokens.size, "push tokens");
    }
} catch (e) {
    console.error("Failed to load push tokens:", e);
}

function savePushTokens() {
    try {
        const obj = Object.fromEntries(pushTokens);
        fs.writeFileSync(PUSH_TOKENS_FILE, JSON.stringify(obj, null, 2));
    } catch (e) {
        console.error("Failed to save push tokens:", e);
    }
}

interface SignalingMessage {
    type: string;
    callId?: string;
    from?: string;
    to?: string;
    payload?: any;
    sdp?: string;
    candidate?: any;
    reason?: string;
    displayName?: string;
    deviceTokenFcm?: string;
}

export function handleConnection(ws: WebSocket, req: any) {
    let currentUserId: string | null = null;

    ws.on('message', async (message: string) => {
        try {
            const data: SignalingMessage = JSON.parse(message);
            console.log("Received:", data.type, "from", currentUserId || "unknown");

            switch (data.type) {
                case 'HELLO':
                    if (data.from) {
                        currentUserId = data.from;
                        const session: UserSession = {
                            userId: currentUserId,
                            ws: ws,
                            fcmToken: data.deviceTokenFcm,
                            displayName: data.displayName
                        };
                        sessions.set(currentUserId, session);
                        if (data.deviceTokenFcm) {
                            pushTokens.set(currentUserId, data.deviceTokenFcm);
                            savePushTokens();
                        }
                        send(ws, { type: 'HELLO_ACK', payload: { server: 'VoiceDialer' } });

                        // Broadcast presence if needed (skip for MVP)
                    }
                    break;

                case 'CALL_REQUEST':
                    handleCallRequest(ws, data, currentUserId);
                    break;

                case 'CALL_ACCEPT':
                case 'CALL_DECLINE':
                case 'CALL_RINGING_ACK':
                case 'ICE_CANDIDATE':
                case 'SDP_OFFER':
                case 'SDP_ANSWER':
                case 'CALL_END':
                    // Route these to the 'to' user (destination)
                    routeMessage(data);
                    break;

                default:
                    console.warn("Unknown message type:", data.type);
            }

        } catch (e) {
            console.error("Error handling message:", e);
        }
    });

    ws.on('close', () => {
        if (currentUserId) {
            sessions.delete(currentUserId);
            console.log("User disconnected:", currentUserId);
        }
    });
}

function send(ws: WebSocket, msg: any) {
    if (ws.readyState === WebSocket.OPEN) {
        ws.send(JSON.stringify(msg));
    }
}

function routeMessage(data: SignalingMessage) {
    if (!data.to) {
        console.warn("Routing failed: missing 'to' field", data.type);
        return;
    }

    const targetSession = sessions.get(data.to);
    if (targetSession) {
        console.log(`[ROUTE] ${data.type} to online user ${data.to}`);
        send(targetSession.ws, data);
    } else {
        console.log(`[ROUTE] ${data.type} to offline user ${data.to}`);
        handleOfflineTarget(data);
    }
}

async function handleOfflineTarget(data: SignalingMessage) {
    const token = pushTokens.get(data.to!);
    console.log(`[PUSH] Checking token for ${data.to}: ${token ? 'FOUND' : 'NOT FOUND'}`);

    if (!token) {
        console.warn(`[PUSH] Cannot contact ${data.to}: No token registered.`);
        return;
    }

    if (data.type === 'CALL_REQUEST') {
        console.log(`[PUSH] Sending INCOMING_CALL FCM to ${data.to}...`);
        await sendFcm(token, {
            type: 'incoming_call',
            call_id: data.callId || '',
            from_id: data.from || '',
            from_display_name: sessions.get(data.from || '')?.displayName || 'Unknown'
        });

        // Let the caller know we are trying to wake them up
        if (data.from && sessions.has(data.from) && !sessions.has(data.to!)) {
            send(sessions.get(data.from)!.ws, {
                type: 'CALL_PROCEEDING',
                callId: data.callId
            });
        }
    } else if (data.type === 'CALL_END' || data.type === 'CALL_DECLINE') {
        console.log(`[PUSH] Sending CALL_END FCM to ${data.to}...`);
        await sendFcm(token, {
            type: 'call_end',
            call_id: data.callId || ''
        });
    }
}

async function sendFcm(token: string, data: any) {
    const message: admin.messaging.Message = {
        token: token,
        data: data,
        android: {
            priority: 'high',
            ttl: 60 * 1000 // 1 minute
        }
    };
    try {
        const response = await admin.messaging().send(message);
        console.log('[PUSH] Successfully delivered to FCM:', response);
    } catch (error) {
        console.error('[PUSH] Failed to deliver to FCM:', error);
    }
}

function handleCallRequest(ws: WebSocket, data: SignalingMessage, fromUserId: string | null) {
    console.log(`[CALL_REQUEST] Handling call from ${fromUserId} to ${data.to}`);

    if (!fromUserId || !data.to) {
        console.warn(`[CALL_REQUEST] Missing fromUserId or data.to`);
        return;
    }

    // IMPORTANT: Inject the server-verified fromUserId into the message
    // so that the receiver knows who is calling (especially for Push).
    data.from = fromUserId;

    const targetSession = sessions.get(data.to);
    if (targetSession) {
        console.log(`[CALL_REQUEST] Target ${data.to} is ONLINE, sending INCOMING_CALL via WebSocket`);
        // Send directly for immediate UI response if foreground
        send(targetSession.ws, {
            type: 'INCOMING_CALL',
            callId: data.callId,
            from: fromUserId,
            displayName: sessions.get(fromUserId)?.displayName || "Unknown"
        });
    }

    // ALWAYS attempt a push if a token is available. 
    // This wakes up the app's CallService if it's in the background.
    console.log(`[CALL_REQUEST] Attempting background wake-up for ${data.to}`);
    handleOfflineTarget(data);
}
