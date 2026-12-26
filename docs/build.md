# راهنمای ساخت

## پیش‌نیازها

- بستهٔ Android SDK 36
- نسخهٔ Android NDK `26.3.11579264`
- ابزار CMake `3.22.1`
- جاوای JDK 17
- زبان Rust نسخهٔ stable با هدف‌های اندروید
- ابزار `cargo-ndk`

```bash
rustup target add aarch64-linux-android armv7-linux-androideabi
cargo install cargo-ndk
```

## ساخت APK دیباگ

اگر فایل `libaether.so` متناظر موجود نباشد، خود Gradle اسکریپت `core/build-android.sh` را صدا می‌زند. دستورها را از ریشهٔ مخزن اجرا کنید:

```bash
./gradlew :app:assembleDebug -PtargetAbi=arm64-v8a
./gradlew :app:assembleDebug -PtargetAbi=armeabi-v7a
```

برای ساخت هر دو معماری با هم:

```bash
./gradlew assembleDebug -PtargetAbi=arm64-v8a,armeabi-v7a
```

خروجی در این دو مسیر ساخته می‌شود:

```text
app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
app/build/outputs/apk/debug/app-armeabi-v7a-debug.apk
```

## دارایی‌های نقشهٔ جهان

صفحهٔ خانه و تب «نقشه» خطوط ساحلی را از دو فایل در `app/src/main/assets` می‌خوانند:

- `world_map.bin` — ۱۲۸ خط ساحلی، ۵۱۱۸ نقطه، مختصات `int16` در مقیاس ۱/۱۰۰ درجه، با هدر `RNMAP1`
- `country_centers.tsv` — مرکز بزرگ‌ترین چندضلعی هر کشور (۱۷۴ کد ISO-2) برای نشانگر مقصد

هر دو فایل در مخزن کامیت شده‌اند، پس ساخت معمولی به پایتون نیاز ندارد. فقط اگر خواستید از دادهٔ تازه‌تری بسازید:

```bash
pip install --break-system-packages pycountry
curl -L https://registry.npmjs.org/world-atlas/-/world-atlas-2.0.2.tgz -o /tmp/world-atlas.tgz
mkdir -p /tmp/wa && tar -xzf /tmp/world-atlas.tgz -C /tmp/wa
python3 tools/build-world-map.py /tmp/wa/package
```

منبع داده Natural Earth (۱:۱۱۰ میلیون) است و مالکیت عمومی دارد؛ خطوط ساحلی هنگام ساخت در نصف‌النهار ۱۸۰ درجه بریده می‌شوند تا در اقیانوس آرام کشیده نشوند.

## اطلاعات تماس صفحهٔ «درباره»

نام، معرفی، مهارت‌ها و سه راه ارتباطی (تلگرام، ایمیل، گیت‌هاب) از یک جا خوانده می‌شوند: `app/src/main/java/com/rasanet/vpn/BrandProfile.kt`. تا وقتی مقادیر آن فایل جای‌نگهدار هستند، یک خط هشدار در بیلد دیباگ زیر صفحهٔ درباره چاپ می‌شود.

## روی ویندوز

فایل `gradlew.bat` را به‌جای `./gradlew` اجرا کنید. روی لینوکس و مک هم wrapper باید بیت اجرا را در Git نگه دارد:

```bash
git update-index --chmod=+x gradlew
```

## ساخت با CI

هر push روی شاخهٔ `master` گردش‌کار [`build.yml`](../.github/workflows/build.yml) را راه می‌اندازد. این گردش‌کار هستهٔ Rust را با `cargo-ndk` برای هر دو ABI کامپایل می‌کند، APK دیباگ را می‌سازد و آن را به‌عنوان artifact با نام `RasaNet` آپلود می‌کند. ساده‌ترین راه گرفتن یک بیلد تازه همین است، بدون اینکه لازم باشد کل زنجیرهٔ ابزار را روی سیستم خودتان نصب کنید.

## Secretهای CI

گردش‌کار ساخت به این secretها نیاز دارد (Settings ▸ Secrets and variables ▸ Actions):

| نام | کاربرد |
|---|---|
| `AETHERY_KEYSTORE_BASE64` | فایل keystore انتشار، Base64 |
| `AETHERY_KEYSTORE_PASSWORD` | رمز keystore |
| `AETHERY_KEY_PASSWORD` | رمز کلید |
| `AETHERY_KEY_ALIAS` | نام کلید در keystore |
| `RASANET_IDENTITY_RELAY_HMAC` | کلید HMAC رلهٔ Identity؛ ساخت بدون آن متوقف می‌شود |

نام‌های `aether*` بخشی از هویت موتور هستند و در بازبرندینگ تغییر نکردند. تنها secretی که
نام تازه گرفته `RASANET_IDENTITY_RELAY_HMAC` است (قبلاً با نام قدیمی ثبت می‌شد)؛ مقدار همان
کلید HMAC رله است و فقط نام آن عوض شده. برای ساخت محلی، همین متغیر را در محیط صادر کنید:

```bash
export RASANET_IDENTITY_RELAY_HMAC='<relay hmac key>'
```

