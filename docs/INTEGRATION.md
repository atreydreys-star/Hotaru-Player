# Подключение внешнего видеокаталога

Hotaru принимает Android `ACTION_VIEW`. Вызывайте плеер через Activity Result API, если каталог сохраняет прогресс у себя. Для простого просмотра достаточно обычного запуска.

## Запуск из Android

Пример на Kotlin для каталога, у которого уже есть список URI и названий. Времена передаются в миллисекундах.

```kotlin
private val playback = registerForActivityResult(
    ActivityResultContracts.StartActivityForResult()
) { result ->
    val data = result.data ?: return@registerForActivityResult
    val lastVideo = data.data ?: return@registerForActivityResult
    val position = data.getLongExtra("extra_position", 0L)
    val duration = data.getLongExtra("extra_duration", 0L)
    val reason = data.getStringExtra("end_by")
    // Сопоставьте lastVideo с эпизодом в своём каталоге и сохраните результат.
}

fun watch(uris: List<Uri>, names: List<String>, index: Int, resumeMs: Long) {
    require(index in uris.indices && uris.size == names.size)
    val request = Intent(Intent.ACTION_VIEW).apply {
        setPackage("top.rootu.dddplayer.valerion")
        setDataAndType(uris[index], "video/*")
        putExtra("title", names[index])
        putExtra("position", resumeMs)
        putExtra("return_result", true)
        putExtra("video_list", uris.map { it.toString() }.toTypedArray())
        putExtra("video_list.name", names.toTypedArray())
    }
    playback.launch(request)
}
```

Перед запуском убедитесь, что приложение доступно, или обработайте `ActivityNotFoundException`. Для локальных файлов используйте `content://` и разрешение на чтение. Для нескольких URI включите их в `ClipData` с подходящими разрешениями. Плеер не запрашивает полный доступ к хранилищу.

## Входные данные

| Поле | Содержимое |
| --- | --- |
| `Intent.data` | Текущий URI. Для списка серий он должен совпадать с выбранным элементом |
| `title`, `forcename`, `Intent.EXTRA_TITLE` | Название видео |
| `position`, `startfrom`, `extra_position` | Время начала в миллисекундах |
| `video_list`, `video_list.name` | URI и названия в порядке воспроизведения |
| `video_list.ident` | Стабильные идентификаторы отдельных выпусков для одного хоста |
| `video_list.season`, `video_list.episode` | Номер сезона и серии для каждого элемента |
| `asusfilelist`, `asusnamelist` | Альтернативное представление очереди |
| `forcedsrt` | URI отдельной дорожки SubRip |
| `android.media.intent.extra.HTTP_HEADERS` | Bundle со строковыми HTTP-заголовками для исходного URI. Данные не сохраняются в истории для повторного запуска |

Если каталог передал один URI, плеер не может самостоятельно восстановить весь сезон. Для временных ссылок желательно передавать идентификатор серии. Не передавайте секреты в названии видео.

## Ответ при выходе

Результат получает Activity, запросившая воспроизведение. Во всех вариантах `data` указывает на **последний открытый выпуск**, `extra_position` и `extra_duration` содержат `Long`. Длительность равна нулю, если она неизвестна. При отметке «Просмотрено» позиция в ответе равна известной длительности.

| Режим | Ответ |
| --- | --- |
| `return_result=true` | `com.mxtech.intent.result.VIEW`, поля `position` и `duration` типа Int, `end_by` со значением `user`, `playback_completion` или `error` |
| VoKino с `return_result=true` | `top.rootu.dddplayer.intent.result.VIEW`, позиция и длительность типа Long |
| Признаки вызова ViMu без `return_result` | `net.gtvbox.videoplayer.result`, `url`, позиция и длительность типа Int, коды 0 при выходе, 1 при завершении и 4 при ошибке |
| Обычный запрос результата | URI и позиция, длительность, причина выхода |

Сохранённое имя пакета `top.rootu.dddplayer.valerion` и два адреса Activity поддерживают совместимость с более ранней связкой приложений. Все экраны и само воспроизведение находятся в одном APK Hotaru. Это независимый проект.

Hotaru пишет закладку локально примерно каждые пять секунд, при перемотке, паузе и выходе. Повторный запуск с устаревшей позицией каталога учитывает более свежую местную закладку. Если пользователь продолжил просмотр из истории Hotaru, ранее закрытый каталог не получит новый Android-результат. Синхронизацию между устройствами реализует сам каталог.

Поддерживается часть параметров [ViMu Player API](https://vimu.tv/player-api/) и [MX Player Intent API](https://sites.google.com/site/mxvpen/api). См. также [формирование результата](../app/src/main/java/ru/vlad/valerioncinema/PlaybackReply.java) и [разбор списка серий](../app/src/main/java/ru/vlad/valerioncinema/EpisodeQueue.java).
