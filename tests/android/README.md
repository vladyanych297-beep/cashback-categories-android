# Android regression checks

SyncFeaturesProbe preserves the journal and HTTP regression checks executed for 1.4.8 through the temporary local verification component. It uses fake receipts and changes test state only. It intentionally does not submit store categories.

Run only on the explicitly disposable `CashbackCompatApi35QA` AVD (serial emulator-5584). Check both the AVD name and ro.kernel.qemu=1 before installation. Do not use a phone or an emulator with real accounts. The probe also rejects non-SDK models and a target other than ru.esi.cashback.free.

Compile with the Android SDK, package using AndroidManifest.xml, and sign the test APK with the same certificate as the installed free app. Invoke ru.esi.cashback.qa.tests/ru.esi.cashback.qa.SyncFeaturesProbe with `am instrument --user 0 -w`. Success must contain PASS; RESULT_CANCELED/FAIL is a failure even if adb itself exits zero. Remove the test package afterwards. Release APKs must never include this component.

These device checks are separate from test.ps1, which runs the JavaScript parser and pure Java calculation tests without Android.
