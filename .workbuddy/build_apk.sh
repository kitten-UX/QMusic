#!/bin/sh
# 一次性构建脚本：工具链全部落在 /b（沙箱临时盘），只把 APK 写回工作区。
set -u
PROJ=/home/admin/文档/Code/QMusic
B=/b
APK_OUT="$PROJ/QuantMusic-0.15beta.apk"
LOG=$B/build.log

mkdir -p $B
: > $LOG

cleanup() {
  cd "$PROJ" 2>/dev/null || return
  find . -maxdepth 1 -name build -type l -delete 2>/dev/null
  find app -maxdepth 1 -name build -type l -delete 2>/dev/null
  cp "$LOG" "$PROJ/.workbuddy/build.log" 2>/dev/null
}
trap cleanup EXIT

step() { echo "===== $1 ====="; echo "===== $1 =====" >>$LOG; }

step "1/6 JDK"
if [ ! -x $B/jdk/bin/java ]; then
  curl -fsSL --retry 3 -o $B/jdk.tar.gz \
    https://cdn.azul.com/zulu/bin/zulu17.54.21-ca-jdk17.0.13-linux_x64.tar.gz >>$LOG 2>&1 || { echo "JDK download failed"; exit 11; }
  mkdir -p $B/jdk
  tar xzf $B/jdk.tar.gz -C $B/jdk --strip-components=1 || { echo "JDK extract failed"; exit 11; }
fi
export JAVA_HOME=$B/jdk
export PATH=$JAVA_HOME/bin:$PATH
java -version 2>&1 | head -2

step "2/6 Gradle"
if [ ! -x $B/gradle/bin/gradle ]; then
  curl -fsSL --retry 3 -o $B/gradle.zip \
    https://mirrors.cloud.tencent.com/gradle/gradle-8.11.1-bin.zip >>$LOG 2>&1 || { echo "Gradle download failed"; exit 12; }
  mkdir -p $B/gx
  ( cd $B/gx && jar xf $B/gradle.zip ) || { echo "Gradle extract failed"; exit 12; }
  mv $B/gx/gradle-8.11.1 $B/gradle
  # jar 解压不保留可执行位
  chmod -R +x $B/gradle/bin
fi
$B/gradle/bin/gradle --version 2>&1 | sed -n '1,6p' || { echo "gradle launcher failed"; exit 12; }

step "3/6 Android SDK"
if [ ! -d $B/sdk/platforms/android-35 ]; then
  curl -fsSL --retry 3 -o $B/cmdline.zip \
    https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip >>$LOG 2>&1 || { echo "cmdline-tools download failed"; exit 13; }
  mkdir -p $B/sdk/cmdline-tools $B/cx
  ( cd $B/cx && jar xf $B/cmdline.zip ) || { echo "cmdline extract failed"; exit 13; }
  mv $B/cx/cmdline-tools $B/sdk/cmdline-tools/latest
  chmod +x $B/sdk/cmdline-tools/latest/bin/* 2>/dev/null
  yes | $B/sdk/cmdline-tools/latest/bin/sdkmanager --sdk_root=$B/sdk --licenses >$B/lic.log 2>&1
  $B/sdk/cmdline-tools/latest/bin/sdkmanager --sdk_root=$B/sdk \
    "platforms;android-35" "build-tools;35.0.0" >>$LOG 2>&1 || {
      echo "sdkmanager failed"; tail -25 $LOG; exit 14; }
fi

step "4/6 init.gradle"
cat > $B/init.gradle <<'EOS'
beforeSettings { settings ->
    settings.pluginManagement.repositories {
        maven { url = uri('https://maven.aliyun.com/repository/gradle-plugin') }
    }
    settings.dependencyResolutionManagement.repositories {
        maven { url = uri('https://maven.aliyun.com/repository/google') }
        maven { url = uri('https://maven.aliyun.com/repository/public') }
    }
}
EOS

step "5/6 build"
cd "$PROJ" || exit 20
find . -maxdepth 1 -name build -type l -delete 2>/dev/null
find app -maxdepth 1 -name build -type l -delete 2>/dev/null
mkdir -p $B/appbuild $B/rootbuild
ln -s $B/appbuild app/build
ln -s $B/rootbuild build
export ANDROID_HOME=$B/sdk
export ANDROID_SDK_ROOT=$B/sdk
export GRADLE_USER_HOME=$B/gh
$B/gradle/bin/gradle --init-script $B/init.gradle \
  -Dorg.gradle.jvmargs="-Xmx2560m -XX:MaxMetaspaceSize=700m -Dfile.encoding=UTF-8" \
  -Dorg.gradle.parallel=false -Dorg.gradle.daemon=false -Dorg.gradle.workers.max=2 \
  -Pkotlin.compiler.execution.strategy=in-process \
  :app:assembleDebug --no-daemon --console=plain >>$LOG 2>&1
BUILD_STATUS=$?

step "6/6 result"
if [ -f app/build/outputs/apk/debug/app-debug.apk ]; then
  cp app/build/outputs/apk/debug/app-debug.apk "$APK_OUT"
  ls -lh "$APK_OUT"
  echo "APK_OK"
else
  echo "NO_APK status=$BUILD_STATUS"
fi
echo "--- errors ---"
grep -E "^e: |error:|FAILURE:|BUILD (SUCCESSFUL|FAILED)" $LOG | head -60
exit $BUILD_STATUS
