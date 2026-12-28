# Source before building: JDK 21 and the Android SDK.
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
export JAVA_HOME="${SHOKZ_JDK:-$HOME/Android/jdk-21}"
export PATH="$ANDROID_HOME/platform-tools:$JAVA_HOME/bin:$PATH"
