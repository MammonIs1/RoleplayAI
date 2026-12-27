# RoleplayAI 构建环境说明

> 2026-12-28。任何机器复现构建/测试所需的全部环境信息。源码包：roleplayai-source-20261227.zip（含 gradle wrapper jar）。

## 1. 验证环境（原构建机，全部构建/143 单测在此验证通过）

| 项 | 版本/值 |
|---|---|
| 系统 | proot Ubuntu 24.04.5 LTS，**aarch64（ARM64）** |
| JDK | OpenJDK 21.0.13.1（源码/目标兼容级别 = 17） |
| Gradle | 8.9（wrapper；distributionUrl 用腾讯云镜像 mirrors.cloud.tencent.com） |
| AGP | 8.5.2 |
| Kotlin | 2.0.20（构建脚本内嵌 Kotlin 1.9.23 属 Gradle 8.9 自带，勿混淆） |
| KSP | 2.0.20-1.0.25 |
| Compose BOM | 2024.09.03（foundation/ui 实际解析 1.7.3） |
| Android SDK | platforms: android-34、android-35；build-tools: 34.0.0、35.0.0（路径 /root/android-sdk） |
| compileSdk / minSdk / targetSdk | 34 / 26 / 34 |

## 2. 直接依赖（app/build.gradle.kts 声明）

```
implementation(platform("androidx.compose:compose-bom:2024.09.03"))
androidx.core:core-ktx:1.13.1
androidx.activity:activity-compose:1.9.2
androidx.lifecycle:lifecycle-runtime-ktx:2.8.6
androidx.compose.ui:ui / material3 / ui-tooling-preview / material-icons-extended（BOM 管版本）
com.mikepenz:multiplatform-markdown-renderer-m3:0.27.0
com.mikepenz:multiplatform-markdown-renderer-code:0.27.0   // 传递引入 dev.snipme:highlights（代码高亮）
androidx.room:room-runtime:2.6.1 / room-ktx:2.6.1
com.squareup.okhttp3:okhttp:4.12.0
sh.calvin.reorderable:reorderable:2.5.1
org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1
androidx.navigation:navigation-compose:2.8.1
androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6 / lifecycle-runtime-compose:2.8.6
testImplementation: junit:4.13.2 / org.json:json:20240303（JVM 侧 org.json）/ kotlinx-coroutines-test:1.8.1
androidTestImplementation: androidx.test.ext:junit:1.2.1 / runner:1.6.2 / core:1.6.1 / kotlin-stdlib:2.0.20（必须，否则测试包启动 NoClassDefFoundError: kotlin/Unit）
```

完整解析树见环境包内 deps-runtime.txt / deps-test.txt（debugRuntimeClasspath / debugUnitTestRuntimeClasspath，0 FAILED）。

## 3. 环境关键配置（gradle.properties 逐条）

```properties
org.gradle.jvmargs=-Xmx1536m -Dfile.encoding=UTF-8   # 低内存环境上限
org.gradle.parallel=false
org.gradle.caching=true
org.gradle.vfs.watch=false
kotlin.code.style=official
kotlin.compiler.execution.strategy=in-process        # proot 环境 daemon 兼容
android.useAndroidX=true
android.nonTransitiveRClass=true
# ★ aarch64 关键：Maven 下发的 aapt2 只有 x86_64，改用本机 Debian aarch64 版
android.aapt2FromMavenOverride=/usr/lib/android-sdk/build-tools/debian/aapt2
```

**x86_64 机器复现**：删除 aapt2FromMavenOverride 行即可（Maven aapt2 原生可用）。
**aarch64 机器**：需要 Debian aapt2（`apt install aapt` 或从 build-tools/debian 取），路径按实际调整。

## 4. 新机器复现步骤

1. JDK 17+（推荐 21）：`apt install openjdk-21-jdk`（或等效）
2. Android SDK（cmdline-tools 方式）：
   ```
   sdkmanager "platforms;android-34" "build-tools;34.0.0" "platform-tools"
   ```
3. 项目根 `local.properties`：`sdk.dir=<SDK绝对路径>`（或设 ANDROID_HOME）
4. 源码：解压 zip 版源码包（含 gradle/wrapper jar）；若只有 txt 版，先 `gradle wrapper --gradle-version 8.9` 或手动装 Gradle 8.9
5. 构建验证：
   ```
   ./gradlew :app:testDebugUnitTest   # 预期 143 全绿
   ./gradlew :app:assembleDebug       # 预期 BUILD SUCCESSFUL，APK ~20MB
   ```
6. 产物：`app/build/outputs/apk/debug/app-debug.apk`；测试报告 `app/build/reports/tests/testDebugUnitTest/index.html`

## 5. 已知环境坑（务必知晓）

1. **aarch64 + Maven aapt2 = 必挂**：Maven  Central 的 aapt2 可执行文件是 x86_64；必须 aapt2FromMavenOverride 指向本机 Debian aarch64 aapt2。
2. **aapt2 资源表上限 android-34**：compileSdk 钉死 34，勿升 35+（aarch64 工具链限制；SDK 里虽装了 android-35 但构建不用）。
3. **JVM 单测的 org.json**：android.jar 的 org.json 是 stub（会抛异常）——测试侧已加 `testImplementation("org.json:json:20240303")`，勿删。
4. **androidTest 必须打包 kotlin-stdlib**：否则测试 APK 启动即 NoClassDefFoundError: kotlin/Unit（依赖里已声明，注释在案）。
5. **Kotlin 编译用 in-process 策略**：proot/低内存环境 gradle daemon 的 Kotlin daemon 易挂，in-process 更稳。
6. **Room schema**：`app/schemas/` 有导出历史；改实体必须走迁移链（当前 v12），禁止动版本。