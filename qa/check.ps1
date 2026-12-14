param([string]$BuildDir = (Join-Path $PSScriptRoot '..\build\hotaru-checks'))
$ErrorActionPreference='Stop'
$root=Split-Path -Parent $PSScriptRoot
$src=Join-Path $root 'app/src/main/java/ru/vlad/valerioncinema'
$gradleHome=if($env:GRADLE_USER_HOME){$env:GRADLE_USER_HOME}else{Join-Path $HOME '.gradle'}
if(!$env:JAVA_HOME -or !$env:ANDROID_HOME){throw 'Set JAVA_HOME and ANDROID_HOME before running checks.'}
$cache=Join-Path $gradleHome 'caches'
$sdk=Join-Path $env:ANDROID_HOME 'platforms/android-36/android.jar'
$media=Get-ChildItem "$cache/8.13/transforms" -Filter 'media3-*-1.11.1-runtime.jar' -Recurse -ErrorAction SilentlyContinue
$guava=Get-ChildItem "$cache/modules-2/files-2.1/com.google.guava/guava" -Filter 'guava-*-android.jar' -Recurse | Select-Object -First 1
if (!$media -or !$guava -or !(Test-Path $sdk)){throw 'Build :app:assembleDebug first and verify Android SDK / Gradle paths.'}
$output=New-Item -ItemType Directory -Path $BuildDir -Force
$cp=(@($output.FullName)+@($media.FullName)+@($guava.FullName,$sdk)) -join [IO.Path]::PathSeparator
$classes='CacheBudget','CacheSpace','ShadeRamp','BufferStatus','MovieEvictor','MovieTimeIndex','SurroundClock','Mp4TrackNames','ProjectorSignal','SleepTimer','PlayClock','ResumePoint','TrackLabel','ChannelOrder'
$sources=@($classes | ForEach-Object { Join-Path $src ($_.ToString()+'.java') })
$tests=Get-ChildItem -LiteralPath $PSScriptRoot -Filter '*Check.java'
& "$env:JAVA_HOME/bin/javac" -encoding UTF-8 -cp $cp -d $output.FullName $sources $tests.FullName
if($LASTEXITCODE){throw 'javac failed'}
foreach ($test in $tests) {
    & "$env:JAVA_HOME/bin/java" -ea -cp $cp "ru.vlad.valerioncinema.$($test.BaseName)"
    if($LASTEXITCODE){throw "$($test.BaseName) failed"}
}
