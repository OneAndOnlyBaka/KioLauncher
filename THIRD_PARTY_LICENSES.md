# Third-party licences

KioLauncher itself is licensed under the GNU General Public License, version 3 or later (see
[LICENSE](LICENSE)). The APK also contains the libraries below. Their licences are compatible with
the GPL version 3.

The licences were read from the metadata (POM files) that each library publishes, for exactly the
versions listed here. The list is generated from the dependencies that are really resolved for the
app: `./gradlew :app:debugThirdPartyList` writes it to `app/build/generated/assets/`, and the app
shows it with the full licence texts under Settings → About → Open-source licences. A unit test fails
if a library is added that has no licence assigned in `Licenses.kt`.

| Licence | Libraries |
|---|---|
| Apache License 2.0 | AndroidX with Jetpack Compose and Media3, Kotlin and kotlinx libraries, JetBrains annotations, HiveMQ MQTT Client, Netty, RxJava 2, Dagger, Guava, JCTools, JSpecify, javax.inject, OkHttp, Okio, LiteRT (formerly TensorFlow Lite) |
| Apache License 2.0 | The wake word models Okay Nabu, Hey Jarvis and Hey Mycroft by Kevin Ahrendt, `app/src/main/assets/wakeword/`, unchanged, taken from github.com/esphome/micro-wake-word-models. `SpeechFeatures.kt` is a Kotlin version of TensorFlow's microfrontend (Copyright The TensorFlow Authors) |
| Apache License 2.0 | The outlines of the Material Design Icons (Pictogrammers, version 7.4.47, pictogrammers.com), used for the symbols of clock items; taken from the package `org.webjars.npm:mdi__svg` when the app is built, without the icons marked as brands or logos. The repository holds none of them |
| GNU General Public License 3.0 | Linphone SDK (liblinphone and the libraries it brings along, Belledonne Communications), the SIP library in the separate telephone app (`phone/`), not in the launcher itself; taken as a built library from download.linphone.org/maven_repository, source at gitlab.linphone.org/BC/public/linphone-sdk |
| BSD 3-Clause | Protocol Buffers, bundled in `androidx.datastore:datastore-preferences-external-protobuf` (Copyright 2008 Google Inc.); `FixedFft.kt` is a Kotlin version of a part of KISS FFT (Copyright 2003-2010 Mark Borgerding) |
| BSD 3-Clause | WebRTC (Copyright The WebRTC project authors) with the libraries it brings along, among them BoringSSL, Opus, libvpx and libyuv, for the sound of the intercom; taken as the built library `io.github.webrtc-sdk:android` from Maven Central, source at github.com/webrtc-sdk/webrtc |
| MIT No Attribution | Reactive Streams |
| SIL Open Font License 1.1 | The typeface UnifrakturMaguntia (Copyright 2010 j. 'mach' wust, 2009 Peter Wiegel), used by the Black Forest clock; `app/src/main/res/font/unifraktur_maguntia.ttf`, unchanged, taken from github.com/google/fonts |
| Creative Commons Attribution 4.0 | The names and positions of places by GeoNames (geonames.org), used to write on a photo where it was taken; `app/src/main/assets/places/`, selected and shortened by `scripts/place_names.py` from `allCountries.zip`, `cities500.zip` and `alternateNamesV2.zip` of 28 December 2026 |

The licence texts are in [app/src/main/assets/licenses/](app/src/main/assets/licenses/).

The pictures in `docs/img/` show the launcher with icons of the Arcticons icon pack
(github.com/Arcticons-Team/Arcticons), licensed under
[CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/). The icons are not part of the app.

The Squeezelite app, Home Assistant and Music Assistant are not part of KioLauncher; the launcher
only talks to them.

## Libraries and versions

