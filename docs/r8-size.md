# Release 包体与 R8

## 现有构建配置

`app` 的 release 已启用 `isMinifyEnabled = true`、`isShrinkResources = true`，并使用 `proguard-android-optimize.txt`。debug 不作为包体对比对象。

项目采用 AGP 9.4.1（随 Compose 1.13 升级）。AGP 9 的优化资源收缩已由 `isShrinkResources` 开启，不需要添加过时的 experimental resource-shrinker 开关；不要用 `android.enableR8.fullMode=false` 回退兼容模式。

## 本次收窄

- 删除 `-optimizationpasses 5`：这是 ProGuard 优化遍数配置，不能用来增加 R8 优化轮次。保留 `-allowaccessmodification`。
- 删除 `androidx.security.crypto.** { *; }` 整包 keep：项目只有 `SecureTokenStorage` 直接调用 `MasterKey.Builder` 和 `EncryptedSharedPreferences.create`，普通可达性分析可以保留这些调用。AndroidX 源码通过直接注册/调用使用 Tink，未使用 AndroidX crypto 类名反射。
- Tink、Hilt 组件和 Protobuf Lite 的既有保留边界不缩减成员，只增加 `allowoptimization`，允许优化已保留的方法实现，仍禁止删除/改名。这样避免在未运行 release 回归时同时改变密码数据、DI 或 Protobuf 反射契约。
- `LiveRoomActivity` 从所有成员保留改为保留类和公开无参构造；`LiveRoomLauncher` 只按类名加载并交给 Android 启动，未按字符串访问其任意私有成员。Android 生命周期由 framework 与 manifest 可达关系保留。
- 删除 `com.google.crypto.tink.** { *; }` 整包 keep。`security-crypto` 的 consumer rules 明确标记可收缩，Tink 自带 `META-INF/proguard/protobuf.pro`；这里显式只保留 Tink shaded `GeneratedMessageLite` 反射字段，让未使用的 Tink 密钥类型和协议实现参与 R8 可达性裁剪。
- 不添加 CodeHigh、Diagram、KoalaPlot、Markdown 或 Compose 全包 keep。相关库正常由可达代码和自身 consumer rules 参与裁剪。

## 保留与限制

继续保留 Gson SerializedName/TypeToken、Retrofit 注解签名、Room 数据库类名、Parcelable CREATOR、JS bridge、Kotlin metadata、Compose resources 等现有契约。没有根据“所有 DTO 都有 SerializedName”的不实假设删除 Gson 保留；本地缓存和手工 Gson 对象仍需独立 schema 审计。

本次只收窄了有库自身声明支持的 Tink 整包规则，仍保留 App Protobuf、Compose resources 等明确反射契约；没有开启 repackageclasses、删除日志或剥掉错误处理。R8 能裁剪不可达代码与 Android resources，不能随意裁剪仍被动态读取的 assets、字典和语法数据。引入新的高亮语言 grammar 或图表库仍可能增加包体，不能把所有增长归因于 R8 未开启。

## 在已有 CI release 构建中验证

本次对 `9f4919b` 在云端 Android CI 完成四个 flavor 的 Release 构建。Standard
Release APK 从 `8,296,496` 字节降到 `7,772,150` 字节（减少 `524,346` 字节，
约 `0.50 MiB`）；压缩 DEX 从 `6,726,737` 字节降到 `6,205,276` 字节，DEX
文件从 3 个降到 2 个。`mapping.txt` 中 Tink 保留类从 1417 个降到 243 个
（其中 shaded Protobuf 从 361 个降到 64 个）。这些数据来自同一 Standard
Release 变体的两次云端构建，不等同于实机功能验证。

后续比较必须保持相同 variant（例如 standardRelease）、签名方式、ABI、资源配置与依赖锁定。使用 Android Studio APK Analyzer 比较 dex/resources/assets/native lib 分项；保存每次发布的 `app/build/outputs/mapping/<variant>/mapping.txt`，并检查 `configuration.txt`、`usage.txt` 与 `seeds.txt`（依 AGP 输出配置而定）。崩溃报告需要配套同一次构建的 mapping 才能 retrace，不能拿另一版本映射解读。

必须重点回归：冷启动、登录 token 读取/保存、升级已有加密偏好、Room 打开、WebSocket Protobuf 消息、Gson API/缓存、直播 flavor 启动、Markdown 图表和代码高亮。

## 核对依据

- https://developer.android.com/topic/performance/app-optimization/enable-app-optimization
- https://github.com/protocolbuffers/protobuf/blob/main/java/lite.md
- https://github.com/androidx/androidx/blob/androidx-main/security/security-crypto/src/main/java/androidx/security/crypto/EncryptedSharedPreferences.java
