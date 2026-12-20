# Yhchat Canary release R8 / ProGuard rules
#
# 默认依靠 release minify/shrinkResources 和精确反射边界减体积；Rhino 完整保留以保证兼容。
# R8 不使用 ProGuard 的 optimizationpasses 控制优化遍数。
# 本文件不添加 Compose / Markdown / Diagram / KoalaPlot / CodeHigh 整包 keep。
# 保留生产崩溃 retrace 所需元信息；mapping.txt 随 release 归档。
#
# 刻意没开 -repackageclasses 'c'：它能再压一点，但会把 Room 的 <DB>_Impl
# 反射查找等一切按类名找类的地方置于风险中，而这套代码没有可自动验证的
# 构建环境，不值得为几十 KB 赌一次"首次打开数据库就崩"。想试的话在末尾加：
#     -repackageclasses 'c'
# 然后必须完整回归：冷启动、打开数据库、进直播间、收推送、WebDAV、扫码。

# R8 optimization: allow access widening for inlining; do not use ineffective
# ProGuard-only optimization pass counts as a size optimization claim.
-allowaccessmodification

# 行号留着（崩溃栈才有意义），原始文件名抹掉（它会进字符串常量池，也没用）
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# 泛型签名 / 注解 / 内部类信息：Retrofit、Gson、Kotlin 反射都要读
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*

# Kotlin 元数据。协程和 Compose 编译器插件都依赖它，缺了是静默出错
-keep class kotlin.Metadata { *; }

# ---------------------------------------------------------------------------
# Retrofit / OkHttp
# ---------------------------------------------------------------------------
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement
-dontwarn javax.annotation.**
-dontwarn kotlin.Unit
-dontwarn retrofit2.KotlinExtensions
-dontwarn retrofit2.KotlinExtensions$*
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# ---------------------------------------------------------------------------
# Gson
#
# SerializedName fields keep their wire name through the annotation. Do not assume
# every app DTO is annotated: local caches and manually serialized objects need a
# separate schema audit before removing their name rules.
# ---------------------------------------------------------------------------
-keepclassmembers,allowobfuscation class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
-keep class * extends com.google.gson.TypeAdapter { *; }
-keep class * implements com.google.gson.TypeAdapterFactory { *; }
-keep class * implements com.google.gson.JsonSerializer { *; }
-keep class * implements com.google.gson.JsonDeserializer { *; }
# TypeToken 靠匿名子类的泛型签名取类型，压掉就取不到了
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken
-dontwarn sun.misc.**
-dontwarn com.google.gson.**

# ---------------------------------------------------------------------------
# Hilt / Dagger
#
# 注解处理器生成的元信息按类名索引，被改名就注入失败。
# ---------------------------------------------------------------------------
-keep class * extends dagger.hilt.android.HiltAndroidApp
-keep,allowoptimization @dagger.hilt.android.lifecycle.HiltViewModel class * { *; }
-keep,allowoptimization @dagger.hilt.android.AndroidEntryPoint class * { *; }
-keep @dagger.hilt.EntryPoint interface * { *; }
-dontwarn dagger.hilt.**
-dontwarn javax.inject.**
-dontwarn jakarta.inject.**

# ---------------------------------------------------------------------------
# Room
#
# Room 用反射按「<数据库类名>_Impl」找生成的实现类，所以这两个名字必须定住。
# 用 -keepnames 而不是 -keep { *; }：只禁止改名，仍然允许 R8 裁掉没用的成员，
# 比整类全保留省得多。
# ---------------------------------------------------------------------------
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keepnames class * extends androidx.room.RoomDatabase
-keepnames class * extends androidx.room.RoomDatabase_Impl
-keepclassmembers @androidx.room.Entity class * {
    <fields>;
}
-dontwarn androidx.room.paging.**

# ---------------------------------------------------------------------------
# Protobuf lite
#
# 旧规则是 -keep class com.google.protobuf.** { *; }，整个 runtime 都不压缩。
# 实际只有 GeneratedMessageLite 体系靠反射拿字段/默认实例，其余工具类正常压缩。
# ---------------------------------------------------------------------------
-keep,allowoptimization class * extends com.google.protobuf.GeneratedMessageLite { *; }
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite {
    <fields>;
}
-keepclassmembers class * implements com.google.protobuf.MessageLite {
    <fields>;
}
-dontwarn com.google.protobuf.**

# ---------------------------------------------------------------------------
# Lua 0.1.2 JNI bridge
# JNI_OnLoad looks up this exact class and nativeCallback(JJI)I by name.
# Keep the bridge and its native entry points; other Lua classes can be optimized.
# ---------------------------------------------------------------------------
-keep class com.seanproctor.lua.LuaJni {
    native <methods>;
    public static int nativeCallback(long, long, int);
}

