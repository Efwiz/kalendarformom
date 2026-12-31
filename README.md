# Календарь

Нативный офлайн-календарь на Kotlin + Jetpack Compose, ориентированный на Android 14–16 и светлый минималистичный интерфейс по мотивам HyperOS Calendar.

## Реализовано

- Четыре режима: **Год / Месяц / Неделя / День**; выбранная дата подсвечивается синим.
- Сменный график **2/2** с опорной точкой: 30–31 декабря 2026 — выходные, 1–2 января 2027 — рабочие.
- Ручная смена статуса дня, настройка всей недели, инверсия недели, сдвиг цикла и сброс правок.
- Праздничные даты Беларуси; Радуница рассчитывается как 9 дней после православной Пасхи.
- Создание, редактирование и удаление событий; повтор, длительность, напоминание и описание.
- Локальная SQLite-база. События и правки графика не требуют сети.
- Уведомления Android, лёгкий звуковой и тактильный отклик.
- Geist Sans и Geist Mono включены в ресурсы приложения (OFL-1.1).

## Сборка

Открой проект в Android Studio или выполни:

```bash
./gradlew lintDebug testDebugUnitTest assembleDebug
```

Debug APK: `app/build/outputs/apk/debug/app-debug.apk`.

## GitHub Actions

Workflow `.github/workflows/build.yml` запускается при каждом push в `main`, при pull request и вручную. До упаковки APK выполняются lint и unit-тесты. Готовые debug и unsigned release APK публикуются в **Actions → Artifacts** как `Kalendar-APK`.

Debug APK готов к установке. Release APK собирается без подписи; для распространения release-сборки нужно подключить собственный signing key через GitHub Secrets.

## Параметры

- Application ID: `com.efwiz.kalendar`
- Min SDK: 26
- Target / Compile SDK: 36
- Java: 17
- Kotlin: 2.2.21
- Android Gradle Plugin: 8.11.1
- Gradle: 8.13
