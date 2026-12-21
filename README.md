# 帧间隔实验室

[Demo APK](dist/frame-jank-demo.apk) 可在 Android 5.0 及以上设备安装。[SDK AAR](dist/frame-jank-sdk-1.0.0.aar) 提供同一套判定，可独立嵌入 Android 应用，无第三方运行时依赖。

## 在 Demo 里看一次卡顿

1. 打开应用，点「采一个帧间隔」，查看相邻主线程回调的实际间隔。
2. 点「阻塞 200 ms」。主线程休眠时，后台 watchdog 有机会在下限到期时记录等待。主线程恢复后，下一次帧回调给出间隔、判定和本次等待是否触发过 watchdog。按钮设定的是休眠时长，界面展示的是两次回调之间的实测值。
3. 点「边界回放」下的四个按钮，可立即观察下限、下限加 1 ns、上限减 1 ns 和上限。回放使用合成输入，调用与真机观测相同的 FrameGapRule。它不计入前台实测次数。

## SDK 判断过程

| 输入或时刻 | SDK 行为 |
| --- | --- |
| 新窗口第一帧 | 保存回调时间作为基线，等待下一帧 |
| 等到下限，下一帧仍未处理 | 后台 watchdog 标记该区间，判定留到下一次回调 |
| 下一帧到达 | 计算实际回调入口的 elapsedRealtimeNanos 差值 Δ。严格满足 minMs × 1,000,000 < Δ < 10,000 × 1,000,000 时确认卡顿 |
| 任一回调纳秒时间缺失，或后一个小于前一个 | 按两个 wallMs 的毫秒差使用相同开区间。回放旧数据时可以传入空时间戳 |
| 窗口停止 | 取消回调与 watchdog，丢弃尚未闭合的区间。重新启动时从第一帧计起 |

默认下限 84 ms，可配置为 1 至 9,999 ms 的整数。上限固定为 10,000 ms。比如 84.000001 ms 已构成卡顿，毫秒级报告起止标签之差仍可显示为 84 ms。判定使用回调实际到达时间，Choreographer 提供的 vsync 时间参数不参与比较。

实现依据为 fluency-fps-monitor 提交 `37b912d` 中的 `ChoreographerFrameJankSource` 和 `CombinedDetector`。本工程的[判定规则](sdk/src/main/java/dev/fluency/jank/FrameGapRule.java)和[帧回调与 watchdog](sdk/src/main/java/dev/fluency/jank/FrameJankMonitor.java)可直接查看。此独立工程抽取的是原始帧间隔确认环节。线上窗口结算还会应用开页豁免、窗口裁剪、冷却与数量限制，因此 Demo 确认次数与最终上报条数可不同。

## 接入 Android 应用

把 AAR 放入应用模块的 libs 目录，在该模块的 Gradle dependencies 中添加以下依赖。

```groovy
implementation files('libs/frame-jank-sdk-1.0.0.aar')
```

```java
import dev.fluency.jank.FrameGapRule;
import dev.fluency.jank.FrameJankMonitor;

// 保存为 Activity 字段，在 onResume / onPause 中分别调用 start() / stop()。
FrameJankMonitor monitor = new FrameJankMonitor(new FrameGapRule(), (decision, watchdogFired) -> {
    if (decision.verdict == FrameGapRule.Verdict.JANK) {
        // 实时 Android 路径的 decision.interval 单位为 ns。
        android.util.Log.i("FrameGap", "gapNs=" + decision.interval + ", watchdog=" + watchdogFired);
    }
});
```

启停与监听回调均在主线程执行。监听器每帧都会收到结果，应避免在其中做耗时操作。离线回放可直接调用 FrameGapRule.evaluate(previous, current)，通过 Decision.clock 查看原始间隔单位。

## 从源码构建

用 Android Studio 打开本目录，或在安装 JDK 11/17 和 Android SDK Platform 32 的环境执行以下命令。ANDROID_HOME 应指向本地 Android SDK。依赖镜像可通过 ANDROID_MAVEN_MIRROR 配置。

```sh
./gradlew :sdk:testReleaseUnitTest :sdk:assembleRelease :demo:assembleDebug
adb install -r demo/build/outputs/apk/debug/demo-debug.apk
```

构建输出在 sdk/build/outputs/aar/sdk-release.aar 与 demo/build/outputs/apk/debug/demo-debug.apk，dist 目录提供本次构建的副本。
