# LIGH7NING Android

این پروژه یک اپ اندرویدی مستقل برای وارد کردن و اتصال به پروفایل‌های Aether است. رابط، پایگاه SQLite، خواندن لینک، سرویس VPN و مدیریت اتصال در همین پروژه پیاده‌سازی شده‌اند. فایل‌های اپ PattNG یا ArasClient در فرایند ساخت وارد نمی‌شوند. مطالعهٔ PattNG در نسخهٔ `8d1e399` برای شناخت ساختار پروفایل، تنظیمات و مدیریت VPN انجام شده است.

## محدودهٔ نسخهٔ ۰٫۱

- اندروید ۷ به بالا روی ARM64، ARMv7 و x86_64
- لینک `aether://` با درگاه ثابت یا انتخاب خودکار، MASQUE، WireGuard، MASQUE روی MASQUE، دو لایهٔ WireGuard و WireGuard روی MASQUE
- Psiphon و Tor در حالت مستقل، زنجیره‌ای یا معکوس، در ترکیب‌های پشتیبانی‌شده توسط موتور
- ذخیرهٔ هویت WARP در حافظهٔ خصوصی برنامه. اگر ثبت مستقیم پاسخ ندهد، پروفایل دارای Psiphon یا Tor می‌تواند ثبت را از مسیر همان واسطه تکمیل کند
- وارد کردن، انتخاب و حذف پروفایل‌ها
- بررسی HTTPS از طریق SOCKS پیش از ساخت TUN اندروید و پایش مسیر پس از راه‌اندازی
- تمرکز آزمون اتصال روی IPv4 و TCP. رفتار UDP، IPv6 و Private DNS روی گوشی در این نسخه تأیید نشده است

برای نصب روی شبیه‌سازهای رایانه، نمونهٔ اندروید ۷ یا جدیدتر با معماری x86_64 قابل استفاده است. نمونهٔ x86 سی‌ودو بیتی باید امکان اجرای ARMv7 را داشته باشد.

## ساخت

۱. JDK 17 و پلتفرم Android SDK 37.0 را نصب کنید. اگر SDK فقط با نام پوشهٔ `android-37.0` شناسایی شده است، مانند فرایند GitHub Actions نام سازگار `android-37` را در پوشهٔ SDK ایجاد کنید.
۲. برای دریافت موتورهای مستقل و تأیید امضای فهرست Psiphon، دستور `python3 tools/prepare-engines.py` را اجرا کنید. ساخت موتور HEV به Git، OpenSSL و NDK 27.2.12479018 نیاز دارد. متغیر ANDROID_NDK_HOME باید مسیر NDK باشد.
۳. `./gradlew :app:testDebugUnitTest :app:assembleDebug` را اجرا کنید. در ویندوز از `gradlew.bat` استفاده کنید.

## وابستگی‌ها و منابع

- [Aether 2.4.0](https://github.com/CluvexStudio/Aether/tree/v2.4.0) برای اندروید ۱۰ به بالا و [Aether 2.3.0](https://github.com/CluvexStudio/Aether/tree/v2.3.0) برای اندروید ۷ تا ۹. کلاینت Psiphon از بستهٔ رسمی همان نسخه تأمین می‌شود.
- [HevSocks5Tunnel 2.20.0](https://github.com/heiher/hev-socks5-tunnel/tree/2.20.0) برای انتقال ترافیک TUN به SOCKS. کد بومی با Android API 24 ساخته می‌شود و رابط جاوا از AAR رسمی می‌آید.
- فهرست امضاشدهٔ ورودی Psiphon از [منبع عمومی Psiphon](https://s3.amazonaws.com//psiphon/web/mjr4-p23r-puwl/server_list_compressed) دریافت شده است. کلید عمومی از منبع Aether آمده است. امضا هنگام آماده‌سازی بررسی می‌شود.
