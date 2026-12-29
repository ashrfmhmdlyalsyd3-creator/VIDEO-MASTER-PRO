set -e
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w com.videomaster.pro.test/androidx.test.runner.AndroidJUnitRunner | tee test.log
mkdir -p screens
adb pull /sdcard/Android/data/com.videomaster.pro/files/. screens/ || true
adb logcat -d | grep -E "AndroidRuntime|TransformerImpl|videomaster" | tail -80 > screens/logcat.txt || true
cp test.log screens/
