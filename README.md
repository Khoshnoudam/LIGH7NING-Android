# PattNG

v2rayNG fork for Iranians

**تغییرات v2rayNG:**

* اضافه شدن cipherSuites و فینگرپرینت unsafe در تنظیمات و شیرلینک.

* اضافه شدن هسته‌ی aether

**تغییرات Xray-core:**

* امکان اتصال به کانفیگ‌های غیر رمزنگاری شده برای آدرس‌های عمومی در VLESS و TROJAN

## حمایت

اگر کارهای بنده باعث دسترسی شما به اینترنت آزاد شده است ممنون میشم حمایتی هم از اینجانب انجام دهید

`USDT (BEP20)`: 0x76a768B53Ca77B43086946315f0BDF21156bF424

`USDT (TRC20)`: TU5gKvKqcXPn8itp1DouBCwcqGHMemBm8o

`TON (TON)`: UQAc-mZB3y7uxWHKiMmq0ORZEYgycWDWZ4V1k73HsXvTJx-i

@patterniha

## Lightning Android fork

Lightning uses PattNG source revision [`8d1e399`](https://github.com/patterniha/PattNG/commit/8d1e39937c1dfae843277ce0feca7bf96faf702a). Both apps can be installed together. Lightning has the Android application ID `com.ligh7ning.pattngbase` (the F-Droid flavor adds `.fdroid`). The original PattNG and v2rayNG credits and the [GPL-3.0 license](LICENSE) apply to this fork.

For the APK, [GitHub Actions](.github/workflows/build.yml) builds the Android project from this branch and packages the native binaries from the signed [PattNG 2.4.1-P76 release](https://github.com/patterniha/PattNG/releases/tag/2.4.1-P76) with the [matching libv2ray AAR](https://github.com/patterniha/AndroidLibXrayLite/releases/tag/v26.11.24). The release and this source revision pin the same Aether, HEV, and AndroidLibXrayLite commits and use the same native build scripts. The staged APKs are test builds. The complete native source and build recipes are available through the branch's pinned submodules, `compile-*.sh`, and the AndroidLibXrayLite revision above.

To build locally, use JDK 21 and install Android SDK 37.1 and Build Tools 37.0.0. From the repository root, run `bash tools/stage-reference-libraries.sh`, then run `./gradlew :app:assemblePlaystoreDebug` from `V2rayNG/`. The upstream minimum is Android 10. Aether and its helpers ship on ARM64, ARMv7 and x86_64.
