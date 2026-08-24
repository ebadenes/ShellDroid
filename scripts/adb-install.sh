#!/bin/bash
# ADB install script with persistent daemon
# Usage: ./scripts/adb-install.sh [connection_port]

set -e

PROJECT_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
APK_PATH="$PROJECT_ROOT/app/build/outputs/apk/dev/debug/app-dev-debug.apk"
ADB_VOLUME="$HOME/.adb-docker"
CONTAINER_NAME="shelldroid-adb-daemon"
DEVICE_IP="192.168.1.237"

# Default connection port
CONN_PORT="${1:-35975}"

# Create volume directory
mkdir -p "$ADB_VOLUME"

# Check if APK exists
if [ ! -f "$APK_PATH" ]; then
    echo " APK not found: $APK_PATH"
    echo "Run: ./docker-gradle.sh :app:assembleDevDebug"
    exit 1
fi

# Check if persistent ADB container is running
if ! docker ps --format '{{.Names}}' | grep -q "^${CONTAINER_NAME}$"; then
    echo " Starting persistent ADB daemon..."
    docker run -d \
        --name "$CONTAINER_NAME" \
        --network host \
        -v "$PROJECT_ROOT:/work" \
        -v "$ADB_VOLUME:/home/circleci/.android" \
        shelldroid-build:dev \
        tail -f /dev/null
fi

# Try to connect
echo "📡 Connecting to $DEVICE_IP:$CONN_PORT..."
if ! docker exec "$CONTAINER_NAME" adb connect "$DEVICE_IP:$CONN_PORT" 2>/dev/null | grep -q "connected"; then
    echo "⚠️  Connection failed. You may need to pair."
    echo ""
    echo "On your Pixel:"
    echo "1. Go to Settings → Developer options → Wireless debugging"
    echo "2. Tap 'Pair device with pairing code'"
    echo "3. Enter the pairing port and code below"
    echo ""
    read -p "Pairing port: " PAIR_PORT
    read -p "Pairing code: " PAIR_CODE
    
    echo " Pairing..."
    if ! docker exec -i "$CONTAINER_NAME" sh -c "echo $PAIR_CODE | adb pair $DEVICE_IP:$PAIR_PORT"; then
        echo "❌ Pairing failed"
        exit 1
    fi
    
    sleep 2
    
    echo " Retrying connection..."
    if ! docker exec "$CONTAINER_NAME" adb connect "$DEVICE_IP:$CONN_PORT" 2>/dev/null | grep -q "connected"; then
        echo "❌ Connection failed after pairing"
        exit 1
    fi
fi

echo "✅ Connected"
echo " Installing APK..."
docker exec "$CONTAINER_NAME" adb -s "$DEVICE_IP:$CONN_PORT" install -r /work/app/build/outputs/apk/dev/debug/app-dev-debug.apk

echo ""
echo "✅ Installation complete"
echo ""
echo "To stop the ADB daemon: docker stop $CONTAINER_NAME && docker rm $CONTAINER_NAME"