```
androidx.activity:activity-compose:1.13.0
androidx.activity:activity-ktx:1.13.0
androidx.activity:activity:1.13.0
androidx.annotation:annotation-experimental:1.4.1
androidx.annotation:annotation-jvm:1.10.0
androidx.annotation:annotation:1.10.0
androidx.arch.core:core-common:2.2.0
androidx.arch.core:core-runtime:2.2.0
androidx.autofill:autofill:1.0.0
androidx.collection:collection-jvm:1.6.0
androidx.collection:collection-ktx:1.6.0
androidx.collection:collection:1.6.0
androidx.compose.animation:animation-android:1.13.0
androidx.compose.animation:animation-core-android:1.13.0
androidx.compose.animation:animation-core:1.13.0
androidx.compose.animation:animation:1.13.0
androidx.compose.foundation:foundation-android:1.13.0
androidx.compose.foundation:foundation-layout-android:1.13.0
androidx.compose.foundation:foundation-layout:1.13.0
androidx.compose.foundation:foundation:1.13.0
androidx.compose.material3:material3-android:1.5.0
androidx.compose.material3:material3-ripple-android:1.5.0
androidx.compose.material3:material3-ripple:1.5.0
androidx.compose.material3:material3:1.5.0
androidx.compose.material:material-ripple-android:1.13.0
androidx.compose.material:material-ripple:1.13.0
androidx.compose.runtime:runtime-android:1.13.0
androidx.compose.runtime:runtime-annotation-android:1.13.0
androidx.compose.runtime:runtime-annotation:1.13.0
androidx.compose.runtime:runtime-retain-android:1.13.0
androidx.compose.runtime:runtime-retain:1.13.0
androidx.compose.runtime:runtime-saveable-android:1.13.0
androidx.compose.runtime:runtime-saveable:1.13.0
androidx.compose.runtime:runtime:1.13.0
androidx.compose.ui:ui-android:1.13.0
androidx.compose.ui:ui-geometry-android:1.13.0
androidx.compose.ui:ui-geometry:1.13.0
androidx.compose.ui:ui-graphics-android:1.13.0
androidx.compose.ui:ui-graphics:1.13.0
androidx.compose.ui:ui-text-android:1.13.0
androidx.compose.ui:ui-text:1.13.0
androidx.compose.ui:ui-unit-android:1.13.0
androidx.compose.ui:ui-unit:1.13.0
androidx.compose.ui:ui-util-android:1.13.0
androidx.compose.ui:ui-util:1.13.0
androidx.compose.ui:ui:1.13.0
androidx.compose:compose-bom:2026.11.01
androidx.concurrent:concurrent-futures:1.2.0
androidx.core:core-ktx:1.19.1
androidx.core:core-viewtree:1.0.0
androidx.core:core:1.19.1
androidx.customview:customview-poolingcontainer:1.0.0
androidx.datastore:datastore-android:1.3.0
androidx.datastore:datastore-core-android:1.3.0
androidx.datastore:datastore-core-okio-jvm:1.3.0
androidx.datastore:datastore-core-okio:1.3.0
androidx.datastore:datastore-core:1.3.0
androidx.datastore:datastore-preferences-android:1.3.0
androidx.datastore:datastore-preferences-core-android:1.3.0
androidx.datastore:datastore-preferences-core:1.3.0
androidx.datastore:datastore-preferences-external-protobuf:1.3.0
androidx.datastore:datastore-preferences-proto:1.3.0
androidx.datastore:datastore-preferences:1.3.0
androidx.datastore:datastore:1.3.0
androidx.emoji2:emoji2:1.7.0
androidx.exifinterface:exifinterface:1.3.6
androidx.graphics:graphics-path:1.1.0
androidx.graphics:graphics-shapes-android:1.0.1
androidx.graphics:graphics-shapes:1.0.1
androidx.interpolator:interpolator:1.0.0
androidx.lifecycle:lifecycle-common-java8:2.11.1
androidx.lifecycle:lifecycle-common-jvm:2.11.1
androidx.lifecycle:lifecycle-common:2.11.1
androidx.lifecycle:lifecycle-livedata-core:2.11.1
androidx.lifecycle:lifecycle-process:2.11.1
androidx.lifecycle:lifecycle-runtime-android:2.11.1
androidx.lifecycle:lifecycle-runtime-compose-android:2.11.1
androidx.lifecycle:lifecycle-runtime-compose:2.11.1
androidx.lifecycle:lifecycle-runtime-ktx-android:2.11.1
androidx.lifecycle:lifecycle-runtime-ktx:2.11.1
androidx.lifecycle:lifecycle-runtime:2.11.1
androidx.lifecycle:lifecycle-viewmodel-android:2.11.1
androidx.lifecycle:lifecycle-viewmodel-compose-android:2.11.1
androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1
androidx.lifecycle:lifecycle-viewmodel-ktx:2.11.1
androidx.lifecycle:lifecycle-viewmodel-savedstate-android:2.11.1
androidx.lifecycle:lifecycle-viewmodel-savedstate:2.11.1
androidx.lifecycle:lifecycle-viewmodel:2.11.1
androidx.media3:media3-common:1.11.1
androidx.media3:media3-container:1.11.1
androidx.media3:media3-database:1.11.1
androidx.media3:media3-datasource:1.11.1
androidx.media3:media3-decoder:1.11.1
androidx.media3:media3-exoplayer-hls:1.11.1
androidx.media3:media3-exoplayer-rtsp:1.11.1
androidx.media3:media3-exoplayer:1.11.1
androidx.media3:media3-extractor:1.11.1
androidx.navigationevent:navigationevent-android:1.1.0
androidx.navigationevent:navigationevent-compose-android:1.1.0
androidx.navigationevent:navigationevent-compose:1.1.0
androidx.navigationevent:navigationevent:1.1.0
androidx.profileinstaller:profileinstaller:1.4.0
androidx.savedstate:savedstate-android:1.5.0
androidx.savedstate:savedstate-compose-android:1.5.0
androidx.savedstate:savedstate-compose:1.5.0
androidx.savedstate:savedstate-ktx:1.5.0
androidx.savedstate:savedstate:1.5.0
androidx.startup:startup-runtime:1.2.0
androidx.tracing:tracing-android:2.0.1
androidx.tracing:tracing:2.0.1
androidx.versionedparcelable:versionedparcelable:1.1.1
androidx.window:window-core-android:1.5.0
androidx.window:window-core:1.5.0
androidx.window:window:1.5.0
com.google.ai.edge.litert:litert-api:1.4.2
com.google.ai.edge.litert:litert:1.4.2
com.google.dagger:dagger:2.42
com.google.guava:failureaccess:1.0.2
com.google.guava:guava:33.3.1-android
com.google.guava:listenablefuture:9999.0-empty-to-avoid-conflict-with-guava
com.hivemq:hivemq-mqtt-client:1.4.2
com.squareup.okhttp3:okhttp-android:5.5.1
com.squareup.okhttp3:okhttp:5.5.1
com.squareup.okio:okio-jvm:3.18.1
com.squareup.okio:okio:3.18.1
io.netty:netty-buffer:4.1.140.Final
io.netty:netty-codec:4.1.140.Final
io.netty:netty-common:4.1.140.Final
io.netty:netty-handler:4.1.140.Final
io.netty:netty-resolver:4.1.140.Final
io.netty:netty-transport-native-unix-common:4.1.140.Final
io.netty:netty-transport:4.1.140.Final
io.reactivex.rxjava2:rxjava:2.2.21
javax.inject:javax.inject:1
org.jctools:jctools-core:4.0.7
org.jetbrains.kotlin:kotlin-stdlib:2.4.21
org.jetbrains.kotlinx:atomicfu-jvm:0.28.0
org.jetbrains.kotlinx:atomicfu:0.28.0
org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0
org.jetbrains.kotlinx:kotlinx-coroutines-bom:1.9.0
org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm:1.9.0
org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0
org.jetbrains.kotlinx:kotlinx-serialization-bom:1.13.0
org.jetbrains.kotlinx:kotlinx-serialization-core-jvm:1.13.0
org.jetbrains.kotlinx:kotlinx-serialization-core:1.13.0
org.jetbrains.kotlinx:kotlinx-serialization-json-jvm:1.13.0
org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0
org.jetbrains:annotations:23.0.0
org.jspecify:jspecify:1.0.0
org.reactivestreams:reactive-streams:1.0.4
```
