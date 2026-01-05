#!/bin/bash
echo "=== Watching backend logs for push notifications ==="
echo "Looking for disconnections and PUSH events..."
echo ""
tail -f server_error.log | grep --line-buffered -E "disconnected|PUSH|ROUTE.*CALL_REQUEST"