## گرفتن APK از GitHub Actions (بدون نصب هیچ ابزاری)

گردش‌کار `Build Android APK` دو حالت دارد و خودش تصمیم می‌گیرد کدام را اجرا کند:

| حالت | شرط | خروجی |
|---|---|---|
| **release امضاشده** | secretهای keystore موجود باشند | APK قابل انتشار با امضای خودتان |
| **debug** | secret امضا موجود نباشد | APK قابل نصب با کلید debug اندروید (برای انتشار مناسب نیست) |

یعنی روی یک کلون تازه، بیلد شکست نمی‌خورد؛ فقط نسخهٔ debug می‌سازد و در خلاصهٔ اجرا
(job summary) صریح می‌نویسد که همین حالت اجرا شده است.

### مراحل

۱. به تب **Actions** بروید و روی `Build Android APK` کلیک کنید.
۲. **Run workflow** را بزنید و شاخهٔ موردنظر را انتخاب کنید.
۳. پس از پایان، پایین صفحهٔ همان اجرا، بخش **Artifacts**:

| artifact | محتوا |
|---|---|
| `universal-apk-debug` | **APK یونیورسال** — روی arm64-v8a و armeabi-v7a و x86_64 نصب می‌شود؛ اگر نمی‌دانید گوشی‌تان چه پردازنده‌ای دارد، همین را بردارید |
| `arm64-v8a-apk-debug` | فقط APK نسخهٔ arm64 (کم‌حجم‌تر، مناسب گوشی‌های امروزی) |
| `apks-debug` | هر چهار APK: سه split (arm64، armv7، x86_64) به‌همراه universal |

اگر گزینهٔ `publish_preview` را هنگام اجرا فعال کنید، **هر دو فایل** به‌صورت یک
**pre-release** در بخش Releases منتشر می‌شوند تا بدون اکانت گیت‌هاب هم قابل دانلود باشند:

| فایل در Release | پردازنده‌ها | حجم تقریبی |
|---|---|---|
| `RasaNet-armeabi-v7a.apk` | **فقط ۳۲-بیتی ARM** (armv7) — سبک‌ترین فایل | ~۶۰ مگابایت |
| `RasaNet-arm64-v8a.apk` | فقط ۶۴-بیتی ARM — گوشی‌های ۲۰۱۶ به بعد | ~۶۰ مگابایت |
| `RasaNet-x86_64.apk` | فقط x86_64 — امولاتور و تبلت x86 | ~۶۵ مگابایت |
| `RasaNet-universal.apk` | هر سه با هم | ~۱۵۵ مگابایت |

### کدام فایل را نصب کنم؟

- **گوشی ۳۲-بیتی (armv7) است، یا پیام «بسته با این دستگاه سازگار نیست» می‌گیرید؟**
  `RasaNet-armeabi-v7a.apk`. سبک‌ترین فایل است و روی همان پردازنده‌ای اجرا می‌شود
  که چنین پیامی برای بقیه فایل‌ها می‌دهد.
- **گوشی از حدود سال ۲۰۱۶ به بعد است؟** `RasaNet-arm64-v8a.apk`.
- **نمی‌دانید پردازندهٔ گوشی چیست؟** `RasaNet-universal.apk`؛ هر سه معماری داخلش است.
- **هیچ‌کدام نصب نشد و پیام «سازگار نیست» داد؟** دو علت ممکن است: پردازندهٔ دیگری
  لازم است، یا اندروید گوشی قدیمی‌تر از ۸.۰ است — کمینهٔ این برنامه `minSdk 26`
  است و سیستم روی نسخه‌های پایین‌تر هیچ‌کدام از این فایل‌ها را نمی‌پذیرد.

حجم بیشتر نسخهٔ یونیورسال از همان‌جایی می‌آید که چرا کار می‌کند: کتابخانه‌های بومی
هر سه معماری (هستهٔ Rust، Tor، Psiphon، hev) داخل یک APK هستند و با
`useLegacyPackaging` (که Tor برای اجرای `exec()` لازم دارد) هنگام نصب استخراج می‌شوند.
پس نسخهٔ یونیورسال فضای بیشتری روی گوشی می‌گیرد — این هزینهٔ «روی هر گوشی نصب می‌شود» است.

اگر `app-universal-*.apk` ساخته نشود، بیلد با خطای صریح
`No universal APK` متوقف می‌شود؛ اگر نسخهٔ یونیورسال یکی از سه معماری را نداشته باشد
(خطای `Universal APK is missing <abi>`)، بیلد همان‌جا می‌ایستد. گردش‌کار در مرحلهٔ
`Report the ABIs inside every APK` فهرست معماری‌های هر APK را در لاگ چاپ می‌کند، پس
پاسخ «چه چیزی داخل این فایل است» همیشه در لاگ بیلد هست.

### برای رسیدن به نسخهٔ release واقعی

پنج secret را در Settings ▸ Secrets and variables ▸ Actions اضافه کنید (جدول بالای همین
صفحه) و یک بار دیگر بیلد بگیرید. تا وقتی `AETHERY_KEYSTORE_BASE64` نباشد، بیلد به‌جای
شکست خوردن، نسخهٔ debug می‌سازد.
