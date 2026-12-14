# Сборка и проверка Hotaru Player

## APK

Проверенная конфигурация сборки использует JDK 21, Android SDK Platform 36, Build Tools 35.0.0, Gradle 8.13 и Android Gradle Plugin 8.13.2. Укажите `JAVA_HOME` и `ANDROID_HOME`. Для первой сборки Gradle понадобятся доступ к репозиториям зависимостей или заранее заполненный кэш.

```powershell
.\gradlew.bat :app:assembleDebug :app:assembleRelease :app:lintRelease
.\qa\check.ps1
```

На Linux и macOS используйте `./gradlew`. Тесты Java запускаются скриптом PowerShell 7. Он использует Android SDK и классы Media3 из кэша Gradle после сборки.

| Файл | Назначение |
| --- | --- |
| `app/build/outputs/apk/debug/app-debug.apk` | Локальная отладочная сборка |
| `app/build/outputs/apk/release/app-release-unsigned.apk` | Сборка для подписи собственным ключом |
| `app/build/reports/lint-results-release.html` | Отчёт Android Lint |

В репозитории есть нативные библиотеки для `armeabi-v7a`, `arm64-v8a` и `x86_64`. Для обычной сборки APK компиляция FFmpeg не требуется. Секретных ключей в исходниках нет. Для установки собственной сборки рядом с релизом задайте другой `applicationId` и используйте свою подпись. Сохраните Java namespace для JNI.

## Повторная сборка звукового модуля

В исходном архиве Hotaru есть `upstream/ffmpeg-7.1.1.tar.xz`. При работе с Git используйте [этот архив FFmpeg](https://ffmpeg.org/releases/ffmpeg-7.1.1.tar.xz). Проверьте SHA-256 перед распаковкой.

```text
733984395e0dbbe5c046abda2dc49a5544e7e0e1e2366bba849222ae9e3a03b1
```

Сценарии рассчитаны на Bash с `cygpath` под Windows, Android NDK r27d, GNU make и компилятор для сборочных утилит. В качестве `HOST_CC` можно использовать `zig cc` из Zig 0.13. Укажите в `NDK` абсолютный путь к распакованному NDK. При необходимости задайте `MAKE_TOOL` и `HOST_CC` перед запуском.

```bash
set -eu
PROJECT="$PWD"
tar -xf upstream/ffmpeg-7.1.1.tar.xz -C upstream
FFMPEG_SRC="$PROJECT/upstream/ffmpeg-7.1.1"
(cd "$FFMPEG_SRC" && git -c core.autocrlf=false apply --no-index "$PROJECT/native/ffmpeg-dependent.patch")
(cd "$FFMPEG_SRC" && git -c core.autocrlf=false apply --no-index --whitespace=nowarn "$PROJECT/native/ffmpeg-ac4.patch")

for abi in armeabi-v7a arm64-v8a x86_64; do
    export HOTARU_ABI="$abi"
    BUILD="$PROJECT/build/ffmpeg-$abi"
    bash native/build-ffmpeg.sh "$FFMPEG_SRC" "$NDK" "$BUILD"
    bash native/link.sh "$FFMPEG_SRC" "$BUILD" "$NDK"
done
./gradlew :app:assembleRelease
```

Сценарий `link.sh` связывает `native/surround.c`, `native/decode.c` и `native/bridge.c` с libavcodec, libavutil и libswresample. Библиотека попадает в `app/src/main/jniLibs/<ABI>/libvalerionsurround.so`. Сценарий собирает консольные программы `check-surround`, `check-truehd` и `check-ac4`. Последние две используют те же функции декодирования, что и плеер.

Исходный код [декодера AC-4](https://github.com/ferrellsl/ffmpeg-ac4/tree/4374b419f9acaf0aa8be5328433cb62765718d85) и изменения для Hotaru входят в `native/ffmpeg-ac4.patch`. Нужны оба патча. Ветка ffmpeg-9.1 использована только как источник декодера. Базовая версия FFmpeg остаётся 7.1.1.

Для проверки звука на Android используйте `check-truehd input.thd decoded.pcm roundtrip.ec3`. На вход подайте элементарный поток TrueHD без контейнера. Сопоставьте шестнадцатибитный PCM 48 кГц и результат независимого декодирования E-AC-3 с эталонной записью. Для `check-ac4 input.packets decoded.pcm` перед каждым пакетом записывайте его размер в байтах как беззнаковое 32-битное число с младшим байтом вперёд. Подойдут [сигналы Dolby](https://ott.dolby.com/OnDelKits/AC-4/Download_v140.html) из набора MP4.

## Как проверить восемь каналов

Потребуются Python 3 с NumPy и утилита FFmpeg с поддержкой декодирования E-AC3 7.1. Если она отсутствует в PATH, укажите путь в переменной `FFMPEG`.

1. Запустите `python qa/channel_check.py build/audio-check`. Скрипт генерирует шестнадцать секунд раздельных тестовых тонов, кодирует AAC и готовит `tone8.pcm`.
2. Скопируйте PCM и `check-surround` на Android-устройство соответствующей архитектуры в доступную для выполнения папку. Выполните `./check-surround tone8.pcm output.ec3`.
3. Верните результат в `build/audio-check` и запустите `python qa/channel_check.py build/audio-check build/audio-check/output.ec3`. Проверка сравнивает основной канал и утечку в другие каналы после независимого декодирования.
4. Для сквозной проверки воспроизведите тестовое видео и проверьте **вход** HDMI на приёмнике. Убедитесь, что после перемотки, открытия второго проигрывателя и возврата восстанавливаются нужная дорожка и режим изображения. Выходная конфигурация акустики сама по себе не подтверждает число входных каналов.

## Экран и совместимость

- Варианты лимита диска и запаса назад покрыты 132 сочетаниями. Дополнительно проверяются переполнение счётчиков, нехватка свободного места, перемотка, смена ссылок, часы, подписи дорожек и плавность затемнения панели.
- На Valerion VisionMaster MAX с Focal Mu-so Hekla по HDMI проверены Dolby Digital 5.1, преобразование AAC 7.1 в Dolby Digital Plus 7.1, возврат к 5.1 и повторное определение Dolby Vision Dark. Это проверка конкретной связки. Доступные форматы зависят от Android, источника и HDMI-оборудования.
- Для восстановления звука при переключении приложений Hotaru освобождает ресурсы воспроизведения и повторно подготавливает поток при возврате. Поведение описано в [документации Media3 Player](https://developer.android.com/reference/androidx/media3/common/Player#stop()).

## Компоненты и лицензии

- [AndroidX Media3](https://github.com/androidx/media) и Gradle Wrapper распространяются на условиях [Apache License 2.0](../licenses/Apache-2.0.txt).
- В нативной библиотеке используется минимальная конфигурация [FFmpeg 7.1.1](https://ffmpeg.org/) с патчем для зависимого потока E-AC3. См. [LGPL 2.1](../licenses/FFmpeg-LGPL-2.1.txt), [описание лицензий FFmpeg](../licenses/FFmpeg-LICENSE.md) и [перечень компонентов](../licenses/NOTICE.txt).
- Техническим ориентиром для раскладки каналов служило [описание HG3112/md71](https://github.com/HG3112/md71). Исполняемые файлы этого проекта в APK не входят.
