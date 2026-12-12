# Проверка ручного открытия кабинета

`CabinetNavigationProbe` проверяет реальные `MagnitActivity` (общий `StoreActivity`) и `LentaActivity`. Тест выполняется в отдельной офлайн-копии приложения с пакетом `ru.esi.cashback.cabinetfixture`. WebView не загружает сеть. Данные в этой копии синтетические.

Проверяются три состояния:

- Завершённая загрузка остаётся завершённой, счётчик чеков сохраняется, ручное открытие кабинета не записывает ошибку входа.

- Ранее полученная ошибка чтения сохраняется при ручном открытии кабинета.

- Ошибка авторизации во время загрузки прерывает загрузку и показывает предложение войти.

Для запуска нужны Android SDK, собранная копия приложения с пакетом `ru.esi.cashback.cabinetfixture` и APK этого instrumentation-теста, подписанные одним сертификатом. В манифесте копии удаляются отдельные `android:process`, чтобы instrumentation и Activity работали в одном процессе.

```sh
adb install -r cabinet-fixture.apk
adb install -r cabinet-probe.apk
adb shell am instrument -w ru.esi.cashback.qa.cabinet/ru.esi.cashback.qa.CabinetNavigationProbe
```

Ожидаемый результат исправленной версии начинается с `PASS:`. На версии с безусловным `journal.interrupt` тест возвращает `FAIL:` с причиной `Manual cabinet opening wrote login error`.

Тест содержит проверку точного целевого пакета. Не меняйте её на пакет приложения с реальными аккаунтами: тест создаёт и изменяет журнал в целевом пакете.

После проверки удаляются только два тестовых пакета:

```sh
adb uninstall ru.esi.cashback.qa.cabinet
adb uninstall ru.esi.cashback.cabinetfixture
```