# ---------------------------------------------------------------------------
# WebView JS 桥：方法名就是 JS 里调的名字，不能改
# ---------------------------------------------------------------------------
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# ---------------------------------------------------------------------------
# AndroidX security-crypto is referenced directly by SecureTokenStorage. Its AAR
# consumer rules state that the library is safe to shrink, and Tink ships its own
# rule for the shaded Protobuf fields read by reflection.
# ---------------------------------------------------------------------------
-keepclassmembers,allowoptimization class * extends com.google.crypto.tink.shaded.protobuf.GeneratedMessageLite {
    <fields>;
}
-dontwarn androidx.security.crypto.**
-dontwarn com.google.crypto.tink.**

# ---------------------------------------------------------------------------
# 直播设置面板 <-> WebView 的 Gson 载荷
#
# sendNativeQualitySettings 用 Gson().toJson() 反射这些类的字段名拼 JSON，
# 直接喂给 room.html 的 window.liveApplySettings。它们没有 @SerializedName，
# R8 改名后 JSON 里的字段（比如 audioMode）会连同值一起消失，WebView 读到的
# 永远是空字符串——表现成"设置怎么点都不生效"，只有对比 release 包才能看出来。
# ---------------------------------------------------------------------------
-keepclassmembers class com.yhchat.canary.ui.live.LiveQualityProfile { <fields>; }
-keepclassmembers class com.yhchat.canary.ui.live.LiveScreenQualityProfile { <fields>; }
-keepclassmembers class com.yhchat.canary.ui.live.LiveQualityPanelState { <fields>; }

# ---------------------------------------------------------------------------
# 按字符串名反射打开的类
#
# LiveRoomLauncher 用 Class.forName("com.yhchat.canary.ui.live.LiveRoomActivity")
# 打开直播间。它在清单里、AGP 生成的规则已经保了名，这里再显式写一遍：
# 名字一旦被改，runCatching 会把异常吞掉，表现成"点了没反应"，极难查。
# ---------------------------------------------------------------------------
# Only the class name and public Activity constructor are looked up dynamically.
# Lifecycle methods remain reachable through Android's framework/manifest rules.
-keep,allowoptimization class com.yhchat.canary.ui.live.LiveRoomActivity {
    public <init>();
}

# ---------------------------------------------------------------------------
# Compose Multiplatform 资源
#
# markdown-renderer / ksoup 是 KMP 库，会用到 org.jetbrains.compose.resources。
# 它靠反射读取生成的 Res 类和 Res 里的字段（字体、图片、字符串），
# 所以只保这一小块，不保整个 org.jetbrains.compose.*。
# ---------------------------------------------------------------------------
-keep class org.jetbrains.compose.resources.** { *; }
-keepclassmembers class * {
    @org.jetbrains.compose.resources.* <fields>;
}
-dontwarn org.jetbrains.compose.**

# ---------------------------------------------------------------------------
# 依赖库的可选实现（缺失是正常的，只是别报警告）
# ---------------------------------------------------------------------------
-dontwarn coil.**
-dontwarn okhttp3.internal.platform.**
-dontwarn org.slf4j.**
-dontwarn androidx.media3.**
-dontwarn org.java_websocket.**

# WebDAV (sardine) 在 Android 上走 OkHttp 分支，JAXB / 老 commons-httpclient
# 那一套类不存在也不影响运行
-dontwarn javax.xml.bind.**
-dontwarn javax.activation.**
-dontwarn org.apache.commons.httpclient.**
-dontwarn org.apache.jackrabbit.**
-dontwarn org.jdom.**
-dontwarn org.xmlpull.v1.**
-dontwarn com.thegrizzlylabs.sardineandroid.**

# ---------------------------------------------------------------------------
# Rhino: optional JavaBean-to-JSON conversion uses desktop-only classes.
# NativeJavaScriptSession denies Java access and installs its own rejecting host
# JSON converter. Plain JavaScript JSON.stringify does not use the BEAN converter.
# Suppress only the five absent types reported by R8, not all java.beans/Rhino.
# These rules do not provide JavaBeans support; do not enable BEAN on Android.
# ---------------------------------------------------------------------------
-dontwarn java.beans.BeanDescriptor
-dontwarn java.beans.BeanInfo
-dontwarn java.beans.IntrospectionException
-dontwarn java.beans.Introspector
-dontwarn java.beans.PropertyDescriptor

# Rhino uses string-based class loading for the interpreter, VM bridge, RegExp
# implementation and other optional runtime components. Keep the entire Rhino
# runtime, including constructors/members, so a new reflection path cannot break
# only the minified build (e.g. "regular expressions not available").
# This intentionally trades Rhino size optimization for runtime compatibility.
-keep class org.mozilla.javascript.** { *; }

# Rhino 1.9.2 also contains its optional desktop Dynalink optimizer. Android runs
# this app with optimizationLevel = -1 (interpreter), so these JDK-only types are
# never loaded; suppress their missing-class diagnostics without dropping Rhino.
-dontwarn jdk.dynalink.**

# ---------------------------------------------------------------------------
# Android 基础约定
# ---------------------------------------------------------------------------
# Parcelable 的 CREATOR 是反射取的
-keepclassmembers class * implements android.os.Parcelable {
    public static final android.os.Parcelable$Creator CREATOR;
}

# 枚举的 values() / valueOf() 走反射，折叠后会崩
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
