#!/bin/bash
set -e
JAVA=/home/user/build_apk/jdk-17.0.21.1+2
BT=/home/user/build_apk/sdk/android-14
JAR=/home/user/build_apk/sdk/android-34/android.jar
cd /home/user/build_apk/proj
rm -rf build/gen build/classes build/dex build/base.apk build/aligned.apk build/nwp_signed.apk build/res.zip build/unsigned.apk
mkdir -p build/gen build/classes build/dex
$BT/aapt2 compile --dir res -o build/res.zip
$BT/aapt2 link -o build/base.apk -I $JAR --manifest AndroidManifest.xml -R build/res.zip --java build/gen --auto-add-overlay -A assets
$JAVA/bin/javac -source 8 -target 8 -nowarn -bootclasspath $JAR -cp $JAR -d build/classes build/gen/com/nwp/datamanage/R.java src/com/nwp/datamanage/MainActivity.java src/com/nwp/datamanage/ShareProvider.java src/com/nwp/datamanage/UpdateProvider.java src/com/nwp/datamanage/AutoInstallService.java
$JAVA/bin/java -cp $BT/lib/d8.jar com.android.tools.r8.D8 --min-api 21 --lib $JAR --output build/dex $(find build/classes -name '*.class')
cd build
cp base.apk unsigned.apk
zip -q -j unsigned.apk dex/classes.dex
$BT/zipalign -f 4 unsigned.apk aligned.apk
$BT/apksigner sign --ks nwp.jks --ks-key-alias nwp --ks-pass pass:nwp123456 --key-pass pass:nwp123456 --out nwp_signed.apk aligned.apk
$BT/apksigner verify --print-certs nwp_signed.apk | head -5
ls -l nwp_signed.apk
