# إصدار نسخة للتوزيع

## البناء
ضبط المفتاح في README («التوقيع بمفتاح دائم»)، ثم:

```bash
./gradlew test :android:testDebugUnitTest :android:assembleRelease :android:lintDebug
apksigner verify --print-certs android/build/outputs/apk/release/android-arm64-v8a-release.apk
sha256sum android/build/outputs/apk/release/*.apk
```

ارفع `versionCode` في كل إصدار، ولا تغيّر المفتاح أبداً.

## المفتاح
- لا يدخل المستودع. احفظ نسختين في مكانين منفصلين، وكلمة السر منفصلة عنه.
- ضياعه: لا يمكن تحديث التطبيق، فيحذفه كل مستخدم ويثبّته من جديد.
- تسربه: يستطيع غيرك إصدار «تحديث» باسم التطبيق.

## تسجيل المطوّر لدى Google
بحسب ما أعلنته Google (اطّلعنا عليه في 28 كانون الأول 2026): يتوسع «التحقق من المطوّر» عالمياً خلال 2027،
ويشمل التثبيت من خارج المتجر على الأجهزة المعتمدة. الخيارات: حساب توزيع محدود مجاني (حتى 50 جهازاً)،
أو حساب كامل بتحقق هوية، أو يثبّت المستخدم عبر «المسار المتقدم» بخطوات إضافية.
راجع: https://developer.android.com/developer-verification

## قبل توزيعه على متضررين
- [ ] تجربة ميدانية (`docs/research/FIELD_TEST.md`).
- [ ] مراجعة أخصائي (`docs/research/SPECIALIST_REVIEW.md`).
