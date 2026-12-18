# QsmCore

[English](README.md) · [API 手册](docs/api.md) · [Android 接入](docs/android.md) · [自定义音源](docs/provider_CN.md)

**用 Kotlin 构建多音源音乐播放器。** QsmCore 从 QsMusic 中独立出来，把不同曲库的搜索结果、播放队列和歌词同步放在同一套接口下。你可以先接入本地音乐，再为有权访问的曲库实现 [MusicProvider](docs/provider_CN.md)。

当前版本为 **0.2.0-beta.1**。示例内置两个本地合成音源，可以离线体验搜索、切源和歌词同步。商业平台客户端、登录和授权由接入应用提供。

| 想做什么 | 从哪里开始 |
| --- | --- |
| 并行搜索多个曲库，保留同曲的不同版本 | [Kotlin/JVM 内核](docs/api.md) |
| 在 Android 读取设备音乐，按需解析音频地址 | [MediaStore 与 Media3](docs/android.md) |
| 给自己的播放器接入新曲库 | [编写音源](docs/provider_CN.md) · [独立消费示例](consumer) |

**接入自己的音源**　[中文接入规范](docs/provider_CN.md) · [可复制模板](consumer/src/main/kotlin/example/ExampleProvider.kt) · [运行检查](consumer/src/main/kotlin/example/Main.kt)

## 第一次运行

准备 JDK 21 和 Git。首次构建需要联网下载 Gradle 和依赖，无需安装 Android SDK。

```powershell
git clone https://github.com/Qiersee/QsmCore.git
cd QsmCore
.\gradlew.bat :sample:run
```

macOS 和 Linux 使用 `./gradlew :sample:run`。打开 `sample/build/qsmcore-demo/preview.wav` 即可听到三段各 4 秒的旋律。想听完整曲目，可以在命令末尾加上 `--args="--play"`。

## 构建和验证

在仓库根目录执行以下命令，macOS 和 Linux 请将 `.\gradlew.bat` 换成 `./gradlew`。

```powershell
.\gradlew.bat :test :sample:test :sample:run
.\gradlew.bat :publishAllPublicationsToStagingRepository
.\gradlew.bat -p consumer run
```

第三条命令启动一个独立的 [Kotlin 工程](consumer)，只通过 Maven 坐标使用 SDK，验证其他项目也能接入。

需要 Android 组件时，将 `ANDROID_HOME` 指向已安装 API 37 的 Android SDK，执行以下命令。第二条命令需要连接测试设备或模拟器。

```powershell
.\gradlew.bat -PwithAndroid=true review
.\gradlew.bat -PwithAndroid=true :android-sample:connectedDebugAndroidTest
```

评审包输出到 `build/review`，本地 Maven 仓库位于 `build/repository`。只构建 JVM 版可使用 `.\gradlew.bat review`。如官方仓库连接不稳定，可在首次构建时显式传入 `-PuseMirrors=true`，优先查询阿里云镜像。

安装 `build/review/qsmcore-0.2.0-beta.1-demo.apk`（Android 8 及以上），播放第一首并拖到第 9 秒。点曲名旁的「录音室」切到「典藏」，旋律降低一个八度，播放进度保持不变。

## 在自己的项目里接入

把上一步生成的 `build/repository` 文件夹放在目标项目的 `settings.gradle.kts` 旁。在 `dependencyResolutionManagement` 的 `repositories` 中添加本地仓库，让 `app.qsmcore` 仅从这里解析。

```kotlin
repositories {
    exclusiveContent {
        forRepository { maven { url = file("repository").toURI() } }
        filter { includeGroup("app.qsmcore") }
    }
    google()
    mavenCentral()
}
```

在模块的 `build.gradle.kts` 中添加依赖。Android 适配库包含 JVM 内核。Android 库最低支持 API 23，示例最低为 API 26。独立版使用 Kotlin 2.2.10 和 JVM 17 字节码，已验证 Android Gradle 插件 9.5.3 的默认编译器。

```kotlin
dependencies {
    implementation("app.qsmcore:qsmcore-android:0.2.0-beta.1")
    implementation("androidx.media3:media3-exoplayer:1.11.1")
}
```

只用 JVM 内核时，依赖 `app.qsmcore:qsmcore:0.2.0-beta.1` 即可。

### 播放本地曲库中的歌曲

在宿主获得相应媒体读取权限后，从主线程协程调用。权限申请、播放器生命周期和音频焦点由宿主管理。

```kotlin
import android.content.ContentResolver
import androidx.media3.common.Player
import app.qsmcore.QsmCore
import app.qsmcore.android.*

suspend fun playLocal(resolver: ContentResolver, player: Player, query: String) {
    val local = MediaStoreProvider.scan(resolver)
    val core = QsmCore(listOf(local))
    val song = core.search(query).hits.firstOrNull()?.primary ?: return
    Media3Controller(player).play(song.toMediaItem(core.resolve(song.key)))
}
```

实际项目可以复用扫描结果，换账号、曲库有变化或权限被撤回时重新创建快照。批量加入队列时，用 `track.toDeferredMediaItem()` 保存曲目标识，在 `core.resolvingAudioSource(...)` 里检查资源是否允许播放。播放器需要读取音频时才向音源请求地址。参见[按需解析示例](docs/android.md#deferred-resolution)，支持单文件音频。分段流、重定向策略和播放权限由宿主管理。

## 分工与边界

音源可实现 [MusicProvider](docs/provider_CN.md) 接口。具体平台的授权、请求和账号数据保留在应用一侧。SDK 不携带商业平台的登录凭据或私有客户端。

当前提供 Kotlin/JVM 与 Android 库。使用方升级版本并重新构建后获得新内核。已安装的应用仍需走自己的更新渠道。其他平台、独立热更新和商业音源插件暂未交付。

[API 手册](docs/api.md) · [版本与验收](docs/release.md) · [更新记录](CHANGELOG.md) · [路线图](ROADMAP.md) · [贡献指南](CONTRIBUTING.md)

## 许可

QsmCore 自有代码采用 [Apache-2.0](LICENSE)，沿用的 QsMusic 代码保留 [MIT 声明](NOTICE)。详见[第三方依赖与署名](THIRD_PARTY.md)。
