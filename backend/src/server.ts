
import express from 'express';
import http from 'http';
import { WebSocketServer, WebSocket } from 'ws';
import { handleConnection } from './signaling';

const app = express();
const server = http.createServer(app);
const wss = new WebSocketServer({ server, path: '/ws' });

app.get('/health', (req, res) => {
    res.send('OK');
});

// Invite link handler (placeholder)
app.get('/i/:token', (req, res) => {
    // In a real app, this would redirect to deep link or app store
    const token = req.params.token;
    res.send(`
        <html>
            <body>
                <h1>Voice Dialer Invite</h1>
                <p>Click <a href="voicedialer://invite?token=${token}">here</a> to accept invite.</p>
                <p>Or install the app first.</p>
            </body>
        </html>
    `);
});

wss.on('connection', (ws: WebSocket, req) => {
    handleConnection(ws, req);
});

const PORT = process.env.PORT || 8080;

server.listen(PORT, () => {
    console.log(`Server started on port ${PORT}`);
});
