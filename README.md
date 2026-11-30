# LIGH7NING Android

این پروژه یک اپ اندرویدی مستقل برای وارد کردن و اتصال به پروفایل‌های Aether است. رابط، پایگاه SQLite، خواندن لینک، سرویس VPN و مدیریت اتصال در همین پروژه پیاده‌سازی شده‌اند. فایل‌های اپ PattNG یا ArasClient در فرایند ساخت وارد نمی‌شوند. مطالعهٔ PattNG در نسخهٔ `8d1e399` برای شناخت ساختار پروفایل، تنظیمات و مدیریت VPN انجام شده است.

## محدودهٔ نسخهٔ ۰٫۱

- اندروید ۱۰ به بالا روی ARM64، ARMv7 و x86_64
- لینک `aether://` با آدرس IPv4 و درگاه، پروتکل MASQUE یا WireGuard و حالت Psiphon خاموش یا زنجیره‌ای
- وارد کردن، انتخاب و حذف پروفایل‌ها
- بررسی HTTPS از طریق SOCKS پیش از ساخت TUN اندروید و پایش مسیر پس از راه‌اندازی
- تمرکز آزمون اتصال روی IPv4 و TCP. رفتار UDP، IPv6 و Private DNS روی گوشی در این نسخه تأیید نشده است

برای نصب روی شبیه‌سازهای رایانه، یک نمونهٔ اندروید ۱۱ یا جدیدتر با معماری x86_64 انتخاب کنید. پشتیبانی از نمونه‌های x86 سی‌ودو بیتی در موتور Aether موجود نیست.

## ساخت

۱. JDK 17 و پلتفرم Android SDK 37.0 را نصب کنید. اگر SDK فقط با نام پوشهٔ `android-37.0` شناسایی شده است، مانند فرایند GitHub Actions نام سازگار `android-37` را در پوشهٔ SDK ایجاد کنید.
۲. برای دریافت موتورهای مستقل و تأیید امضای فهرست Psiphon، دستور `python3 tools/prepare-engines.py` را اجرا کنید. OpenSSL لازم است.
۳. `./gradlew :app:testDebugUnitTest :app:assembleDebug` را اجرا کنید. در ویندوز از `gradlew.bat` استفاده کنید.

## وابستگی‌ها و منابع

- [Aether 2.4.0](https://github.com/CluvexStudio/Aether/tree/v2.4.0) برای اتصال WARP و MASQUE. کلاینت Psiphon و اعلان‌های مربوط به مجوز آن در همان [بستهٔ رسمی اندروید](https://github.com/CluvexStudio/Aether/releases/tag/v2.4.0) موجودند.
- [HevSocks5Tunnel 2.20.0](https://github.com/heiher/hev-socks5-tunnel/tree/2.20.0) برای انتقال ترافیک TUN به SOCKS. برنامه از AAR رسمی آن استفاده می‌کند.
- فهرست امضاشدهٔ ورودی Psiphon از [منبع عمومی Psiphon](https://s3.amazonaws.com//psiphon/web/mjr4-p23r-puwl/server_list_compressed) دریافت شده است. کلید عمومی از منبع Aether آمده است. امضا هنگام آماده‌سازی بررسی می‌شود.
