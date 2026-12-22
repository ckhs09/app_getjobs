# 贡献指南

感谢参与改进求职新岗助手。

## 开发环境

- JDK 21
- Android SDK 36
- Gradle Wrapper 9.3.1
- 最低 Android 8.0（API 26）

## 构建与验证

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

提交前必须保证：

- 单元测试全部通过。
- Lint 没有 Error。
- 不提交真实简历、账号、Cookie、API Key 或招聘聊天截图。
- 不提交本地生成的 APK、UI XML、调试截图和签名文件。

## Pull Request 要求

- 一个 PR 只解决一个明确问题。
- 新规则必须附带单元测试。
- BOSS 页面适配改动必须说明已验证的 Android 版本、BOSS 版本和页面路径。
- UI 改动应提供脱敏截图。
- 不要宣称绕过验证码、风控或平台限制。

## 安全与隐私

- 只操作提交者本人账号。
- 禁止在日志中输出 API Key、Cookie、Token、完整简历或聊天内容。
- 发现安全问题请按 `SECURITY.md` 私下报告。
