#!/bin/sh
# Minimal Gradle wrapper launcher (the real Gradle wrapper jar is committed
# next to this script in gradle/wrapper/gradle-wrapper.jar).
APP_HOME=$(cd "$(dirname "$0")" && pwd)
JAVACMD="${JAVA_HOME:+$JAVA_HOME/bin/}java"
exec "$JAVACMD" -Xmx64m -classpath "$APP_HOME/gradle/wrapper/gradle-wrapper.jar" \
    org.gradle.wrapper.GradleWrapperMain "$@"
