# Routinity

Routinity — учебное Android-приложение для ведения списка дел.

## Возможности

- Создание, редактирование, удаление и отметка выполнения задач.
- Три уровня важности, дата и время дедлайна, выбор цвета с HSV-палитрой.
- Список с прогрессом выполнения, свайпом удаления и подтверждением.
- Адаптивный интерфейс для портретной и альбомной ориентаций.
- Локальное хранение задач, имитация сетевой синхронизации и уведомления об ошибках.

## Технологии

Kotlin, Jetpack Compose, Material 3, Navigation Compose, Coroutines, Flow, MVI/UDF, ручной DI. Данные хранятся в JSON с помощью Gson, события логируются через Timber. Для тестирования используются JUnit 4, Robolectric и kotlinx-coroutines-test.

## Домашние задания

| ДЗ | Что реализовано | Документация |
| --- | --- | --- |
| №1 | Иммутабельная модель задачи, строгий JSON, атомарное файловое хранение и удаление просроченных невыполненных дел | [Модель](todo/src/main/kotlin/app/routinity/model), [хранилище](todo/src/main/kotlin/app/routinity/storage), [тесты](todo/src/test/kotlin) |
| №2 | Android-приложение, адаптивная иконка, SplashScreen, профилирование памяти и CPU | [Отчёт](docs/homework-2/profiling.md) |
| №3 | Редактор дела, календарь, выбор времени, HSV-палитра | [Проверка](docs/homework-3/verification.md) |
| №4 | Список дел, навигация, свайп удаления, анимация палитры | [Проверка](docs/homework-4/verification.md) |
| №5 | MVI/UDF, Store, файловое хранение, защита от гонок запросов | [Архитектура](docs/homework-5/architecture.md) · [Проверка](docs/homework-5/verification.md) |
| №6 | Слой данных, корутины, Repository, сетевые заглушки и одноразовые уведомления | [Архитектура](docs/homework-6/architecture.md) · [Проверка](docs/homework-6/verification.md) |

Отчёты описывают соответствующие этапы разработки. Версии ДЗ №1–5 доступны по тегам `homework-1`–`homework-5`.

## Структура проекта

- `:todo` — доменная модель и файловое хранилище.
- `:app` — интерфейс, навигация, MVI и слой данных.
- `src/test/kotlin` в обоих модулях — автоматические тесты.
- [gradle/libs.versions.toml](gradle/libs.versions.toml) — версии зависимостей.
- [docs/](docs/) — отчёты и скриншоты по заданиям.

## Сборка и тестирование

Потребуются Android Studio, JDK 25 для Gradle и Android SDK API 37. Минимальная версия Android для запуска — API 26. Проект использует Gradle Wrapper.

Укажите JDK в `JAVA_HOME` и путь к SDK в `ANDROID_HOME` либо настройте их в Android Studio. Из корня проекта в PowerShell выполните команды.

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest :todo:testDebugUnitTest
.\gradlew.bat :app:lintDebug :todo:lintDebug
```

Debug APK находится в `app/build/outputs/apk/debug/app-debug.apk`. Для автоматических тестов эмулятор не требуется.

## Дизайн

[Макеты Routinity в Figma](https://www.figma.com/design/YEDX6Mvv02IIKa42O07YT9/Routinity). В приложении использованы оригинальные фон, пиктограммы и знак бесконечности из макетов. Шрифт Manrope включён в APK с [лицензией OFL](app/src/main/assets/licenses/manrope-OFL.txt).

## Результаты текущей версии

- 137 автоматических тестов успешно пройдены (102 в `:app`, 35 в `:todo`).
- Debug APK собран, Android Lint сообщает 0 ошибок.
- Ручная проверка финальной версии на Samsung Galaxy A54 успешно завершена.

Подробнее — [результаты проверки ДЗ №6](docs/homework-6/verification.md).
