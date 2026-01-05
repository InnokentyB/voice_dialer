#!/bin/bash
set -e

# Setup Env
if [ -d "/opt/homebrew/opt/openjdk@17" ]; then
    export JAVA_HOME="/opt/homebrew/opt/openjdk@17"
elif [ -d "/usr/local/opt/openjdk@17" ]; then
    export JAVA_HOME="/usr/local/opt/openjdk@17"
else
    export JAVA_HOME=$(/usr/libexec/java_home -v 17 || true)
fi

if [ -n "$JAVA_HOME" ]; then
    export PATH=$JAVA_HOME/bin:$PATH
else
    echo "ERROR: JAVA_HOME could not be set."
    exit 1
fi

export ANDROID_HOME=$PWD/android-sdk

# Bootstrap Gradle Wrapper 8.4 (safe method)
echo "Bootstrapping Gradle Wrapper 8.4..."
mkdir -p temp_wrapper
cd temp_wrapper
touch build.gradle
gradle wrapper --gradle-version 8.4
cd ..

# Copy wrapper to android project
cp -r temp_wrapper/gradle android/
cp temp_wrapper/gradlew android/
cp temp_wrapper/gradlew.bat android/
# Create local.properties
# Create local.properties
echo "sdk.dir=$ANDROID_HOME" > android/local.properties

# Create gradle.properties
echo "android.useAndroidX=true" > android/gradle.properties
echo "android.enableJetifier=true" >> android/gradle.properties
# Increase memory for build
echo "org.gradle.jvmargs=-Xmx2048m" >> android/gradle.properties
rm -rf temp_wrapper

# Build
echo "Building APK with Wrapper..."
cd android
chmod +x gradlew

# Stop any previous daemons
./gradlew --stop

# Check version
./gradlew -v

./gradlew clean assembleDebug --no-daemon --stacktrace

echo "Build Complete!"
echo "APK Location: android/app/build/outputs/apk/debug/app-debug.apk"
