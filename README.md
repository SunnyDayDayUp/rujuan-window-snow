# 入卷 · 一扇窗的雪

参加「圣诞空间奇境」征集赛

一部 24 幕的圣诞互动立体绘本。打开绘本，替住在四楼的孩子接住一片雪。第 12 幕可以走进极地工坊，也可以留在书页上。最后翻开贺卡，试着把树从纸上拉出来。

## 1.0.7 更新

调整第 21 幕窗边相遇时的动作。孩子低头看雪时，鼻尖和脸颊一起转动。搭在窗台上的手保持稳定，伸手接雪时两人的袖子更自然。

## 1.0.5 更新

优化屋顶、掌心、写信和门缝来信等场景的动作与材质。调整旁白和交互时机，完善窗边递雪、回家与拆信的衔接。

## 构建

在工程根目录使用 JDK 17、Android SDK 35 和 Gradle Wrapper 8.13 运行 `./gradlew assembleRelease`。唯一的 Android 应用位于 `pico/app`，输出未签名的 Release APK，由 Vibe Lab 签名。单元测试使用 `./gradlew :app:testDebugUnitTest`。

提交版包含运行所需的书页、动画、配音、配乐及工坊资源。无需工作台、生成工具或服务密钥。头显需支持 PICO Spatial SDK 6.3.4 和 Android API 35。

圣诞树使用 [Aurora Noël](https://github.com/wdaaaa/aurora-noel/tree/4db1dd0a7652f74c269f4db8ba0ed29f7003b920) 的 MIT 版本导出并适配。保留[原作者许可](pico/app/src/main/assets/books/window-snow/Aurora-Noel-MIT.txt)。
