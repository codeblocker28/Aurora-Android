#!/bin/sh
# Gradle start-up script for Aurora.
APP_HOME=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd -P) || exit
CLASSPATH=$APP_HOME/gradle/wrapper/gradle-wrapper.jar
if [ -n "$JAVA_HOME" ]; then JAVA_EXEC=$JAVA_HOME/bin/java; else JAVA_EXEC=java; fi
exec "$JAVA_EXEC" -Xmx64m -Xms64m -Dorg.gradle.appname=gradlew -classpath "$CLASSPATH" org.gradle.wrapper.GradleWrapperMain "$@"
