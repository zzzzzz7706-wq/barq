# برق (Barq) ⚡ — مؤشر سرعة الإنترنت في شريط الحالة

تطبيق أندرويد أصلي خفيف جداً مكتوب بلغة **Kotlin الخالصة (Zero External Dependencies)** لقياس وعرض سرعة الإنترنت الحية (التنزيل والرفع) مباشرةً كأيقونة متجددة في شريط الحالة العلوي (`Status Bar`).

## المميزات الرئيسية
- **أيقونة حية في شريط الحالة:** رسم ديناميكي فوري عبر `Canvas` و `Icon.createWithBitmap` يعرض السرعة والوحدة بدقة عالية واستهلاك ذاكرة صفري.
- **مخطط بياني مباشر داخل التطبيق:** رسم بياني حي لآخر 60 ثانية لسرعتي التنزيل والرفع مع تسجيل أعلى سرعة (`Peak Speed`).
- **إحصائيات الاستهلاك:** حساب استهلاك البيانات للجلسة الحالية واستهلاك اليوم (تنزيل / رفع / إجمالي).
- **تخصيص فوري:**
  - وضع أيقونة شريط الحالة: السرعة الكلية، التنزيل فقط، أو التنزيل والرفع معاً (`↓`/`↑`).
  - وحدة القياس: بايت في الثانية (`KB/s`, `MB/s`) أو بت في الثانية (`Kbps`, `Mbps`).
  - معدل التحديث: `0.5` ثانية، `1` ثانية، أو `2` ثانية.
- **عمل مستمر وموثوق:** خدمة أمامية (`Foreground Service`) متوافقة مع Android 8.0 حتى Android 15/16، مع دعم التشغيل التلقائي عند إقلاع الجهاز واستثناء تحسين البطارية.

## هيكل المشروع
```text
barq/
├── .github/workflows/build-apk.yml # بناء وتوقيع APK تلقائياً عبر GitHub Actions
├── AndroidManifest.xml
├── build.gradle                    # إعداد البناء لـ Android Studio / AndroidIDE
├── settings.gradle
├── gradle.properties
├── build.sh                        # سكربت البناء المباشر بدون Gradle
├── tools/ZipAlign4.java            # محاذاة 4-byte متوافقة مع Android 11+
├── res/
│   ├── drawable/ic_launcher_bolt.xml
│   └── values/strings.xml
└── src/com/barq/speedmeter/
    ├── BarqPrefs.kt
    ├── SpeedFormatter.kt
    ├── SpeedIconRenderer.kt
    ├── SpeedMonitorService.kt
    ├── BootReceiver.kt
    ├── SpeedGraphView.kt
    └── MainActivity.kt
```

## طرق استخراج ملف `barq.apk`

### 1. عبر GitHub Actions من الجوال مجاناً (موصى به)
1. أنشئ مستودعاً جديداً على حسابك في **GitHub** وارفع ملفات المشروع إليه (تأكد من وجود مجلد `.github/workflows/build-apk.yml`).
2. افتح تبويب **Actions** في المستودع، ستجد مهمة **Build Barq APK** تعمل تلقائياً (تستغرق أقل من دقيقة).
3. بعد اكتمالها بالعلامة الخضراء، انزل لأسفل الصفحة وحمّل الملف **`barq-release-apk`**، وفك الضغط عنه لتحصل على `barq.apk` الموقّع والجاهز للتثبيت.

### 2. عبر Android Studio أو AndroidIDE
افتح مجلد المشروع مباشرةً، فملفات `build.gradle` و `settings.gradle` مجهزة مسبقاً لبناء المشروع دون أي مكتبات خارجية.

### 3. عبر سطر الأوامر المباشر (`aapt2` + `kotlinc` + `d8` + `apksigner`)
```bash
bash build.sh
```
ينتج الملف الموقّع الجاهز للتثبيت في: `build/barq.apk`.
