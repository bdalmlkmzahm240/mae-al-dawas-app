# مياه الدواس — MaeAlDawas

نظام إدارة توزيع المياه والمبيعات والمخزون والتحصيلات والعهدة (يعمل أوفلاين مع المزامنة عبر Supabase).

## التثبيت على الهاتف (مجاناً)
- **صفحة التثبيت المباشر (APK + PWA):**
  https://bdalmlkmzahm240.github.io/mae-al-dawas-app/
- **تحميل تطبيق الأندرويد (Release APK موقّع):**
  من تبويب [Releases](https://github.com/bdalmlkmzahm240/mae-al-dawas-app/releases/latest)
- **تطبيق الويب (PWA):**
  https://bdalmlkmzahm240.github.io/mae-al-dawas-app/app.html

## الصلاحيات والأقسام
- `manager`: الرئيسية، المنتجات، المبيعات، البقالات، الموزعين، التحصيلات، العهدة، المصروفات، التقارير، المخزون، الفروع، الموظفون، سجل التدقيق
- `distributor`: الرئيسية، المبيعات، البقالات، التحصيلات، العهدة
- `accountant`: الرئيسية، المبيعات، البقالات، التحصيلات، العهدة، المصروفات، التقارير
- `warehouse`: الرئيسية، المنتجات، المخزون، العهدة

## التحسينات الأمنية المطبّقة
- تشفير التخزين المحلي وجلسات الدخول في تطبيق الأندرويد باستخدام **Android Keystore (AES-256-GCM)**.
- عزل البيانات المحلية لكل مستخدم لمنع تسرب السجلات على الأجهزة المشتركة.
- تعطيل النسخ الاحتياطي السحابي (`android:allowBackup="false"`) ومنع الاتصال غير المشفر (`usesCleartextTraffic="false"`).
- التحقق من حالة الحساب والصلاحيات من الخادم عند الدخول والمزامنة وعودة التطبيق للواجهة.
- تطبيق ويب **PWA** محمي بسياسة `Content-Security-Policy` وترميز DOM خالٍ من ثغرات XSS.

## بناء المشروع في Android Studio
1. استنسخ المستودع في مسار إنجليزي بدون مسافات، مثل `C:\Projects\MaeAlDawas`.
2. افتحه في Android Studio وانتظر اكتمال Gradle Sync.
3. يمكنك تمرير إعدادات Supabase المخصّصة عبر `local.properties`:
   ```properties
   SUPABASE_URL=https://YOUR_PROJECT.supabase.co
   SUPABASE_PUBLISHABLE_KEY=YOUR_PUBLISHABLE_KEY
   ```
4. شغّل الاختبارات والبناء:
   ```bash
   ./gradlew testDebugUnitTest assembleDebug assembleRelease
   ```

> **ملاحظة أمنية لقاعدة البيانات:** تأكد من تفعيل **Row Level Security (RLS)** على جميع جداول Supabase (`profiles`, `products`, `sales`, `sale_items`, `inventory_movements`, `cash_transactions`, `custody`).
