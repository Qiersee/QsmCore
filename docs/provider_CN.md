# 接入一个音源

[English](provider.md) · [接口定义](../src/main/kotlin/app/qsmcore/catalog/MusicProvider.kt) · [模板](../consumer/src/main/kotlin/example/ExampleProvider.kt) · [运行检查](../consumer/src/main/kotlin/example/Main.kt)

以一个可以搜索和播放的私人曲库为例。先在本地跑通固定数据，再把三个函数换成自己的客户端调用。无需修改 SDK。固定小曲库也可以直接使用 [LibraryProvider](../src/main/kotlin/app/qsmcore/catalog/LibraryProvider.kt)。

## 1. 先运行模板

准备 JDK 21，在源码根目录运行。Windows 请用 `.\gradlew.bat` 代替 `./gradlew`。首次构建会下载依赖。

```sh
./gradlew :publishAllPublicationsToStagingRepository
./gradlew -p consumer run
```

第一条命令只写本地 Maven 仓库。第二条命令在独立工程中验证公开 API。看到 `ExampleProvider OK` 和 `QsmCore consumer OK` 就已跑通。示例的文件地址只验证解析过程，不读取真实文件。要听到声音，请运行 [完整示例](../README_CN.md#第一次运行)。

## 2. 把自己的三种操作接进来

复制 [ExampleProvider.kt](../consumer/src/main/kotlin/example/ExampleProvider.kt)，修改包名和稳定的音源 ID。把 [Main.kt](../consumer/src/main/kotlin/example/Main.kt) 中的固定数据换成自己的数据。以下片段假设已有一个返回模板所需类型的客户端。

```kotlin
val provider = ExampleProvider(
    find = { query -> client.search(query) },
    lookup = { id -> client.findById(id) },
    open = { id -> client.playableResource(id) },
)
val core = QsmCore(listOf(provider))
val result = core.search("Dawn")
val song = result.hits.firstOrNull()?.primary
```

- `find` 返回 `List<ExampleProvider.Row>`。没有命中时返回空列表。要区分同名录音，可扩展 Row，在 `toTrack()` 填入歌手、专辑与毫秒时长。
- `lookup` 返回单条 Row，确实不存在时返回 null。歌词可为空。若歌词来自独立接口，单独改写 `lyrics`，在需要时请求。
- `open` 只在准备播放时返回 `AudioResource(uri, mimeType)`。宿主验证资源是否允许播放，并负责鉴权请求头、有效期和传输策略。不要把临时地址放入曲目标识、日志或持久队列。Android 参见[按需解析](android.md#deferred-resolution)。

## 3. 按支持程度声明能力

所有音源实现 `MusicProvider.id` 和 `search`。推荐新音源实现 `DescribedMusicProvider`，用固定集合声明额外操作。每次查询能力都应立即返回，无需联网。

| 能力 | 实现方法 | 返回约定 |
| --- | --- | --- |
| 必选搜索 | search | 同音源的 Track 列表，失败检查 result.failures |
| TRACK | track | 返回请求的同一个 MediaId |
| ALBUM | album | 专辑标识与请求一致，歌曲属于该音源 |
| ARTIST | artist | 歌手标识与请求一致，歌曲属于该音源 |
| PLAYLIST | playlist | 标识一致，保留顺序和重复项，可跨音源 |
| LYRICS | lyrics | 用 LyricsParser.parse 解析 LRC 或 YRC，支持但没有歌词时返回 Lyrics.Empty |
| RESOLVE | resolve | 使用本地 ID 每次重新解析可播放资源 |

```kotlin
val ops = core.capabilities(provider.id)
val showPlay = ops?.contains(ProviderCapability.RESOLVE)
```

`true` 表示实现了此操作，具体曲目仍可能需要登录或授权。`false` 表示未声明该操作。空集合表示只支持搜索。`null` 表示旧音源没有声明，保留应用原来的处理方式。未注册的音源会抛出 `ProviderException(Failure.UnknownProvider)`。声明供界面参考，内核不会替你拦截调用。未实现的可选方法默认抛出 `Failure.Unsupported`。

## 4. 映射标识、错误和生命周期

- 音源名匹配 `[a-z][a-z0-9._-]{0,63}`，同一实例中不能重复。`MediaId("example", "song:42")` 序列化为 `example:song:42`，回调只收到 `song:42`。用 MediaId.parse 还原。ID 应稳定且不含用户信息。时长未知用 0。
- 主线程调用必须安全。将阻塞操作切到 I/O 调度器。请求可能并发执行，取消时继续抛出 CancellationException。单个音源搜索失败时检查 `result.failures`，仍可显示成功音源的结果。
- 用 ProviderException 区分需要登录 SignInRequired、缺少权限 PermissionRequired、条目不存在 NotFound、服务不可用 Unavailable、超时 Timeout、响应不合约定 InvalidResponse。不要把异常原文展示给用户。空结果、未授权和不支持是三种不同状态。
- 每个账号或授权范围独立创建客户端和 QsmCore。切换时取消旧任务并等待结束，关闭旧客户端，丢弃旧队列中的临时资源。clearCache 只清理元数据与歌词。
- 使用获准访问的曲库。核心不提供账号登录、网络客户端、商业服务实现或动态插件加载。分页与音质选择由应用管理。

## 5. 上线前自测

保留独立工程里的固定数据作为回归测试，再为自己的适配器增加以下用例。

| 输入或操作 | 预期结果 |
| --- | --- |
| 搜索 Dawn，再搜索不存在的标题 | 首次返回 example:song:42，第二次结果为空，解析次数为 0 |
| 查询歌词并连续解析两次 | 1 秒时定位首行，open 调用两次，允许地址更新 |
| 调用模板的 album | 得到 Unsupported |
| 一个音源超时，另一个正常 | 保留正常结果，失败表记录 Timeout |
| 登出时仍有请求在途 | 旧结果不进入新账号，旧地址不能继续复用 |
| 同一歌单两次收录同一首歌 | 两个位置都保留 |

[API 参考](api.md) · [Android 示例](../android-sample) · [贡献指南](../CONTRIBUTING.md)
